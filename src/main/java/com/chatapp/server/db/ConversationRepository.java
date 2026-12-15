package com.chatapp.server.db;

import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.ConversationType;
import com.chatapp.common.model.UserSummary;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * JDBC repository for direct (1-on-1) and group conversations and membership.
 */
public class ConversationRepository {
    private final DataSource dataSource;

    public ConversationRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public long getOrCreateDirectConversation(long userA, long userB) throws SQLException {
        if (userA == userB) {
            throw new IllegalArgumentException("Cannot start a direct chat with yourself.");
        }
        long minId = Math.min(userA, userB);
        long maxId = Math.max(userA, userB);
        String directKey = minId + ":" + maxId;

        Optional<Long> existing = findDirectConversationId(directKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String insertConv = "INSERT INTO conversations (type, name, direct_key, created_by) VALUES (?, NULL, ?, ?)";
                long convId;
                try (PreparedStatement ps = conn.prepareStatement(insertConv, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, ConversationType.DIRECT.name());
                    ps.setString(2, directKey);
                    ps.setLong(3, userA);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Failed to retrieve generated conversation id");
                        }
                        convId = keys.getLong(1);
                    }
                }

                String insertMember = "INSERT INTO conversation_members (conversation_id, user_id, role) VALUES (?, ?, 'MEMBER')";
                try (PreparedStatement ps = conn.prepareStatement(insertMember)) {
                    ps.setLong(1, convId);
                    ps.setLong(2, minId);
                    ps.addBatch();
                    ps.setLong(1, convId);
                    ps.setLong(2, maxId);
                    ps.addBatch();
                    ps.executeBatch();
                }

