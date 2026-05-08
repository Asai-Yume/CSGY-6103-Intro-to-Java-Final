package tictactoe.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.io.IOException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import tictactoe.common.Protocol;

/** Swing GUI client for the networked Tic-Tac-Toe game. */
public class TicTacToeClient extends JFrame {
    private static final String LOGIN_CARD = "login";
    private static final String GAME_CARD = "game";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);

    private final JTextField hostField = new JTextField("localhost", 14);
    private final JTextField portField = new JTextField("5000", 6);
    private final JTextField usernameField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JLabel loginStatusLabel = new JLabel("Connect, register, or log in.");

    private final JLabel userLabel = new JLabel("Not logged in");
    private final JLabel symbolLabel = new JLabel("Symbol: -");
    private final JLabel opponentLabel = new JLabel("Opponent: -");
    private final JLabel statusLabel = new JLabel("Join the matchmaking queue to start.");
    private final JButton findMatchButton = new JButton("Find Match");
    private final JButton leaderboardButton = new JButton("Leaderboard");
    private final JButton logoutButton = new JButton("Logout");
    private final JButton[] boardButtons = new JButton[9];

    private ClientConnection connection;
    private String currentUsername;
    private String playerSymbol;
    private boolean gameInProgress;

    public TicTacToeClient() {
        super("Multiplayer Tic-Tac-Toe");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(520, 560);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        cards.add(buildLoginPanel(), LOGIN_CARD);
        cards.add(buildGamePanel(), GAME_CARD);
        add(cards, BorderLayout.CENTER);
        setBoardEnabled(false);
    }

    private JPanel buildLoginPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(20, 30, 20, 30));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        JLabel title = new JLabel("Multiplayer Tic-Tac-Toe", JLabel.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        panel.add(title, gbc);

        gbc.gridwidth = 1;
        gbc.gridy++;
        gbc.gridx = 0;
        panel.add(new JLabel("Server Host:"), gbc);
        gbc.gridx = 1;
        panel.add(hostField, gbc);

        gbc.gridy++;
        gbc.gridx = 0;
        panel.add(new JLabel("Port:"), gbc);
        gbc.gridx = 1;
        panel.add(portField, gbc);

        gbc.gridy++;
        gbc.gridx = 0;
        panel.add(new JLabel("Username:"), gbc);
        gbc.gridx = 1;
        panel.add(usernameField, gbc);

        gbc.gridy++;
        gbc.gridx = 0;
        panel.add(new JLabel("Password:"), gbc);
        gbc.gridx = 1;
        panel.add(passwordField, gbc);

        JButton registerButton = new JButton("Register");
        JButton loginButton = new JButton("Login");
        registerButton.addActionListener(e -> sendAuthCommand(Protocol.REGISTER));
        loginButton.addActionListener(e -> sendAuthCommand(Protocol.LOGIN));

        JPanel buttonRow = new JPanel();
        buttonRow.add(registerButton);
        buttonRow.add(loginButton);
        gbc.gridy++;
        gbc.gridx = 0;
        gbc.gridwidth = 2;
        panel.add(buttonRow, gbc);

        gbc.gridy++;
        panel.add(loginStatusLabel, gbc);
        return panel;
    }

    private JPanel buildGamePanel() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel top = new JPanel(new GridLayout(4, 1, 4, 4));
        top.add(userLabel);
        top.add(symbolLabel);
        top.add(opponentLabel);
        top.add(statusLabel);
        panel.add(top, BorderLayout.NORTH);

        JPanel board = new JPanel(new GridLayout(3, 3, 8, 8));
        Font cellFont = new Font(Font.SANS_SERIF, Font.BOLD, 52);
        for (int i = 0; i < boardButtons.length; i++) {
            final int index = i;
            JButton button = new JButton("");
            button.setFont(cellFont);
            button.addActionListener(e -> sendMove(index));
            boardButtons[i] = button;
            board.add(button);
        }
        panel.add(board, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        findMatchButton.addActionListener(e -> {
            sendToServer(Protocol.QUEUE);
            statusLabel.setText("Searching for opponent...");
            findMatchButton.setEnabled(false);
        });
        leaderboardButton.addActionListener(e -> sendToServer(Protocol.LEADERBOARD));
        logoutButton.addActionListener(e -> logout());

        bottom.add(findMatchButton);
        bottom.add(leaderboardButton);
        bottom.add(logoutButton);

        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private void sendAuthCommand(String command) {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        if (username.isBlank() || password.isBlank()) {
            loginStatusLabel.setText("Please enter a username and password.");
            return;
        }
        if (!ensureConnected()) {
            return;
        }
        sendToServer(Protocol.join(command, username, password));
    }

    private boolean ensureConnected() {
        if (connection != null) {
            return true;
        }
        String host = hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            loginStatusLabel.setText("Port must be a number.");
            return false;
        }

        try {
            connection = new ClientConnection(host, port,
                    message -> SwingUtilities.invokeLater(() -> handleServerMessage(message)),
                    () -> SwingUtilities.invokeLater(this::handleDisconnect));
            loginStatusLabel.setText("Connected to server.");
            return true;
        } catch (IOException e) {
            loginStatusLabel.setText("Could not connect: " + e.getMessage());
            connection = null;
            return false;
        }
    }

    private void sendMove(int index) {
        if (!gameInProgress) {
            return;
        }
        int row = index / 3;
        int col = index % 3;
        sendToServer(Protocol.join(Protocol.MOVE, String.valueOf(row), String.valueOf(col)));
    }

    private void sendToServer(String message) {
        if (connection != null) {
            connection.send(message);
        }
    }

    private void logout() {
        if (connection != null) {
            try {
                sendToServer(Protocol.QUIT);
                connection.close();
            } catch (IOException ignored) {
                // Closing is best-effort.
            }
        }

        resetToLoginScreen("Logged out.");
    }

    private void handleServerMessage(String message) {
        String[] parts = message.split(Protocol.DELIM, -1);
        String type = parts[0];
        switch (type) {
            case Protocol.INFO -> setStatus(parts, loginStatusLabel);
            case Protocol.REGISTER_OK -> showInfo(parts.length > 1 ? parts[1] : "Account created.");
            case Protocol.AUTH_OK -> handleAuthOk(parts);
            case Protocol.ERROR -> handleError(parts);
            case Protocol.QUEUE_WAITING -> {
                statusLabel.setText(parts.length > 1 ? parts[1] : "Waiting for another player...");
                findMatchButton.setEnabled(false);
            }
            case Protocol.GAME_START -> handleGameStart(parts);
            case Protocol.STATE -> handleState(parts);
            case Protocol.GAME_OVER -> handleGameOver(parts);
            case Protocol.LEADERBOARD_DATA -> showLeaderboard(parts.length > 1 ? parts[1] : "");
            default -> statusLabel.setText("Unknown server message: " + message);
        }
    }

    private void setStatus(String[] parts, JLabel label) {
        if (parts.length > 1) {
            label.setText(parts[1]);
        }
    }

    private void handleAuthOk(String[] parts) {
        currentUsername = parts.length > 1 ? parts[1] : usernameField.getText().trim();
        userLabel.setText("Logged in as: " + currentUsername);
        loginStatusLabel.setText("Logged in.");
        cardLayout.show(cards, GAME_CARD);
    }

    private void handleError(String[] parts) {
        String error = parts.length > 1 ? parts[1] : "Unknown error.";
        loginStatusLabel.setText(error);
        statusLabel.setText(error);
        JOptionPane.showMessageDialog(this, error, "Server Error", JOptionPane.ERROR_MESSAGE);
        if (!gameInProgress) {
            findMatchButton.setEnabled(true);
        }
    }

    private void handleGameStart(String[] parts) {
        playerSymbol = parts.length > 1 ? parts[1] : "?";
        String opponent = parts.length > 2 ? parts[2] : "Unknown";
        symbolLabel.setText("Symbol: " + playerSymbol);
        opponentLabel.setText("Opponent: " + opponent);
        statusLabel.setText("Game started. Waiting for board state...");
        findMatchButton.setEnabled(false);
        clearBoard();
        gameInProgress = true;
    }

    private void handleState(String[] parts) {
        if (parts.length < 5) {
            return;
        }
        String board = parts[1];
        String turn = parts[2];
        String gameStatus = parts[3];
        String message = parts[4];
        updateBoard(board);
        statusLabel.setText(message);
        gameInProgress = Protocol.IN_PROGRESS.equals(gameStatus);
        boolean isMyTurn = gameInProgress && playerSymbol != null && playerSymbol.equals(turn);
        setBoardEnabled(isMyTurn);
        if (gameInProgress) {
            statusLabel.setText(message + (isMyTurn ? " Your move." : " Opponent's move."));
        }
    }

    private void handleGameOver(String[] parts) {
        gameInProgress = false;
        setBoardEnabled(false);
        findMatchButton.setEnabled(true);
        String message = parts.length > 2 ? parts[2] : "Game over.";
        statusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Game Over", JOptionPane.INFORMATION_MESSAGE);
        sendToServer(Protocol.LEADERBOARD);
    }

    private void updateBoard(String board) {
        for (int i = 0; i < boardButtons.length && i < board.length(); i++) {
            char cell = board.charAt(i);
            boardButtons[i].setText(cell == '-' ? "" : String.valueOf(cell));
        }
    }

    private void clearBoard() {
        for (JButton button : boardButtons) {
            button.setText("");
        }
    }

    private void setBoardEnabled(boolean enabled) {
        for (JButton button : boardButtons) {
            button.setEnabled(enabled && button.getText().isBlank());
        }
    }

    private void showLeaderboard(String encodedRows) {
        String[] columns = {"Rank", "Username", "Wins", "Losses", "Ties"};
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        if (!encodedRows.isBlank()) {
            String[] rows = encodedRows.split(";");
            for (int i = 0; i < rows.length; i++) {
                String[] cells = rows[i].split(",");
                if (cells.length == 4) {
                    model.addRow(new Object[]{i + 1, cells[0], cells[1], cells[2], cells[3]});
                }
            }
        }

        JTable table = new JTable(model);
        JDialog dialog = new JDialog(this, "Leaderboard", true);
        dialog.add(new JScrollPane(table), BorderLayout.CENTER);
        dialog.setSize(420, 300);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void showInfo(String message) {
        loginStatusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Info", JOptionPane.INFORMATION_MESSAGE);
    }

    private void handleDisconnect() {
        resetToLoginScreen("Disconnected from server.");
    }

    private void resetToLoginScreen(String message) {
        connection = null;
        currentUsername = null;
        playerSymbol = null;
        gameInProgress = false;

        userLabel.setText("Not logged in");
        symbolLabel.setText("Symbol: -");
        opponentLabel.setText("Opponent: -");
        statusLabel.setText("Join the matchmaking queue to start.");
        loginStatusLabel.setText(message);

        findMatchButton.setEnabled(true);
        setBoardEnabled(false);
        clearBoard();

        cardLayout.show(cards, LOGIN_CARD);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TicTacToeClient().setVisible(true));
    }
}
