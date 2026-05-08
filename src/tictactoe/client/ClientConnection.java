package tictactoe.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.function.Consumer;

/** Thin socket wrapper used by the Swing UI. */
public class ClientConnection implements AutoCloseable {
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final Thread readerThread;

    public ClientConnection(String host, int port, Consumer<String> messageHandler, Runnable disconnectHandler)
            throws IOException {
        this.socket = new Socket(host, port);
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        this.out = new PrintWriter(socket.getOutputStream(), true);
        this.readerThread = new Thread(() -> readLoop(messageHandler, disconnectHandler), "server-reader");
        this.readerThread.setDaemon(true);
        this.readerThread.start();
    }

    private void readLoop(Consumer<String> messageHandler, Runnable disconnectHandler) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                messageHandler.accept(line);
            }
        } catch (IOException ignored) {
            // The UI will be notified below.
        } finally {
            disconnectHandler.run();
        }
    }

    public void send(String message) {
        out.println(message);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
