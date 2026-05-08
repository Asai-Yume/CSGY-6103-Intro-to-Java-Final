# Multiplayer Tic-Tac-Toe Java Final Project

This project implements a networked multiplayer Tic-Tac-Toe game in Java. It matches the proposed final project scope by combining three required advanced concepts:

1. **Graphical User Interface:** a Java Swing client with login/register, matchmaking, a clickable Tic-Tac-Toe board, game status text, a logout button, and a leaderboard dialog.
2. **Networking and Multithreading:** a TCP socket server that accepts multiple clients, handles each client on its own thread, pairs players into games, validates moves, and broadcasts real-time state updates.
3. **Database Persistence:** SQLite via JDBC for user accounts, salted password hashes, cumulative wins/losses/ties, and game result records.

The server is authoritative: clients request actions, but the server validates login state, matchmaking, turn order, occupied cells, win/tie state, disconnect forfeits, duplicate-login prevention, and database updates.

[demo video](https://drive.google.com/file/d/1sBDklx54uSQNEArGtqy6LAFFFAu6qc0K/view?usp=drive_link)

## Project Structure
The repository will only contain files in `src/`.

The Java source files are directly under `src/tictactoe/...`.

```text
multiplayer-tictactoe-java/
├── pom.xml
├── README.md
├── data/
│   └── tictactoe.db                         # created automatically when server starts
├── src/
│   └── tictactoe/
│       ├── common/
│       │   └── Protocol.java
│       ├── server/
│       │   ├── TicTacToeServer.java
│       │   ├── ClientHandler.java
│       │   ├── GameSession.java
│       │   ├── DatabaseManager.java
│       │   └── LeaderboardEntry.java
│       └── client/
│           ├── TicTacToeClient.java
│           └── ClientConnection.java
└── target/                                  # generated after running mvn clean package
    ├── classes/
    ├── generated-sources/
    ├── maven-archiver/
    ├── maven-status/
    ├── multiplayer-tictactoe-1.0.0.jar      # runnable shaded JAR with dependencies
    └── original-multiplayer-tictactoe-1.0.0.jar
```

## Requirements

- Java 17 or newer
- Maven 3.8 or newer

Check your versions with:

```bash
java -version
mvn -version
```

## Build

From the project root:

```bash
mvn clean package
```

This produces a shaded JAR in `target/` containing the SQLite JDBC dependency.

## Run the Server

In one terminal:

```bash
java -cp target/multiplayer-tictactoe-1.0.0.jar tictactoe.server.TicTacToeServer
```

Optional arguments:

```bash
java -cp target/multiplayer-tictactoe-1.0.0.jar tictactoe.server.TicTacToeServer <port> <database-path>
```

Example:

```bash
java -cp target/multiplayer-tictactoe-1.0.0.jar tictactoe.server.TicTacToeServer 5000 data/tictactoe.db
```

When the server starts successfully, you should see something like:

```text
Multiplayer Tic-Tac-Toe server started on port 5000
```

If you see SLF4J warnings such as:

```text
SLF4J: Failed to load class "org.slf4j.impl.StaticLoggerBinder".
SLF4J: Defaulting to no-operation (NOP) logger implementation
```

the server can still run. Those messages are logging warnings from a dependency and do not mean the game failed to start.

## Run Two Clients

Open two additional terminals. In each one, run:

```bash
java -cp target/multiplayer-tictactoe-1.0.0.jar tictactoe.client.TicTacToeClient
```

Then:

1. Keep host as `localhost` and port as `5000`.
2. Register two accounts, for example `player1` and `player2`.
3. Log in with each account in a separate client window.
4. Click **Find Match** on both clients.
5. Play the game using the clickable 3x3 board.
6. Open **Leaderboard** to see persisted results.
7. Click **Logout** to disconnect and return to the login screen.

## Maven Exec Run Option

You can also run the classes directly with Maven.

Start the server:

```bash
mvn exec:java -Dexec.mainClass="tictactoe.server.TicTacToeServer"
```

Start a client:

```bash
mvn exec:java -Dexec.mainClass="tictactoe.client.TicTacToeClient"
```

To play locally, keep the server running and start two separate client instances.

## VS Code / IntelliJ Notes

If using VS Code or IntelliJ, import the folder as a Maven project.

Run this class first:

```text
tictactoe.server.TicTacToeServer
```

Then run this class twice:

```text
tictactoe.client.TicTacToeClient
```

The package declaration at the top of each Java file should match the revised folder structure. For example:

```java
package tictactoe.client;
```

and:

```java
package tictactoe.server;
```

## Login, Logout, and Duplicate Login Behavior

The server prevents the same account from being logged in from two active clients at the same time.

Expected behavior:

```text
userA logs in on Client 1  -> allowed
userA logs in on Client 2  -> rejected
userA logs out on Client 1 -> userA can log in again
```

This is handled on the server side using an in-memory logged-in user map. The cleanup should happen in the server disconnect flow:

```java
public void handleDisconnect(ClientHandler player) {
    removeWaitingPlayer(player);

    GameSession session = player.getCurrentSession();
    if (session != null) {
        session.handleDisconnect(player);
    }

    unregisterLogin(player);
}
```

The client also has a logout button. The client-side disconnect handler should be the no-argument version:

```java
private void handleDisconnect() {
    resetToLoginScreen("Disconnected from server.");
}
```

Do not paste the server-side `handleDisconnect(ClientHandler player)` method into `TicTacToeClient.java`. That method belongs in `TicTacToeServer.java`.

## Database Tables

The server creates the database automatically at `data/tictactoe.db`.

- `users`: stores username, salted password hash, salt, and account creation time.
- `stats`: stores cumulative wins, losses, and ties by user.
- `game_records`: stores completed game records, including player X, player O, winner, result, and completion time.

## Protocol Summary

The client and server use a simple line-based protocol over TCP sockets. Examples:

```text
LOGIN|player1|password
REGISTER|player2|password
QUEUE
MOVE|0|2
LEADERBOARD
QUIT
```

Server responses include:

```text
AUTH_OK|player1
QUEUE_WAITING|Waiting for another player...
GAME_START|X|player2
STATE|X--O-----|X|IN_PROGRESS|Move accepted. It is now X's turn.
GAME_OVER|X|player1 won the game.
LEADERBOARD_DATA|player1,1,0,0;player2,0,1,0
ERROR|This account is already logged in on another client.
```

## Advanced Concepts

| Requirement | Implementation |
|---|---|
| GUI | `TicTacToeClient` uses Swing cards, forms, board buttons, labels, dialogs, logout button, and leaderboard table. |
| Networking | `TicTacToeServer`, `ClientHandler`, and `ClientConnection` use Java sockets for real-time multiplayer communication. |
| Threads / Concurrency | The server uses `ExecutorService` for multiple client threads, synchronized matchmaking, synchronized game-state mutation, and concurrent duplicate-login tracking. |
| Database | `DatabaseManager` uses SQLite/JDBC with transactions for registration and game result updates. |

## Common Issues

### Server starts but shows SLF4J warnings

This is usually harmless. The important line is the server-start message.

### Maven cannot find source files

Make sure the project structure is:

```text
src/tictactoe/...
```

and make sure `pom.xml` includes:

```xml
<sourceDirectory>src</sourceDirectory>
```

### Client cannot connect

Make sure the server is running first, and make sure the client is using:

```text
Host: localhost
Port: 5000
```
