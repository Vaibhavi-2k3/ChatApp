package com.chatapp.server;

import com.chatapp.server.config.ServerConfig;
import com.chatapp.server.db.DataSourceFactory;
import com.chatapp.server.db.SchemaInitializer;
import com.chatapp.server.net.ChatServer;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CountDownLatch;

/**
 * Entry point for running the PulseChat socket server.
 */
public class ChatServerApp {
    private static final Logger log = LoggerFactory.getLogger(ChatServerApp.class);

    public static void main(String[] args) throws Exception {
        boolean embedded = false;
        Integer portOverride = null;
        for (String arg : args) {
            if ("--embedded".equalsIgnoreCase(arg)) {
                embedded = true;
            } else if (arg.matches("\\d+")) {
                portOverride = Integer.parseInt(arg);
            }
        }

        ServerConfig config = ServerConfig.load(embedded);
        int port = portOverride != null ? portOverride : config.port();

        log.info("Initializing database ({}): {}",
                embedded ? "Embedded MySQL-compatible H2" : "MySQL", config.dbUrl());
        HikariDataSource dataSource = DataSourceFactory.create(config);
        SchemaInitializer.initialize(dataSource);

        ChatServer server = new ChatServer(port, dataSource);
        server.start();

        CountDownLatch shutdownLatch = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutting down PulseChat server...");
            server.close();
            dataSource.close();
            shutdownLatch.countDown();
        }, "pulse-shutdown"));

        shutdownLatch.await();
    }
}
