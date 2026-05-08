package tictactoe.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

import tictactoe.common.Protocol;

/** Handles one connected client on a dedicated server-side thread. */
public class ClientHandler implements Runnable {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{3,20}");

    private final Socket socket;
    private final TicTacToeServer server;
    private final DatabaseManager databaseManager;
    private PrintWriter out;

    private volatile boolean connected = true;
    private volatile String username;
    private volatile GameSession currentSession;

    public ClientHandler(Socket socket, TicTacToeServer server, DatabaseManager databaseManager) {
        this.socket = socket;
        this.server = server;
        this.databaseManager = databaseManager;
    }

    @Override
    public void run() {
        try (Socket ignored = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {
            out = new PrintWriter(socket.getOutputStream(), true);
            send(Protocol.join(Protocol.INFO, "Connected to Tic-Tac-Toe server."));

            String line;
            while ((line = in.readLine()) != null) {
                handleMessage(line.trim());
            }
        } catch (IOException e) {
            System.out.println("Client disconnected: " + getDisplayName());
        } finally {
            connected = false;
            server.handleDisconnect(this);
        }
    }

    private void handleMessage(String message) {
        if (message.isBlank()) {
            return;
        }
        String[] parts = message.split(Protocol.DELIM, -1);
        String command = parts[0];

        try {
            switch (command) {
                case Protocol.REGISTER -> handleRegister(parts);
                case Protocol.LOGIN -> handleLogin(parts);
                case Protocol.QUEUE -> server.enqueueForMatch(this);
                case Protocol.MOVE -> handleMove(parts);
                case Protocol.LEADERBOARD -> sendLeaderboard();
                case Protocol.QUIT -> close();
                default -> send(Protocol.join(Protocol.ERROR, "Unknown command: " + command));
            }
        } catch (SQLException e) {
            send(Protocol.join(Protocol.ERROR, "Database error: " + e.getMessage()));
        } catch (RuntimeException e) {
            send(Protocol.join(Protocol.ERROR, "Server error: " + e.getMessage()));
        }
    }

    private void handleRegister(String[] parts) throws SQLException {
        if (parts.length < 3) {
            send(Protocol.join(Protocol.ERROR, "Register requires username and password."));
            return;
        }
        String requestedUsername = parts[1].trim();
        String password = parts[2];
        String validationError = validateCredentials(requestedUsername, password);
        if (validationError != null) {
            send(Protocol.join(Protocol.ERROR, validationError));
            return;
        }
        boolean created = databaseManager.registerUser(requestedUsername, password);
        if (created) {
            send(Protocol.join(Protocol.REGISTER_OK, "Account created. You can now log in."));
        } else {
            send(Protocol.join(Protocol.ERROR, "That username is already taken."));
        }
    }

    private void handleLogin(String[] parts) throws SQLException {
        if (parts.length < 3) {
            send(Protocol.join(Protocol.ERROR, "Login requires username and password."));
            return;
        }
        String requestedUsername = parts[1].trim();
        String password = parts[2];
        String validationError = validateCredentials(requestedUsername, password);
        if (validationError != null) {
            send(Protocol.join(Protocol.ERROR, validationError));
            return;
        }
        boolean authenticated = databaseManager.authenticate(requestedUsername, password);
        if (authenticated) {
            if (isAuthenticated()) {
                send(Protocol.join(Protocol.ERROR, "You are already logged in as " + username + "."));
                return;
            }

            boolean loginAllowed = server.registerLogin(requestedUsername, this);

            if (!loginAllowed) {
                send(Protocol.join(Protocol.ERROR, "This account is already logged in on another client."));
                return;
            }

            username = requestedUsername;
            send(Protocol.join(Protocol.AUTH_OK, username));
        } else {
            send(Protocol.join(Protocol.ERROR, "Invalid username or password."));
        }
    }

    private String validateCredentials(String requestedUsername, String password) {
        if (!USERNAME_PATTERN.matcher(requestedUsername).matches()) {
            return "Username must be 3-20 characters and may only contain letters, numbers, and underscores.";
        }
        if (password == null || password.length() < 4) {
            return "Password must be at least 4 characters.";
        }
        if (password.contains(Protocol.SEP)) {
            return "Password cannot contain the pipe character |.";
        }
        return null;
    }

    private void handleMove(String[] parts) {
        if (parts.length < 3) {
            send(Protocol.join(Protocol.ERROR, "Move requires row and column."));
            return;
        }
        if (currentSession == null) {
            send(Protocol.join(Protocol.ERROR, "You are not currently in a game."));
            return;
        }
        int row = Integer.parseInt(parts[1]);
        int col = Integer.parseInt(parts[2]);
        currentSession.handleMove(this, row, col);
    }

    private void sendLeaderboard() throws SQLException {
        List<LeaderboardEntry> entries = databaseManager.getLeaderboard(20);
        StringBuilder rows = new StringBuilder();
        for (LeaderboardEntry entry : entries) {
            if (!rows.isEmpty()) {
                rows.append(';');
            }
            rows.append(entry.username()).append(',')
                    .append(entry.wins()).append(',')
                    .append(entry.losses()).append(',')
                    .append(entry.ties());
        }
        send(Protocol.join(Protocol.LEADERBOARD_DATA, rows.toString()));
    }

    public synchronized void send(String message) {
        if (out != null) {
            out.println(message);
        }
    }

    public void close() {
        connected = false;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Closing is best-effort.
        }
    }

    public boolean isAuthenticated() {
        return username != null;
    }

    public boolean isConnected() {
        return connected && !socket.isClosed();
    }

    public String getUsername() {
        return username;
    }

    public String getDisplayName() {
        return username == null ? socket.getRemoteSocketAddress().toString() : username;
    }

    public GameSession getCurrentSession() {
        return currentSession;
    }

    public void setCurrentSession(GameSession currentSession) {
        this.currentSession = currentSession;
    }
}
