package com.chatapp.server.net;

import com.chatapp.server.auth.AuthService;
import com.chatapp.server.db.ConversationRepository;
import com.chatapp.server.db.MessageRepository;
import com.chatapp.server.db.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.Closeable;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-client TCP socket server backed by Java 21 virtual threads and MySQL repositories.
 */
public class ChatServer implements Closeable {
    private static final Logger log = LoggerFactory.getLogger(ChatServer.class);

    private final int requestedPort;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final SessionRegistry sessionRegistry = new SessionRegistry();
    private final Set<ClientHandler> activeHandlers = ConcurrentHashMap.newKeySet();

    private ServerSocket serverSocket;
    private ExecutorService executor;
    private volatile boolean running;

    public ChatServer(int port, DataSource dataSource) {
        this.requestedPort = port;
        this.userRepository = new UserRepository(dataSource);
        this.authService = new AuthService(userRepository);
        this.conversationRepository = new ConversationRepository(dataSource);
        this.messageRepository = new MessageRepository(dataSource);
    }

    public void start() throws IOException {
        if (running) {
            return;
        }
        serverSocket = new ServerSocket(requestedPort);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        running = true;
        log.info("PulseChat server listening on port {}", getPort());

        executor.submit(this::acceptLoop);
    }

    private void acceptLoop() {
        while (running && !serverSocket.isClosed()) {
            try {
                Socket clientSocket = serverSocket.accept();
                clientSocket.setTcpNoDelay(true);
                clientSocket.setKeepAlive(true);
                ClientHandler handler = new ClientHandler(
                        clientSocket,
                        authService,
                        userRepository,
                        conversationRepository,
                        messageRepository,
                        sessionRegistry
                );
                activeHandlers.add(handler);
                executor.submit(() -> {
                    try {
                        handler.run();
                    } finally {
                        activeHandlers.remove(handler);
                    }
                });
            } catch (IOException e) {
                if (running) {
                    log.warn("Error accepting client connection: {}", e.getMessage());
                }
            }
        }
    }

    public int getPort() {
        return serverSocket != null ? serverSocket.getLocalPort() : requestedPort;
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void close() {
        running = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        for (ClientHandler handler : activeHandlers) {
            handler.closeSocket();
        }
        activeHandlers.clear();
        if (executor != null) {
            executor.shutdownNow();
        }
        log.info("PulseChat server stopped.");
    }
}