                conn.commit();
                return convId;
            } catch (SQLException e) {
                conn.rollback();
                if (e.getSQLState() != null && e.getSQLState().startsWith("23")) {
                    return findDirectConversationId(directKey)
                            .orElseThrow(() -> e);
                }
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public long createGroupConversation(long creatorId, String groupName, List<Long> memberIds) throws SQLException {
        Set<Long> uniqueMembers = new LinkedHashSet<>();
        uniqueMembers.add(creatorId);
        if (memberIds != null) {
            uniqueMembers.addAll(memberIds);
        }

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String insertConv = "INSERT INTO conversations (type, name, direct_key, created_by) VALUES (?, ?, NULL, ?)";
                long convId;
                try (PreparedStatement ps = conn.prepareStatement(insertConv, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, ConversationType.GROUP.name());
                    ps.setString(2, groupName);
                    ps.setLong(3, creatorId);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Failed to retrieve generated group id");
                        }
                        convId = keys.getLong(1);
                    }
                }

                String insertMember = "INSERT INTO conversation_members (conversation_id, user_id, role) VALUES (?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(insertMember)) {
                    for (Long memberId : uniqueMembers) {
                        ps.setLong(1, convId);
                        ps.setLong(2, memberId);
                        ps.setString(3, memberId == creatorId ? "ADMIN" : "MEMBER");
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }

                conn.commit();
                return convId;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public boolean addMemberToGroup(long conversationId, long targetUserId) throws SQLException {
        Optional<ConversationType> typeOpt = getConversationType(conversationId);
        if (typeOpt.isEmpty() || typeOpt.get() != ConversationType.GROUP) {
            throw new IllegalArgumentException("Members can only be added to group conversations.");
        }
        if (isMember(conversationId, targetUserId)) {
            return false;
        }
        String sql = "INSERT INTO conversation_members (conversation_id, user_id, role) VALUES (?, ?, 'MEMBER')";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            ps.setLong(2, targetUserId);
            ps.executeUpdate();
            return true;
        }
    }

    public boolean removeMemberFromGroup(long conversationId, long userId) throws SQLException {
        Optional<ConversationType> typeOpt = getConversationType(conversationId);
        if (typeOpt.isEmpty() || typeOpt.get() != ConversationType.GROUP) {
            throw new IllegalArgumentException("Can only leave group conversations.");
        }
        String sql = "DELETE FROM conversation_members WHERE conversation_id = ? AND user_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            ps.setLong(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean isMember(long conversationId, long userId) throws SQLException {
        String sql = "SELECT 1 FROM conversation_members WHERE conversation_id = ? AND user_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            ps.setLong(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public List<Long> listMemberIds(long conversationId) throws SQLException {
        String sql = "SELECT user_id FROM conversation_members WHERE conversation_id = ?";
        List<Long> ids = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong("user_id"));
                }
            }
        }
        return ids;
    }

    public List<UserSummary> listGroupMembers(long conversationId, Set<Long> onlineUserIds) throws SQLException {
        String sql = """
                SELECT u.id, u.username, u.display_name
                FROM conversation_members cm
                JOIN users u ON u.id = cm.user_id
                WHERE cm.conversation_id = ?
                ORDER BY CASE WHEN cm.role = 'ADMIN' THEN 0 ELSE 1 END, u.display_name ASC
                """;
        List<UserSummary> members = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    members.add(new UserSummary(
                            id,
                            rs.getString("username"),
                            rs.getString("display_name"),
                            onlineUserIds.contains(id)
                    ));
                }
            }
        }
        return members;
    }

    public List<ConversationSummary> listConversationsForUser(long userId, Set<Long> onlineUserIds) throws SQLException {
        String sql = buildSummaryQuery(false);
        List<ConversationSummary> list = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, userId);
            ps.setLong(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSummary(rs, onlineUserIds));
                }
            }
        }
        return list;
    }

    public Optional<ConversationSummary> getConversationSummaryForUser(long conversationId, long userId, Set<Long> onlineUserIds)
            throws SQLException {
        String sql = buildSummaryQuery(true);
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, userId);
            ps.setLong(3, userId);
            ps.setLong(4, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapSummary(rs, onlineUserIds));
                }
                return Optional.empty();
            }
        }
    }

    public void markAsRead(long conversationId, long userId, long lastReadMessageId) throws SQLException {
        String sql = """
                UPDATE conversation_members
                SET last_read_message_id = CASE
                    WHEN last_read_message_id < ? THEN ?
                    ELSE last_read_message_id
                END
                WHERE conversation_id = ? AND user_id = ?
                """;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, lastReadMessageId);
            ps.setLong(2, lastReadMessageId);
            ps.setLong(3, conversationId);
            ps.setLong(4, userId);
            ps.executeUpdate();
        }
    }

    private Optional<Long> findDirectConversationId(String directKey) throws SQLException {
        String sql = "SELECT id FROM conversations WHERE direct_key = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, directKey);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getLong("id"));
                }
                return Optional.empty();
            }
        }
    }

    private Optional<ConversationType> getConversationType(long conversationId) throws SQLException {
        String sql = "SELECT type FROM conversations WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(ConversationType.valueOf(rs.getString("type")));
                }
                return Optional.empty();
            }
        }
    }

    private String buildSummaryQuery(boolean singleConversation) {
        String whereExtra = singleConversation ? " AND c.id = ?" : "";
        return """
                SELECT c.id,
                       c.type,
                       c.name,
                       c.created_at,
                       (SELECT COUNT(*) FROM conversation_members cm_cnt WHERE cm_cnt.conversation_id = c.id) AS member_count,
                       (SELECT u_peer.id
                        FROM conversation_members cm_peer
                        JOIN users u_peer ON u_peer.id = cm_peer.user_id
                        WHERE cm_peer.conversation_id = c.id AND cm_peer.user_id <> ?
                        LIMIT 1) AS peer_user_id,
                       (SELECT u_peer.display_name
                        FROM conversation_members cm_peer
                        JOIN users u_peer ON u_peer.id = cm_peer.user_id
                        WHERE cm_peer.conversation_id = c.id AND cm_peer.user_id <> ?
                        LIMIT 1) AS peer_display_name,
                       (SELECT m.content
                        FROM messages m
                        WHERE m.conversation_id = c.id
                        ORDER BY m.id DESC
                        LIMIT 1) AS last_message_preview,
                       (SELECT m.created_at
                        FROM messages m
                        WHERE m.conversation_id = c.id
                        ORDER BY m.id DESC
                        LIMIT 1) AS last_message_at,
                       (SELECT COUNT(*)
                        FROM messages m
                        WHERE m.conversation_id = c.id
                          AND m.id > cm.last_read_message_id
                          AND m.sender_id <> cm.user_id) AS unread_count
                FROM conversations c
                JOIN conversation_members cm ON cm.conversation_id = c.id
                WHERE cm.user_id = ?""" + whereExtra + """
                
                ORDER BY COALESCE(
                    (SELECT MAX(m2.created_at) FROM messages m2 WHERE m2.conversation_id = c.id),
                    c.created_at
                ) DESC, c.id DESC
                """;
    }

    private ConversationSummary mapSummary(ResultSet rs, Set<Long> onlineUserIds) throws SQLException {
        ConversationSummary summary = new ConversationSummary();
        summary.setId(rs.getLong("id"));
        ConversationType type = ConversationType.valueOf(rs.getString("type"));
        summary.setType(type);
        summary.setMemberCount(rs.getInt("member_count"));

        long peerIdRaw = rs.getLong("peer_user_id");
        Long peerId = rs.wasNull() ? null : peerIdRaw;
        if (type == ConversationType.DIRECT) {
            summary.setPeerUserId(peerId);
            String peerDisplay = rs.getString("peer_display_name");
            summary.setName(peerDisplay != null ? peerDisplay : "Direct Chat");
            summary.setPeerOnline(peerId != null && onlineUserIds.contains(peerId));
        } else {
            summary.setName(rs.getString("name"));
        }

        summary.setLastMessagePreview(rs.getString("last_message_preview"));
        Timestamp lastMsgTs = rs.getTimestamp("last_message_at");
        summary.setLastMessageAt(lastMsgTs != null ? lastMsgTs.toInstant() : rs.getTimestamp("created_at").toInstant());
        summary.setUnreadCount(rs.getInt("unread_count"));
        return summary;
    }
}
