package tictactoe.server;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import tictactoe.common.Protocol;

/**
 * Multithreaded TCP server. Each client connection gets its own ClientHandler,
 * and the server pairs authenticated players into GameSession objects.
 */
public class TicTacToeServer {
    public static final int DEFAULT_PORT = 5000;
    private static final String DEFAULT_DB_PATH = "data/tictactoe.db";

    private final int port;
    private final DatabaseManager databaseManager;
    private final ExecutorService clientPool = Executors.newCachedThreadPool();
    private final Object waitingLock = new Object();

    private final Map<String, ClientHandler> loggedInUsers = new ConcurrentHashMap<>();

    private ClientHandler waitingPlayer;

    public TicTacToeServer(int port, String dbPath) throws SQLException {
        this.port = port;
        File dbFile = new File(dbPath);
        File parent = dbFile.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        this.databaseManager = new DatabaseManager(dbPath);
    }

    public void start() throws IOException {
        System.out.println("Multiplayer Tic-Tac-Toe server started on port " + port);
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            while (true) {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket, this, databaseManager);
                clientPool.submit(handler);
            }
        }
    }

    public void enqueueForMatch(ClientHandler player) {
        synchronized (waitingLock) {
            if (!player.isAuthenticated()) {
                player.send(Protocol.join(Protocol.ERROR, "Please log in before joining a game."));
                return;
            }
            if (player.getCurrentSession() != null) {
                player.send(Protocol.join(Protocol.ERROR, "You are already in a game."));
                return;
            }
            if (waitingPlayer == player) {
                player.send(Protocol.join(Protocol.INFO, "You are already waiting for an opponent."));
                return;
            }
            if (waitingPlayer == null || !waitingPlayer.isConnected()) {
                waitingPlayer = player;
                player.send(Protocol.join(Protocol.QUEUE_WAITING, "Waiting for another player..."));
                return;
            }

            ClientHandler playerX = waitingPlayer;
            ClientHandler playerO = player;
            waitingPlayer = null;
            GameSession session = new GameSession(playerX, playerO, databaseManager);
            playerX.setCurrentSession(session);
            playerO.setCurrentSession(session);
            session.start();
        }
    }

    public void removeWaitingPlayer(ClientHandler player) {
        synchronized (waitingLock) {
            if (waitingPlayer == player) {
                waitingPlayer = null;
            }
        }
    }

    public void handleDisconnect(ClientHandler player) {
        removeWaitingPlayer(player);

        GameSession session = player.getCurrentSession();
        if (session != null) {
            session.handleDisconnect(player);
        }

        unregisterLogin(player);
    }

    public boolean registerLogin(String username, ClientHandler handler) {
    String key = username.toLowerCase();

    ClientHandler existingHandler = loggedInUsers.putIfAbsent(key, handler);

    if (existingHandler == null) {
        return true;
    }

    if (existingHandler == handler) {
        return true;
    }

    if (!existingHandler.isConnected()) {
        return loggedInUsers.replace(key, existingHandler, handler);
    }

    return false;
}

    public void unregisterLogin(ClientHandler handler) {
        String username = handler.getUsername();

        if (username != null) {
            loggedInUsers.remove(username.toLowerCase(), handler);
        }
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        String dbPath = DEFAULT_DB_PATH;

        if (args.length >= 1) {
            port = Integer.parseInt(args[0]);
        }
        if (args.length >= 2) {
            dbPath = args[1];
        }

        try {
            new TicTacToeServer(port, dbPath).start();
        } catch (IOException | SQLException e) {
            System.err.println("Server failed: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
