package tictactoe.server;

import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * SQLite persistence layer.
 *
 * Stores user credentials, cumulative win/loss/tie stats, and individual game records.
 * The public methods are synchronized because multiple server threads may finish games
 * or authenticate users at the same time.
 */
public class DatabaseManager {
    private static final SecureRandom RNG = new SecureRandom();
    private static final int HASH_ITERATIONS = 65_536;
    private static final int HASH_BITS = 256;

    private final String jdbcUrl;

    public DatabaseManager(String dbFilePath) throws SQLException {
        this.jdbcUrl = "jdbc:sqlite:" + dbFilePath;
        initializeSchema();
    }

    private Connection openConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    private void initializeSchema() throws SQLException {
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS users (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        username TEXT NOT NULL UNIQUE,
                        password_hash TEXT NOT NULL,
                        salt TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS stats (
                        user_id INTEGER PRIMARY KEY,
                        wins INTEGER NOT NULL DEFAULT 0,
                        losses INTEGER NOT NULL DEFAULT 0,
                        ties INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS game_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        player_x TEXT NOT NULL,
                        player_o TEXT NOT NULL,
                        winner TEXT,
                        result TEXT NOT NULL,
                        completed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
        }
    }

    public synchronized boolean registerUser(String username, String password) throws SQLException {
        String salt = generateSalt();
        String hash = hashPassword(password, salt);

        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                long userId;
                try (PreparedStatement insertUser = connection.prepareStatement(
                        "INSERT INTO users(username, password_hash, salt) VALUES (?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    insertUser.setString(1, username);
                    insertUser.setString(2, hash);
                    insertUser.setString(3, salt);
                    insertUser.executeUpdate();
                    try (ResultSet keys = insertUser.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Could not retrieve new user id.");
                        }
                        userId = keys.getLong(1);
                    }
                }

                try (PreparedStatement insertStats = connection.prepareStatement(
                        "INSERT INTO stats(user_id, wins, losses, ties) VALUES (?, 0, 0, 0)")) {
                    insertStats.setLong(1, userId);
                    insertStats.executeUpdate();
                }
                connection.commit();
                return true;
            } catch (SQLException e) {
                connection.rollback();
                if (e.getMessage() != null && e.getMessage().toLowerCase().contains("unique")) {
                    return false;
                }
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public synchronized boolean authenticate(String username, String password) throws SQLException {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT password_hash, salt FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return false;
                }
                String storedHash = resultSet.getString("password_hash");
                String salt = resultSet.getString("salt");
                return storedHash.equals(hashPassword(password, salt));
            }
        }
    }

    public synchronized void recordWin(String playerX, String playerO, String winner) throws SQLException {
        String loser = winner.equals(playerX) ? playerO : playerX;
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                incrementStat(connection, winner, "wins");
                incrementStat(connection, loser, "losses");
                insertGameRecord(connection, playerX, playerO, winner, "WIN");
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public synchronized void recordTie(String playerX, String playerO) throws SQLException {
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                incrementStat(connection, playerX, "ties");
                incrementStat(connection, playerO, "ties");
                insertGameRecord(connection, playerX, playerO, null, "TIE");
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private void incrementStat(Connection connection, String username, String column) throws SQLException {
        String sql = "UPDATE stats SET " + column + " = " + column + " + 1 "
                + "WHERE user_id = (SELECT id FROM users WHERE username = ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            statement.executeUpdate();
        }
    }

    private void insertGameRecord(Connection connection, String playerX, String playerO, String winner, String result)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO game_records(player_x, player_o, winner, result) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, playerX);
            statement.setString(2, playerO);
            statement.setString(3, winner);
            statement.setString(4, result);
            statement.executeUpdate();
        }
    }

    public synchronized List<LeaderboardEntry> getLeaderboard(int limit) throws SQLException {
        List<LeaderboardEntry> entries = new ArrayList<>();
        String sql = """
                SELECT u.username, s.wins, s.losses, s.ties
                FROM users u
                JOIN stats s ON s.user_id = u.id
                ORDER BY s.wins DESC, s.ties DESC, s.losses ASC, u.username ASC
                LIMIT ?
                """;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    entries.add(new LeaderboardEntry(
                            resultSet.getString("username"),
                            resultSet.getInt("wins"),
                            resultSet.getInt("losses"),
                            resultSet.getInt("ties")));
                }
            }
        }
        return entries;
    }

    private static String generateSalt() {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    private static String hashPassword(String password, String salt) {
        try {
            byte[] saltBytes = Base64.getDecoder().decode(salt.getBytes(StandardCharsets.UTF_8));
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), saltBytes, HASH_ITERATIONS, HASH_BITS);
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = factory.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Could not hash password.", e);
        }
    }
}
