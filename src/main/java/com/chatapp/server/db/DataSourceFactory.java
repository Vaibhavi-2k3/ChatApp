package com.chatapp.server.db;

import com.chatapp.server.config.ServerConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Creates configured HikariCP connection pools for MySQL (or test JDBC sources).
 */
public final class DataSourceFactory {
    private DataSourceFactory() {
    }

    public static HikariDataSource create(ServerConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(config.dbUrl());
        hikari.setUsername(config.dbUser());
        hikari.setPassword(config.dbPassword());
        hikari.setMaximumPoolSize(Math.max(2, config.dbPoolSize()));
        hikari.setMinimumIdle(2);
        hikari.setConnectionTimeout(10_000);
        hikari.setPoolName("PulseChatPool");
        return new HikariDataSource(hikari);
    }
}
