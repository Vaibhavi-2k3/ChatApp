package com.chatapp.common.protocol;

/**
 * Wire protocol message types exchanged over TCP sockets.
 */
public enum MessageType {
    // Client -> Server
    REGISTER,
    LOGIN,
    LOGOUT,
    LIST_USERS,
    LIST_CONVERSATIONS,
    START_DIRECT_CHAT,
    CREATE_GROUP,
    ADD_GROUP_MEMBER,
    LEAVE_GROUP,
    LIST_GROUP_MEMBERS,
    SEND_MESSAGE,
    GET_HISTORY,
    MARK_READ,
    TYPING,

    // Server -> Client
    AUTH_SUCCESS,
    AUTH_ERROR,
    LOGGED_OUT,
    USERS_LIST,
    CONVERSATIONS_LIST,
    CONVERSATION_OPENED,
    CONVERSATION_UPDATED,
    GROUP_MEMBERS,
    NEW_MESSAGE,
    HISTORY_PAGE,
    USER_STATUS,
    TYPING_EVENT,
    ERROR
}
