package com.chatapp.client;

import com.chatapp.client.net.ChatClientConnection;
import com.chatapp.client.ui.AuthView;
import com.chatapp.client.ui.ChatDialogs;
import com.chatapp.client.ui.ChatView;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.UserSummary;
import com.chatapp.common.protocol.MessageType;
import com.chatapp.common.protocol.Packet;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Main JavaFX application coordinating authentication, real-time messaging, and dialogs.
 */
public class ChatClientApp extends Application {
    private enum PendingUserDialog {
        NONE,
        START_DIRECT,
        CREATE_GROUP
    }

    private final ChatClientConnection connection = new ChatClientConnection();
    private final AuthView authView = new AuthView();
    private final ChatView chatView = new ChatView();
    private final StackPane rootStack = new StackPane();

    private final List<UserSummary> cachedUsers = new ArrayList<>();
    private final Set<String> prependHistoryRequests = new HashSet<>();

    private Stage primaryStage;
    private UserSummary currentUser;
    private PendingUserDialog pendingUserDialog = PendingUserDialog.NONE;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;

        rootStack.getChildren().setAll(authView);
        Scene scene = new Scene(rootStack, 1080, 720);
        var css = getClass().getResource("/styles/chat.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }

        stage.setTitle("PulseChat");
        stage.setMinWidth(820);
        stage.setMinHeight(560);
        stage.setScene(scene);

        wireConnection();
        wireAuthView();
        wireChatView();

        stage.show();
    }

    private void wireConnection() {
        connection.setPacketListener(packet -> Platform.runLater(() -> handlePacket(packet)));
        connection.setDisconnectListener(reason -> Platform.runLater(() -> {
            currentUser = null;
            authView.setBusy(false);
            authView.showError(reason);
            chatView.clearActiveConversation();
            rootStack.getChildren().setAll(authView);
            primaryStage.setTitle("PulseChat");
        }));
    }

    private void wireAuthView() {
        authView.setSubmitHandler((registerMode, host, port, username, displayName, password) -> {
            authView.setBusy(true);
            authView.clearError();
            CompletableFuture.runAsync(() -> {
                try {
                    connection.connect(host, port);
                    if (registerMode) {
                        connection.register(username, displayName, password);
                    } else {
                        connection.login(username, password);
                    }
                } catch (IOException ex) {
                    Platform.runLater(() -> {
                        authView.setBusy(false);
                        authView.showError("Unable to connect to " + host + ":" + port + " (" + ex.getMessage() + ")");
                    });
                }
            });
        });
    }

    private void wireChatView() {
        chatView.setActions(new ChatView.Actions() {
            @Override
            public void onLogout() {
                sendQuietly(connection::logout);
            }

            @Override
            public void onRequestStartDirectChat() {
                pendingUserDialog = PendingUserDialog.START_DIRECT;
                sendQuietly(connection::listUsers);
            }

            @Override
            public void onRequestCreateGroup() {
                pendingUserDialog = PendingUserDialog.CREATE_GROUP;
                sendQuietly(connection::listUsers);
            }

            @Override
            public void onConversationSelected(ConversationSummary conversation) {
                chatView.showBanner(null);
                sendQuietly(() -> connection.getHistory(conversation.getId(), null, 50));
            }

            @Override
            public void onLoadOlderMessages(long conversationId, long beforeMessageId) {
                sendQuietly(() -> {
                    Packet p = new Packet(MessageType.GET_HISTORY);
                    p.setConversationId(conversationId);
                    p.setBeforeMessageId(beforeMessageId);
                    p.setLimit(50);
                    String reqId = connection.send(p);
                    Platform.runLater(() -> prependHistoryRequests.add(reqId));
                });
            }

            @Override
            public void onSendMessage(long conversationId, String content) {
                chatView.showBanner(null);
                sendQuietly(() -> connection.sendMessage(conversationId, content));
            }

            @Override
            public void onTyping(long conversationId, boolean typing) {
                sendQuietly(() -> connection.sendTyping(conversationId, typing));
            }

            @Override
            public void onManageGroupMembers(long conversationId) {
                sendQuietly(() -> {
                    connection.listUsers();
                    connection.listGroupMembers(conversationId);
                });
            }

            @Override
            public void onLeaveGroup(long conversationId) {
                sendQuietly(() -> {
                    connection.leaveGroup(conversationId);
                    Platform.runLater(chatView::clearActiveConversation);
                });
            }
        });
    }

