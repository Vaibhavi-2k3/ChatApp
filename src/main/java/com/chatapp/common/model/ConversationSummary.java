package com.chatapp.common.model;

import java.time.Instant;

/**
 * Summary of a direct or group conversation shown in the sidebar.
 */
public class ConversationSummary {
    private long id;
    private ConversationType type;
    private String name;
    private Long peerUserId;
    private boolean peerOnline;
    private int memberCount;
    private String lastMessagePreview;
    private Instant lastMessageAt;
    private int unreadCount;

    public ConversationSummary() {
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public ConversationType getType() {
        return type;
    }

    public void setType(ConversationType type) {
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getPeerUserId() {
        return peerUserId;
    }

    public void setPeerUserId(Long peerUserId) {
        this.peerUserId = peerUserId;
    }

    public boolean isPeerOnline() {
        return peerOnline;
    }

    public void setPeerOnline(boolean peerOnline) {
        this.peerOnline = peerOnline;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(int memberCount) {
        this.memberCount = memberCount;
    }

    public String getLastMessagePreview() {
        return lastMessagePreview;
    }

    public void setLastMessagePreview(String lastMessagePreview) {
        this.lastMessagePreview = lastMessagePreview;
    }

    public Instant getLastMessageAt() {
        return lastMessageAt;
    }

    public void setLastMessageAt(Instant lastMessageAt) {
        this.lastMessageAt = lastMessageAt;
    }

    public int getUnreadCount() {
        return unreadCount;
    }

    public void setUnreadCount(int unreadCount) {
        this.unreadCount = unreadCount;
    }
}
