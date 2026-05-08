package tictactoe.common;

/**
 * A tiny line-based protocol used by both the Swing client and the socket server.
 *
 * Messages are separated by the pipe character. Usernames are validated to avoid
 * spaces/pipes, which keeps the protocol easy to read for a class demo.
 */
public final class Protocol {
    private Protocol() {
    }

    public static final String DELIM = "\\|";
    public static final String SEP = "|";

    // Client -> server commands
    public static final String REGISTER = "REGISTER";
    public static final String LOGIN = "LOGIN";
    public static final String QUEUE = "QUEUE";
    public static final String MOVE = "MOVE";
    public static final String LEADERBOARD = "LEADERBOARD";
    public static final String QUIT = "QUIT";

    // Server -> client responses/events
    public static final String REGISTER_OK = "REGISTER_OK";
    public static final String AUTH_OK = "AUTH_OK";
    public static final String ERROR = "ERROR";
    public static final String INFO = "INFO";
    public static final String QUEUE_WAITING = "QUEUE_WAITING";
    public static final String GAME_START = "GAME_START";
    public static final String STATE = "STATE";
    public static final String GAME_OVER = "GAME_OVER";
    public static final String LEADERBOARD_DATA = "LEADERBOARD_DATA";

    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String FINISHED = "FINISHED";

    public static String join(String... parts) {
        return String.join(SEP, parts);
    }
}
