package com.chatapp.common.protocol;

import com.chatapp.common.model.ChatMessage;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.UserSummary;

import java.util.List;

/**
 * Envelope for all socket commands and server events serialized as single-line JSON.
 */
public class Packet {
    private MessageType type;
    private String requestId;
    private boolean success;
    private String error;

    // Authentication fields
    private String username;
    private String displayName;
    private String password;
    private UserSummary currentUser;

    // Directory / conversation fields
    private Long conversationId;
    private Long targetUserId;
    private String groupName;
    private List<Long> memberIds;
    private ConversationSummary conversation;
    private List<ConversationSummary> conversations;
    private List<UserSummary> users;

    // Messaging & history fields
    private String content;
    private Long beforeMessageId;
    private Integer limit;
    private Boolean hasMore;
    private ChatMessage message;
    private List<ChatMessage> messages;

    // Real-time presence / typing fields
    private Long userId;
    private Boolean online;
    private Boolean typing;

    public Packet() {
    }

    public Packet(MessageType type) {
        this.type = type;
    }

    public static Packet error(String error) {
        Packet p = new Packet(MessageType.ERROR);
        p.setSuccess(false);
        p.setError(error);
        return p;
    }

    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public UserSummary getCurrentUser() {
        return currentUser;
    }

    public void setCurrentUser(UserSummary currentUser) {
        this.currentUser = currentUser;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public Long getTargetUserId() {
        return targetUserId;
    }

    public void setTargetUserId(Long targetUserId) {
        this.targetUserId = targetUserId;
    }

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    public List<Long> getMemberIds() {
        return memberIds;
    }

    public void setMemberIds(List<Long> memberIds) {
        this.memberIds = memberIds;
    }

    public ConversationSummary getConversation() {
        return conversation;
    }

    public void setConversation(ConversationSummary conversation) {
        this.conversation = conversation;
    }

    public List<ConversationSummary> getConversations() {
        return conversations;
    }

    public void setConversations(List<ConversationSummary> conversations) {
        this.conversations = conversations;
    }

    public List<UserSummary> getUsers() {
        return users;
    }

    public void setUsers(List<UserSummary> users) {
        this.users = users;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Long getBeforeMessageId() {
        return beforeMessageId;
    }

    public void setBeforeMessageId(Long beforeMessageId) {
        this.beforeMessageId = beforeMessageId;
    }

    public Integer getLimit() {
        return limit;
    }

    public void setLimit(Integer limit) {
        this.limit = limit;
    }

    public Boolean getHasMore() {
        return hasMore;
    }

    public void setHasMore(Boolean hasMore) {
        this.hasMore = hasMore;
    }

    public ChatMessage getMessage() {
        return message;
    }

    public void setMessage(ChatMessage message) {
        this.message = message;
    }

    public List<ChatMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<ChatMessage> messages) {
        this.messages = messages;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Boolean getOnline() {
        return online;
    }

    public void setOnline(Boolean online) {
        this.online = online;
    }

    public Boolean getTyping() {
        return typing;
    }

    public void setTyping(Boolean typing) {
        this.typing = typing;
    }
}