    private void handlePacket(Packet packet) {
        if (packet.getType() == null) {
            return;
        }
        switch (packet.getType()) {
            case AUTH_SUCCESS -> {
                authView.setBusy(false);
                authView.clearPassword();
                currentUser = packet.getCurrentUser();
                chatView.setCurrentUser(currentUser);
                chatView.showBanner(null);
                rootStack.getChildren().setAll(chatView);
                primaryStage.setTitle("PulseChat — " + currentUser.getDisplayName() + " (@" + currentUser.getUsername() + ")");
            }
            case AUTH_ERROR -> {
                authView.setBusy(false);
                authView.showError(packet.getError() != null ? packet.getError() : "Authentication failed.");
            }
            case LOGGED_OUT -> {
                currentUser = null;
                chatView.clearActiveConversation();
                authView.setBusy(false);
                authView.clearError();
                rootStack.getChildren().setAll(authView);
                primaryStage.setTitle("PulseChat");
            }
            case USERS_LIST -> {
                cachedUsers.clear();
                if (packet.getUsers() != null) {
                    cachedUsers.addAll(packet.getUsers());
                }
                PendingUserDialog action = pendingUserDialog;
                pendingUserDialog = PendingUserDialog.NONE;
                if (action == PendingUserDialog.START_DIRECT && currentUser != null) {
                    ChatDialogs.showStartDirectChatDialog(primaryStage, cachedUsers, currentUser.getId())
                            .ifPresent(user -> sendQuietly(() -> connection.startDirectChat(user.getId())));
                } else if (action == PendingUserDialog.CREATE_GROUP && currentUser != null) {
                    ChatDialogs.showCreateGroupDialog(primaryStage, cachedUsers, currentUser.getId())
                            .ifPresent(req -> sendQuietly(() -> connection.createGroup(req.name(), req.memberIds())));
                }
            }
            case CONVERSATIONS_LIST -> chatView.setConversations(packet.getConversations());
            case CONVERSATION_OPENED -> {
                ConversationSummary conv = packet.getConversation();
                if (conv != null) {
                    chatView.upsertConversation(conv, true);
                    sendQuietly(() -> connection.getHistory(conv.getId(), null, 50));
                }
            }
            case CONVERSATION_UPDATED -> {
                if (packet.getConversation() != null) {
                    chatView.upsertConversation(packet.getConversation(), false);
                }
            }
            case GROUP_MEMBERS -> {
                ConversationSummary active = chatView.getActiveConversation();
                if (active != null && packet.getConversationId() != null
                        && active.getId() == packet.getConversationId() && packet.getUsers() != null) {
                    ChatDialogs.showGroupMembersDialog(primaryStage, active.getName(), packet.getUsers(), cachedUsers)
                            .ifPresent(userIdToAdd -> sendQuietly(
                                    () -> connection.addGroupMember(active.getId(), userIdToAdd)));
                }
            }
            case HISTORY_PAGE -> {
                if (packet.getConversationId() != null && packet.getMessages() != null) {
                    boolean prepend = packet.getRequestId() != null
                            && prependHistoryRequests.remove(packet.getRequestId());
                    chatView.setHistory(
                            packet.getConversationId(),
                            packet.getMessages(),
                            Boolean.TRUE.equals(packet.getHasMore()),
                            prepend
                    );
                }
            }
            case NEW_MESSAGE -> {
                if (packet.getMessage() != null) {
                    chatView.onIncomingMessage(packet.getMessage(), packet.getConversation());
                    ConversationSummary active = chatView.getActiveConversation();
                    if (active != null && active.getId() == packet.getMessage().getConversationId()
                            && currentUser != null && packet.getMessage().getSenderId() != currentUser.getId()) {
                        sendQuietly(() -> connection.markRead(active.getId(), packet.getMessage().getId()));
                    }
                }
            }
            case USER_STATUS -> {
                if (packet.getUserId() != null && packet.getOnline() != null) {
                    long uid = packet.getUserId();
                    boolean online = packet.getOnline();
                    for (UserSummary u : cachedUsers) {
                        if (u.getId() == uid) {
                            u.setOnline(online);
                        }
                    }
                    chatView.updateUserOnlineStatus(uid, online);
                }
            }
            case TYPING_EVENT -> {
                if (packet.getConversationId() != null && packet.getDisplayName() != null) {
                    chatView.showTyping(
                            packet.getConversationId(),
                            packet.getDisplayName(),
                            Boolean.TRUE.equals(packet.getTyping())
                    );
                }
            }
            case ERROR -> chatView.showBanner(packet.getError() != null ? packet.getError() : "An error occurred.");
            default -> {
            }
        }
    }

    @FunctionalInterface
    private interface IoRunnable {
        void run() throws IOException;
    }

    private void sendQuietly(IoRunnable action) {
        try {
            action.run();
        } catch (IOException e) {
            chatView.showBanner("Socket send failed: " + e.getMessage());
        }
    }

    @Override
    public void stop() {
        connection.close();
    }
}
