package com.chatapp.server.db;

import com.chatapp.common.model.UserSummary;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * JDBC repository for user accounts and directory lookups.
 */
public class UserRepository {
    private final DataSource dataSource;

    public record UserRecord(long id, String username, String displayName, String passwordHash, String passwordSalt) {
        public UserSummary toSummary(boolean online) {
            return new UserSummary(id, username, displayName, online);
        }
    }

    public static class DuplicateUsernameException extends RuntimeException {
        public DuplicateUsernameException(String username) {
            super("Username '" + username + "' is already taken.");
        }
    }

    public UserRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public UserRecord createUser(String username, String displayName, String passwordHash, String passwordSalt)
            throws SQLException {
        String sql = "INSERT INTO users (username, display_name, password_hash, password_salt) VALUES (?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, displayName);
            ps.setString(3, passwordHash);
            ps.setString(4, passwordSalt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new UserRecord(id, username, displayName, passwordHash, passwordSalt);
                }
            }
            throw new SQLException("Failed to retrieve generated user id");
        } catch (SQLException e) {
            if (e.getSQLState() != null && e.getSQLState().startsWith("23")) {
                throw new DuplicateUsernameException(username);
            }
            throw e;
        }
    }

    public Optional<UserRecord> findByUsername(String username) throws SQLException {
        String sql = "SELECT id, username, display_name, password_hash, password_salt FROM users WHERE username = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRecord(rs));
                }
                return Optional.empty();
            }
        }
    }

    public Optional<UserRecord> findById(long id) throws SQLException {
        String sql = "SELECT id, username, display_name, password_hash, password_salt FROM users WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRecord(rs));
                }
                return Optional.empty();
            }
        }
    }

    public List<UserSummary> listAllUsers(Set<Long> onlineUserIds) throws SQLException {
        String sql = "SELECT id, username, display_name FROM users ORDER BY display_name ASC, username ASC";
        List<UserSummary> users = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long id = rs.getLong("id");
                users.add(new UserSummary(
                        id,
                        rs.getString("username"),
                        rs.getString("display_name"),
                        onlineUserIds.contains(id)
                ));
            }
        }
        return users;
    }

    private UserRecord mapRecord(ResultSet rs) throws SQLException {
        return new UserRecord(
                rs.getLong("id"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("password_hash"),
                rs.getString("password_salt")
        );
    }
}
