package com.chatapp.server.db;

import com.chatapp.common.model.ChatMessage;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * JDBC repository for persistent chat messages and paginated history retrieval.
 */
public class MessageRepository {
    private final DataSource dataSource;

    public record HistorySlice(List<ChatMessage> messages, boolean hasMore) {
    }

    public MessageRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public ChatMessage saveMessage(long conversationId, long senderId, String content) throws SQLException {
        String insertSql = "INSERT INTO messages (conversation_id, sender_id, content) VALUES (?, ?, ?)";
        long messageId;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, conversationId);
            ps.setLong(2, senderId);
            ps.setString(3, content);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Failed to retrieve generated message id");
                }
                messageId = keys.getLong(1);
            }
        }

        String selectSql = """
                SELECT m.id, m.conversation_id, m.sender_id, u.username, u.display_name, m.content, m.created_at
                FROM messages m
                JOIN users u ON u.id = m.sender_id
                WHERE m.id = ?
                """;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setLong(1, messageId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapMessage(rs);
                }
                return new ChatMessage(messageId, conversationId, senderId, "", "", content, Instant.now());
            }
        }
    }

    public HistorySlice getHistory(long conversationId, Long beforeMessageId, int limit) throws SQLException {
        int clampedLimit = Math.max(1, Math.min(limit, 100));
        int fetchCount = clampedLimit + 1;

        String sql = beforeMessageId == null
                ? """
                  SELECT m.id, m.conversation_id, m.sender_id, u.username, u.display_name, m.content, m.created_at
                  FROM messages m
                  JOIN users u ON u.id = m.sender_id
                  WHERE m.conversation_id = ?
                  ORDER BY m.id DESC
                  LIMIT ?
                  """
                : """
                  SELECT m.id, m.conversation_id, m.sender_id, u.username, u.display_name, m.content, m.created_at
                  FROM messages m
                  JOIN users u ON u.id = m.sender_id
                  WHERE m.conversation_id = ? AND m.id < ?
                  ORDER BY m.id DESC
                  LIMIT ?
                  """;

        List<ChatMessage> descRows = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            if (beforeMessageId == null) {
                ps.setInt(2, fetchCount);
            } else {
                ps.setLong(2, beforeMessageId);
                ps.setInt(3, fetchCount);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    descRows.add(mapMessage(rs));
                }
            }
        }

        boolean hasMore = descRows.size() > clampedLimit;
        if (hasMore) {
            descRows.remove(descRows.size() - 1);
        }
        Collections.reverse(descRows);
        return new HistorySlice(descRows, hasMore);
    }

    private ChatMessage mapMessage(ResultSet rs) throws SQLException {
        return new ChatMessage(
                rs.getLong("id"),
                rs.getLong("conversation_id"),
                rs.getLong("sender_id"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("content"),
                rs.getTimestamp("created_at").toInstant()
        );
    }
}
