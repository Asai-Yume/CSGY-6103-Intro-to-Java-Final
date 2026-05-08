package tictactoe.server;

import java.sql.SQLException;
import java.util.Arrays;

import tictactoe.common.Protocol;

/**
 * Authoritative game state for a matched pair of clients.
 *
 * All mutations are synchronized on a lock to make move validation atomic even
 * when both clients send messages at nearly the same time.
 */
public class GameSession {
    private final ClientHandler playerX;
    private final ClientHandler playerO;
    private final DatabaseManager databaseManager;
    private final Object lock = new Object();
    private final char[] board = new char[9];

    private char currentTurn = 'X';
    private boolean active = true;

    public GameSession(ClientHandler playerX, ClientHandler playerO, DatabaseManager databaseManager) {
        this.playerX = playerX;
        this.playerO = playerO;
        this.databaseManager = databaseManager;
        Arrays.fill(board, '-');
    }

    public void start() {
        playerX.send(Protocol.join(Protocol.GAME_START, "X", playerO.getUsername()));
        playerO.send(Protocol.join(Protocol.GAME_START, "O", playerX.getUsername()));
        broadcastState("Game started. X goes first.");
    }

    public void handleMove(ClientHandler player, int row, int col) {
        synchronized (lock) {
            if (!active) {
                player.send(Protocol.join(Protocol.ERROR, "This game is already finished."));
                return;
            }
            if (row < 0 || row > 2 || col < 0 || col > 2) {
                player.send(Protocol.join(Protocol.ERROR, "Move must be within the 3x3 board."));
                return;
            }
            char symbol = getSymbol(player);
            if (symbol == '?') {
                player.send(Protocol.join(Protocol.ERROR, "You are not part of this game."));
                return;
            }
            if (symbol != currentTurn) {
                player.send(Protocol.join(Protocol.ERROR, "It is not your turn."));
                return;
            }

            int index = row * 3 + col;
            if (board[index] != '-') {
                player.send(Protocol.join(Protocol.ERROR, "That cell is already occupied."));
                return;
            }

            board[index] = symbol;
            char winner = findWinner();
            if (winner != '-') {
                active = false;
                String winnerUsername = getPlayerBySymbol(winner).getUsername();
                saveWin(winnerUsername);
                broadcastState("Game over. " + winnerUsername + " won!");
                broadcast(Protocol.join(Protocol.GAME_OVER, String.valueOf(winner), winnerUsername + " won the game."));
                clearSessionReferences();
            } else if (isBoardFull()) {
                active = false;
                saveTie();
                broadcastState("Game over. The game ended in a tie.");
                broadcast(Protocol.join(Protocol.GAME_OVER, "TIE", "The game ended in a tie."));
                clearSessionReferences();
            } else {
                currentTurn = currentTurn == 'X' ? 'O' : 'X';
                broadcastState("Move accepted. It is now " + currentTurn + "'s turn.");
            }
        }
    }

    public void handleDisconnect(ClientHandler disconnectedPlayer) {
        synchronized (lock) {
            if (!active) {
                clearSessionReferences();
                return;
            }
            active = false;
            ClientHandler winner = disconnectedPlayer == playerX ? playerO : playerX;
            if (winner != null && winner.isConnected()) {
                saveWin(winner.getUsername());
                winner.send(Protocol.join(Protocol.GAME_OVER, getSymbolAsString(winner),
                        "Opponent disconnected. You win by forfeit."));
                winner.send(Protocol.join(Protocol.STATE, boardAsString(), String.valueOf(currentTurn), Protocol.FINISHED,
                        "Opponent disconnected. You win by forfeit."));
            }
            clearSessionReferences();
        }
    }

    private void saveWin(String winnerUsername) {
        try {
            databaseManager.recordWin(playerX.getUsername(), playerO.getUsername(), winnerUsername);
        } catch (SQLException e) {
            broadcast(Protocol.join(Protocol.ERROR, "Could not save game result: " + e.getMessage()));
        }
    }

    private void saveTie() {
        try {
            databaseManager.recordTie(playerX.getUsername(), playerO.getUsername());
        } catch (SQLException e) {
            broadcast(Protocol.join(Protocol.ERROR, "Could not save game result: " + e.getMessage()));
        }
    }

    private char getSymbol(ClientHandler player) {
        if (player == playerX) {
            return 'X';
        }
        if (player == playerO) {
            return 'O';
        }
        return '?';
    }

    private String getSymbolAsString(ClientHandler player) {
        return String.valueOf(getSymbol(player));
    }

    private ClientHandler getPlayerBySymbol(char symbol) {
        return symbol == 'X' ? playerX : playerO;
    }

    private char findWinner() {
        int[][] lines = {
                {0, 1, 2}, {3, 4, 5}, {6, 7, 8},
                {0, 3, 6}, {1, 4, 7}, {2, 5, 8},
                {0, 4, 8}, {2, 4, 6}
        };
        for (int[] line : lines) {
            char a = board[line[0]];
            if (a != '-' && a == board[line[1]] && a == board[line[2]]) {
                return a;
            }
        }
        return '-';
    }

    private boolean isBoardFull() {
        for (char cell : board) {
            if (cell == '-') {
                return false;
            }
        }
        return true;
    }

    private void broadcastState(String message) {
        broadcast(Protocol.join(Protocol.STATE, boardAsString(), String.valueOf(currentTurn),
                active ? Protocol.IN_PROGRESS : Protocol.FINISHED, message));
    }

    private String boardAsString() {
        return new String(board);
    }

    private void broadcast(String message) {
        playerX.send(message);
        playerO.send(message);
    }

    private void clearSessionReferences() {
        playerX.setCurrentSession(null);
        playerO.setCurrentSession(null);
    }
}
