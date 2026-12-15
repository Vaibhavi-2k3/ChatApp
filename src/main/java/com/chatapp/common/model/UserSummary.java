package com.chatapp.common.model;

/**
 * Lightweight user representation shared across socket messages and UI state.
 */
public class UserSummary {
    private long id;
    private String username;
    private String displayName;
    private boolean online;

    public UserSummary() {
    }

    public UserSummary(long id, String username, String displayName, boolean online) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.online = online;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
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

    public boolean isOnline() {
        return online;
    }

    public void setOnline(boolean online) {
        this.online = online;
    }
}
