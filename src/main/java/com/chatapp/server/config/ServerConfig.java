package com.chatapp.server.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Loads server and MySQL configuration from config.properties and environment overrides.
 */
public record ServerConfig(
        int port,
        String dbUrl,
        String dbUser,
        String dbPassword,
        int dbPoolSize
) {
    public static ServerConfig load() {
        return load(false);
    }

    public static ServerConfig load(boolean embeddedFlag) {
        Properties props = new Properties();
        try (InputStream in = ServerConfig.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException ignored) {
        }

        Path localOverride = Path.of("config.properties");
        if (Files.isRegularFile(localOverride)) {
            try (InputStream in = Files.newInputStream(localOverride)) {
                props.load(in);
            } catch (IOException ignored) {
            }
        }

        boolean useEmbedded = embeddedFlag
                || Boolean.parseBoolean(System.getProperty("chat.embedded", "false"))
                || Boolean.parseBoolean(System.getenv("CHAT_EMBEDDED_DB"));

        int port = parseInt(envOrProp("CHAT_SERVER_PORT", props, "server.port", "5555"), 5555);
        int poolSize = parseInt(envOrProp("CHAT_DB_POOL_SIZE", props, "db.poolSize", "10"), 10);

        if (useEmbedded) {
            String embeddedUrl = "jdbc:h2:file:./data/pulse_chat;MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE";
            return new ServerConfig(port, embeddedUrl, "sa", "", poolSize);
        }

        String dbUrl = envOrProp("CHAT_DB_URL", props, "db.url",
                "jdbc:mysql://localhost:3306/pulse_chat?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String dbUser = envOrProp("CHAT_DB_USER", props, "db.user", "root");
        String dbPassword = envOrProp("CHAT_DB_PASSWORD", props, "db.password", "");

        return new ServerConfig(port, dbUrl, dbUser, dbPassword, poolSize);
    }

    private static String envOrProp(String envKey, Properties props, String propKey, String fallback) {
        String sysProp = System.getProperty(propKey);
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        return props.getProperty(propKey, fallback).trim();
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
