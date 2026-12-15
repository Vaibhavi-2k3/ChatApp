package com.chatapp.server.net;

import com.chatapp.common.model.ChatMessage;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.UserSummary;
import com.chatapp.common.protocol.JsonCodec;
import com.chatapp.common.protocol.MessageType;
import com.chatapp.common.protocol.Packet;
import com.chatapp.server.auth.AuthService;
import com.chatapp.server.auth.AuthService.AuthException;
import com.chatapp.server.db.ConversationRepository;
import com.chatapp.server.db.MessageRepository;
import com.chatapp.server.db.MessageRepository.HistorySlice;
import com.chatapp.server.db.UserRepository;
import com.chatapp.server.db.UserRepository.UserRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Per-connection socket handler processing client commands and pushing real-time events.
 */
public class ClientHandler implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(ClientHandler.class);

    private final Socket socket;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final SessionRegistry sessionRegistry;

    private final Object writeLock = new Object();
    private BufferedWriter writer;
    private volatile UserRecord authenticatedUser;
    private volatile boolean closed;

    public ClientHandler(
            Socket socket,
            AuthService authService,
            UserRepository userRepository,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            SessionRegistry sessionRegistry
    ) {
        this.socket = socket;
        this.authService = authService;
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public void run() {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            this.writer = out;
            String line;
            while (!closed && (line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                handleLine(line);
            }
        } catch (IOException e) {
            if (!closed) {
                log.debug("Client connection closed: {}", e.getMessage());
            }
        } finally {
            cleanup();
        }
    }

    private void handleLine(String line) {
        Packet request;
        try {
            request = JsonCodec.decode(line);
        } catch (Exception e) {
            sendPacket(Packet.error("Malformed JSON request."));
            return;
        }
        if (request.getType() == null) {
            sendPacket(Packet.error("Missing message type."));
            return;
        }

        try {
            switch (request.getType()) {
                case REGISTER -> handleRegister(request);
                case LOGIN -> handleLogin(request);
                case LOGOUT -> handleLogout(request);
                case LIST_USERS -> requireAuth(request, this::handleListUsers);
                case LIST_CONVERSATIONS -> requireAuth(request, this::handleListConversations);
                case START_DIRECT_CHAT -> requireAuth(request, this::handleStartDirectChat);
                case CREATE_GROUP -> requireAuth(request, this::handleCreateGroup);
                case ADD_GROUP_MEMBER -> requireAuth(request, this::handleAddGroupMember);
                case LEAVE_GROUP -> requireAuth(request, this::handleLeaveGroup);
                case LIST_GROUP_MEMBERS -> requireAuth(request, this::handleListGroupMembers);
                case SEND_MESSAGE -> requireAuth(request, this::handleSendMessage);
                case GET_HISTORY -> requireAuth(request, this::handleGetHistory);
                case MARK_READ -> requireAuth(request, this::handleMarkRead);
                case TYPING -> requireAuth(request, this::handleTyping);
                default -> sendError(request.getRequestId(), "Unsupported command: " + request.getType());
            }
        } catch (IllegalArgumentException e) {
            sendError(request.getRequestId(), e.getMessage());
        } catch (SQLException e) {
            log.error("Database error handling {}", request.getType(), e);
            sendError(request.getRequestId(), "Server database error.");
        }
    }

    @FunctionalInterface
    private interface AuthenticatedHandler {
        void handle(Packet packet) throws SQLException;
    }

    private void requireAuth(Packet request, AuthenticatedHandler action) throws SQLException {
        if (authenticatedUser == null) {
            sendError(request.getRequestId(), "Authentication required.");
            return;
        }
        action.handle(request);
    }

    private void handleRegister(Packet request) throws SQLException {
        try {
            UserRecord user = authService.register(
                    request.getUsername(),
                    request.getDisplayName(),
                    request.getPassword()
            );
            completeAuthentication(user, request.getRequestId());
        } catch (AuthException e) {
            sendAuthError(request.getRequestId(), e.getMessage());
        }
    }

    private void handleLogin(Packet request) throws SQLException {
        try {
            UserRecord user = authService.login(request.getUsername(), request.getPassword());
            completeAuthentication(user, request.getRequestId());
        } catch (AuthException e) {
            sendAuthError(request.getRequestId(), e.getMessage());
        }
    }

    private void completeAuthentication(UserRecord user, String requestId) throws SQLException {
        if (this.authenticatedUser != null && this.authenticatedUser.id() != user.id()) {
            detachCurrentUser();
        }
        this.authenticatedUser = user;
        boolean becameOnline = sessionRegistry.registerSession(user.id(), this);

        Packet resp = new Packet(MessageType.AUTH_SUCCESS);
        resp.setRequestId(requestId);
        resp.setSuccess(true);
        resp.setCurrentUser(user.toSummary(true));
        sendPacket(resp);

        if (becameOnline) {
            broadcastPresence(user.id(), true);
        }
        sendConversationsSnapshot(user.id(), null);
        sendUsersSnapshot(null);
    }

    private void handleLogout(Packet request) {
        detachCurrentUser();
        Packet resp = new Packet(MessageType.LOGGED_OUT);
        resp.setRequestId(request.getRequestId());
        resp.setSuccess(true);
        sendPacket(resp);
    }

    private void handleListUsers(Packet request) throws SQLException {
        sendUsersSnapshot(request.getRequestId());
    }

    private void handleListConversations(Packet request) throws SQLException {
        sendConversationsSnapshot(authenticatedUser.id(), request.getRequestId());
    }

    private void handleStartDirectChat(Packet request) throws SQLException {
        Long targetUserId = request.getTargetUserId();
        if (targetUserId == null) {
            throw new IllegalArgumentException("Target user is required.");
        }
        if (userRepository.findById(targetUserId).isEmpty()) {
            throw new IllegalArgumentException("Target user not found.");
        }
        long convId = conversationRepository.getOrCreateDirectConversation(authenticatedUser.id(), targetUserId);
        Set<Long> online = sessionRegistry.getOnlineUserIds();
        ConversationSummary summary = conversationRepository
                .getConversationSummaryForUser(convId, authenticatedUser.id(), online)
                .orElseThrow();

        Packet resp = new Packet(MessageType.CONVERSATION_OPENED);
        resp.setRequestId(request.getRequestId());
        resp.setSuccess(true);
        resp.setConversation(summary);
        sendPacket(resp);
    }

    private void handleCreateGroup(Packet request) throws SQLException {
        String name = request.getGroupName() == null ? "" : request.getGroupName().trim();
        if (name.length() < 2 || name.length() > 80) {
            throw new IllegalArgumentException("Group name must be between 2 and 80 characters.");
        }

        long convId = conversationRepository.createGroupConversation(
                authenticatedUser.id(), name, request.getMemberIds());
        Set<Long> online = sessionRegistry.getOnlineUserIds();
        List<Long> members = conversationRepository.listMemberIds(convId);

        for (Long memberId : members) {
            Optional<ConversationSummary> summaryOpt =
                    conversationRepository.getConversationSummaryForUser(convId, memberId, online);
            if (summaryOpt.isEmpty()) {
                continue;
            }
            if (memberId == authenticatedUser.id()) {
                Packet opened = new Packet(MessageType.CONVERSATION_OPENED);
                opened.setRequestId(request.getRequestId());
                opened.setSuccess(true);
                opened.setConversation(summaryOpt.get());
                sessionRegistry.sendToUser(memberId, opened);
            } else {
                Packet updated = new Packet(MessageType.CONVERSATION_UPDATED);
                updated.setSuccess(true);
                updated.setConversation(summaryOpt.get());
                sessionRegistry.sendToUser(memberId, updated);
            }
        }
    }

    private void handleAddGroupMember(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        Long targetUserId = request.getTargetUserId();
        if (convId == null || targetUserId == null) {
            throw new IllegalArgumentException("Conversation ID and target user ID are required.");
        }
        if (!conversationRepository.isMember(convId, authenticatedUser.id())) {
            throw new IllegalArgumentException("You are not a member of this group.");
        }
        if (userRepository.findById(targetUserId).isEmpty()) {
            throw new IllegalArgumentException("User not found.");
        }
        conversationRepository.addMemberToGroup(convId, targetUserId);
        notifyConversationMembersUpdated(convId);
    }

    private void handleLeaveGroup(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        if (convId == null) {
            throw new IllegalArgumentException("Conversation ID is required.");
        }
        conversationRepository.removeMemberFromGroup(convId, authenticatedUser.id());
        sendConversationsSnapshot(authenticatedUser.id(), request.getRequestId());
        notifyConversationMembersUpdated(convId);
    }

    private void handleListGroupMembers(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        if (convId == null) {
            throw new IllegalArgumentException("Conversation ID is required.");
        }
        if (!conversationRepository.isMember(convId, authenticatedUser.id())) {
            throw new IllegalArgumentException("You are not a member of this conversation.");
        }
        List<UserSummary> members = conversationRepository.listGroupMembers(convId, sessionRegistry.getOnlineUserIds());
        Packet resp = new Packet(MessageType.GROUP_MEMBERS);
        resp.setRequestId(request.getRequestId());
        resp.setSuccess(true);
        resp.setConversationId(convId);
        resp.setUsers(members);
        sendPacket(resp);
    }

    private void handleSendMessage(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        String content = request.getContent() == null ? "" : request.getContent().trim();
        if (convId == null) {
            throw new IllegalArgumentException("Conversation ID is required.");
        }
        if (content.isEmpty()) {
            throw new IllegalArgumentException("Message cannot be empty.");
        }
        if (content.length() > 4000) {
            throw new IllegalArgumentException("Message exceeds 4000 characters.");
        }
        if (!conversationRepository.isMember(convId, authenticatedUser.id())) {
            throw new IllegalArgumentException("You are not a member of this conversation.");
        }

        ChatMessage saved = messageRepository.saveMessage(convId, authenticatedUser.id(), content);
        conversationRepository.markAsRead(convId, authenticatedUser.id(), saved.getId());

        List<Long> members = conversationRepository.listMemberIds(convId);
        Set<Long> online = sessionRegistry.getOnlineUserIds();
        for (Long memberId : members) {
            Packet push = new Packet(MessageType.NEW_MESSAGE);
            if (memberId == authenticatedUser.id()) {
                push.setRequestId(request.getRequestId());
            }
            push.setSuccess(true);
            push.setConversationId(convId);
            push.setMessage(saved);
            conversationRepository.getConversationSummaryForUser(convId, memberId, online)
                    .ifPresent(push::setConversation);
            sessionRegistry.sendToUser(memberId, push);
        }
    }

    private void handleGetHistory(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        if (convId == null) {
            throw new IllegalArgumentException("Conversation ID is required.");
        }
        if (!conversationRepository.isMember(convId, authenticatedUser.id())) {
            throw new IllegalArgumentException("You are not a member of this conversation.");
        }

        int limit = request.getLimit() != null ? request.getLimit() : 50;
        HistorySlice slice = messageRepository.getHistory(convId, request.getBeforeMessageId(), limit);

        if (request.getBeforeMessageId() == null && !slice.messages().isEmpty()) {
            long latestId = slice.messages().get(slice.messages().size() - 1).getId();
            conversationRepository.markAsRead(convId, authenticatedUser.id(), latestId);
        }

        Packet resp = new Packet(MessageType.HISTORY_PAGE);
        resp.setRequestId(request.getRequestId());
        resp.setSuccess(true);
        resp.setConversationId(convId);
        resp.setMessages(slice.messages());
        resp.setHasMore(slice.hasMore());
        sendPacket(resp);
    }

    private void handleMarkRead(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        Long messageId = request.getBeforeMessageId();
        if (convId == null || messageId == null) {
            return;
        }
        if (conversationRepository.isMember(convId, authenticatedUser.id())) {
            conversationRepository.markAsRead(convId, authenticatedUser.id(), messageId);
        }
    }

    private void handleTyping(Packet request) throws SQLException {
        Long convId = request.getConversationId();
        if (convId == null || !conversationRepository.isMember(convId, authenticatedUser.id())) {
            return;
        }
        List<Long> members = conversationRepository.listMemberIds(convId);
        Packet event = new Packet(MessageType.TYPING_EVENT);
        event.setSuccess(true);
        event.setConversationId(convId);
        event.setUserId(authenticatedUser.id());
        event.setDisplayName(authenticatedUser.displayName());
        event.setTyping(Boolean.TRUE.equals(request.getTyping()));
        for (Long memberId : members) {
            if (memberId != authenticatedUser.id()) {
                sessionRegistry.sendToUser(memberId, event);
            }
        }
    }

    private void notifyConversationMembersUpdated(long convId) throws SQLException {
        Set<Long> online = sessionRegistry.getOnlineUserIds();
        List<Long> members = conversationRepository.listMemberIds(convId);
        for (Long memberId : members) {
            conversationRepository.getConversationSummaryForUser(convId, memberId, online).ifPresent(summary -> {
                Packet updated = new Packet(MessageType.CONVERSATION_UPDATED);
                updated.setSuccess(true);
                updated.setConversation(summary);
                sessionRegistry.sendToUser(memberId, updated);
            });
        }
    }

    private void sendUsersSnapshot(String requestId) throws SQLException {
        List<UserSummary> users = userRepository.listAllUsers(sessionRegistry.getOnlineUserIds());
        Packet resp = new Packet(MessageType.USERS_LIST);
        resp.setRequestId(requestId);
        resp.setSuccess(true);
        resp.setUsers(users);
        sendPacket(resp);
    }

    private void sendConversationsSnapshot(long userId, String requestId) throws SQLException {
        List<ConversationSummary> convs = conversationRepository
                .listConversationsForUser(userId, sessionRegistry.getOnlineUserIds());
        Packet resp = new Packet(MessageType.CONVERSATIONS_LIST);
        resp.setRequestId(requestId);
        resp.setSuccess(true);
        resp.setConversations(convs);
        sendPacket(resp);
    }

    private void broadcastPresence(long userId, boolean online) {
        Packet status = new Packet(MessageType.USER_STATUS);
        status.setSuccess(true);
        status.setUserId(userId);
        status.setOnline(online);
        sessionRegistry.broadcastToAll(status, userId);
    }

    private void sendAuthError(String requestId, String message) {
        Packet err = new Packet(MessageType.AUTH_ERROR);
        err.setRequestId(requestId);
        err.setSuccess(false);
        err.setError(message);
        sendPacket(err);
    }

    private void sendError(String requestId, String message) {
        Packet err = Packet.error(message);
        err.setRequestId(requestId);
        sendPacket(err);
    }

    public void sendPacket(Packet packet) {
        sendRaw(JsonCodec.encode(packet));
    }

    public void sendRaw(String jsonLine) {
        synchronized (writeLock) {
            if (closed || writer == null) {
                return;
            }
            try {
                writer.write(jsonLine);
                writer.write('\n');
                writer.flush();
            } catch (IOException e) {
                closeSocket();
            }
        }
    }

    private void detachCurrentUser() {
        UserRecord user = this.authenticatedUser;
        if (user != null) {
            this.authenticatedUser = null;
            boolean becameOffline = sessionRegistry.unregisterSession(user.id(), this);
            if (becameOffline) {
                broadcastPresence(user.id(), false);
            }
        }
    }

    private void cleanup() {
        closed = true;
        detachCurrentUser();
        closeSocket();
    }

    public void closeSocket() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
