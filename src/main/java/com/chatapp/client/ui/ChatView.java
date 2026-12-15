package com.chatapp.client.ui;

import com.chatapp.common.model.ChatMessage;
import com.chatapp.common.model.ConversationSummary;
import com.chatapp.common.model.ConversationType;
import com.chatapp.common.model.UserSummary;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Main workspace view with conversation sidebar, real-time message thread, history pagination, and group controls.
 */
public class ChatView extends BorderPane {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("MMM d, HH:mm")
            .withZone(ZoneId.systemDefault());

    public interface Actions {
        void onLogout();
        void onRequestStartDirectChat();
        void onRequestCreateGroup();
        void onConversationSelected(ConversationSummary conversation);
        void onLoadOlderMessages(long conversationId, long beforeMessageId);
        void onSendMessage(long conversationId, String content);
        void onTyping(long conversationId, boolean typing);
        void onManageGroupMembers(long conversationId);
        void onLeaveGroup(long conversationId);
    }

    private final Label selfAvatar = new Label();
    private final Label selfNameLabel = new Label();
    private final Label selfHandleLabel = new Label();
    private final TextField searchConvField = new TextField();

    private final List<ConversationSummary> allConversations = new ArrayList<>();
    private final ObservableList<ConversationSummary> visibleConversations = FXCollections.observableArrayList();
    private final ListView<ConversationSummary> conversationListView = new ListView<>(visibleConversations);

    private final VBox emptyStatePane = new VBox(10);
    private final BorderPane activeChatPane = new BorderPane();

    private final Label chatTitleLabel = new Label();
    private final Label chatSubtitleLabel = new Label();
    private final HBox groupActionsBox = new HBox(8);
    private final Button loadOlderBtn = new Button("Load older messages");
    private final ObservableList<ChatMessage> messages = FXCollections.observableArrayList();
    private final ListView<ChatMessage> messageListView = new ListView<>(messages);

    private final Label typingLabel = new Label();
    private final TextArea composerArea = new TextArea();
    private final Button sendButton = new Button("Send");
    private final Label statusBanner = new Label();

    private final PauseTransition typingResetTimer = new PauseTransition(Duration.seconds(3));
    private long lastTypingSentAtMs;

    private UserSummary currentUser;
    private ConversationSummary activeConversation;
    private Actions actions;

    public ChatView() {
        setLeft(buildSidebar());
        setCenter(buildMainPane());
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox(10);
        sidebar.getStyleClass().add("sidebar-pane");
        sidebar.setPrefWidth(310);
        sidebar.setMinWidth(270);

        selfAvatar.getStyleClass().add("avatar-circle");
        selfAvatar.setMinSize(38, 38);
        selfAvatar.setMaxSize(38, 38);

        selfNameLabel.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-text-fill: #f8fafc;");
        selfHandleLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #94a3b8;");
        Circle onlineDot = new Circle(4.5, Color.web("#22c55e"));
        HBox handleRow = new HBox(6, onlineDot, selfHandleLabel);
        handleRow.setAlignment(Pos.CENTER_LEFT);

        VBox identityBox = new VBox(2, selfNameLabel, handleRow);
        HBox.setHgrow(identityBox, Priority.ALWAYS);

        Button logoutBtn = new Button("Logout");
        logoutBtn.getStyleClass().add("secondary-button");
        logoutBtn.setOnAction(e -> {
            if (actions != null) {
                actions.onLogout();
            }
        });

        HBox userHeader = new HBox(10, selfAvatar, identityBox, logoutBtn);
        userHeader.getStyleClass().add("user-header");
        userHeader.setAlignment(Pos.CENTER_LEFT);

        searchConvField.setPromptText("Search chats...");
        searchConvField.getStyleClass().add("text-input-modern");
        searchConvField.textProperty().addListener((obs, o, n) -> refreshVisibleConversations());

        Button newDirectBtn = new Button("+ Private");
        newDirectBtn.getStyleClass().add("primary-button");
        newDirectBtn.setMaxWidth(Double.MAX_VALUE);
        newDirectBtn.setOnAction(e -> {
            if (actions != null) {
                actions.onRequestStartDirectChat();
            }
        });

        Button newGroupBtn = new Button("+ Group");
        newGroupBtn.getStyleClass().add("secondary-button");
        newGroupBtn.setMaxWidth(Double.MAX_VALUE);
        newGroupBtn.setOnAction(e -> {
            if (actions != null) {
                actions.onRequestCreateGroup();
            }
        });

        HBox createButtons = new HBox(8, newDirectBtn, newGroupBtn);
        HBox.setHgrow(newDirectBtn, Priority.ALWAYS);
        HBox.setHgrow(newGroupBtn, Priority.ALWAYS);

        VBox controlsBox = new VBox(8, searchConvField, createButtons);
        controlsBox.setPadding(new Insets(0, 10, 4, 10));

        conversationListView.getStyleClass().add("conversation-list");
        conversationListView.setCellFactory(lv -> new ConversationCell());
        conversationListView.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, newSel) -> {
            if (newSel != null && (activeConversation == null || activeConversation.getId() != newSel.getId())) {
                selectConversationInternal(newSel);
                if (actions != null) {
                    actions.onConversationSelected(newSel);
                }
            }
        });
        VBox.setVgrow(conversationListView, Priority.ALWAYS);

        sidebar.getChildren().addAll(userHeader, controlsBox, conversationListView);
        return sidebar;
    }

    private StackPane buildMainPane() {
        StackPane container = new StackPane();
        container.getStyleClass().add("chat-pane");

        Label emptyTitle = new Label("Welcome to PulseChat");
        emptyTitle.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #f8fafc;");
        Label emptyHint = new Label("Choose a conversation on the left, or start a new private or group chat.");
        emptyHint.setStyle("-fx-text-fill: #94a3b8;");
        emptyStatePane.setAlignment(Pos.CENTER);
        emptyStatePane.getChildren().addAll(emptyTitle, emptyHint);

        // Active chat header
        chatTitleLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #f8fafc;");
        chatSubtitleLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #94a3b8;");
        VBox titleBox = new VBox(2, chatTitleLabel, chatSubtitleLabel);
        HBox.setHgrow(titleBox, Priority.ALWAYS);

        Button membersBtn = new Button("Members");
        membersBtn.getStyleClass().add("secondary-button");
        membersBtn.setOnAction(e -> {
            if (actions != null && activeConversation != null) {
                actions.onManageGroupMembers(activeConversation.getId());
            }
        });

        Button leaveBtn = new Button("Leave");
        leaveBtn.getStyleClass().add("danger-button");
        leaveBtn.setOnAction(e -> {
            if (actions != null && activeConversation != null) {
                actions.onLeaveGroup(activeConversation.getId());
            }
        });

        groupActionsBox.setAlignment(Pos.CENTER_RIGHT);
        groupActionsBox.getChildren().addAll(membersBtn, leaveBtn);

        HBox chatHeader = new HBox(12, titleBox, groupActionsBox);
        chatHeader.getStyleClass().add("chat-header");
        chatHeader.setAlignment(Pos.CENTER_LEFT);

        statusBanner.getStyleClass().add("error-banner");
        statusBanner.setMaxWidth(Double.MAX_VALUE);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        loadOlderBtn.getStyleClass().add("secondary-button");
        loadOlderBtn.setVisible(false);
        loadOlderBtn.setManaged(false);
        loadOlderBtn.setOnAction(e -> {
            if (actions != null && activeConversation != null && !messages.isEmpty()) {
                actions.onLoadOlderMessages(activeConversation.getId(), messages.get(0).getId());
            }
        });

        HBox olderBar = new HBox(loadOlderBtn);
        olderBar.setAlignment(Pos.CENTER);
        olderBar.setPadding(new Insets(8, 0, 4, 0));

        messageListView.getStyleClass().add("message-list");
        messageListView.setCellFactory(lv -> new MessageCell());
        VBox.setVgrow(messageListView, Priority.ALWAYS);

        VBox centerMessages = new VBox(statusBanner, olderBar, messageListView);
        VBox.setVgrow(centerMessages, Priority.ALWAYS);

        // Composer
        typingLabel.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #818cf8; -fx-padding: 0 0 4 4;");
        typingLabel.setVisible(false);
        typingLabel.setManaged(false);
        typingResetTimer.setOnFinished(e -> {
            typingLabel.setVisible(false);
            typingLabel.setManaged(false);
        });

        composerArea.setPromptText("Write a message... (Enter to send, Shift+Enter for newline)");
        composerArea.getStyleClass().add("composer-textarea");
        composerArea.setWrapText(true);
        composerArea.setPrefRowCount(2);
        composerArea.setMaxHeight(90);
        HBox.setHgrow(composerArea, Priority.ALWAYS);

        composerArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !event.isShiftDown()) {
                event.consume();
                submitMessage();
            }
        });

        composerArea.textProperty().addListener((obs, oldV, newV) -> {
            if (actions != null && activeConversation != null && newV != null && !newV.isBlank()) {
                long now = System.currentTimeMillis();
                if (now - lastTypingSentAtMs > 1500) {
                    lastTypingSentAtMs = now;
                    actions.onTyping(activeConversation.getId(), true);
                }
            }
        });

        sendButton.getStyleClass().add("primary-button");
        sendButton.setPrefHeight(44);
        sendButton.setOnAction(e -> submitMessage());

        HBox composerRow = new HBox(10, composerArea, sendButton);
        composerRow.setAlignment(Pos.BOTTOM_RIGHT);

        VBox composerBox = new VBox(4, typingLabel, composerRow);
        composerBox.getStyleClass().add("composer-pane");

        activeChatPane.setTop(chatHeader);
        activeChatPane.setCenter(centerMessages);
        activeChatPane.setBottom(composerBox);
        activeChatPane.setVisible(false);

        container.getChildren().addAll(emptyStatePane, activeChatPane);
        return container;
    }

    public void setActions(Actions actions) {
        this.actions = actions;
    }

    public void setCurrentUser(UserSummary user) {
        this.currentUser = user;
        if (user != null) {
            selfAvatar.setText(initials(user.getDisplayName()));
            selfNameLabel.setText(user.getDisplayName());
            selfHandleLabel.setText("@" + user.getUsername());
        }
    }

    public void setConversations(List<ConversationSummary> conversations) {
        allConversations.clear();
        if (conversations != null) {
            allConversations.addAll(conversations);
        }
        sortConversations();
        refreshVisibleConversations();

        if (activeConversation != null) {
            allConversations.stream()
                    .filter(c -> c.getId() == activeConversation.getId())
                    .findFirst()
                    .ifPresentOrElse(this::updateActiveHeader, this::clearActiveConversation);
        }
    }

    public void upsertConversation(ConversationSummary summary, boolean selectIt) {
        if (summary == null) {
            return;
        }
        allConversations.removeIf(c -> c.getId() == summary.getId());
        allConversations.add(summary);
        sortConversations();
        refreshVisibleConversations();

        if (selectIt) {
            conversationListView.getSelectionModel().select(summary);
            selectConversationInternal(summary);
        } else if (activeConversation != null && activeConversation.getId() == summary.getId()) {
            updateActiveHeader(summary);
        }
    }

    public void setHistory(long conversationId, List<ChatMessage> page, boolean hasMore, boolean isPrepend) {
        if (activeConversation == null || activeConversation.getId() != conversationId) {
            return;
        }
        loadOlderBtn.setVisible(hasMore);
        loadOlderBtn.setManaged(hasMore);
        if (isPrepend) {
            int added = page.size();
            messages.addAll(0, page);
            if (added > 0 && added < messages.size()) {
                messageListView.scrollTo(added);
            }
        } else {
            messages.setAll(page);
            scrollToBottom();
        }
    }

    public void onIncomingMessage(ChatMessage msg, ConversationSummary updatedSummary) {
        if (updatedSummary != null) {
            if (activeConversation != null && activeConversation.getId() == updatedSummary.getId()) {
                updatedSummary.setUnreadCount(0);
            }
            upsertConversation(updatedSummary, false);
        }

        if (activeConversation != null && activeConversation.getId() == msg.getConversationId()) {
            boolean alreadyExists = messages.stream().anyMatch(m -> m.getId() == msg.getId());
            if (!alreadyExists) {
                messages.add(msg);
                scrollToBottom();
            }
            typingLabel.setVisible(false);
            typingLabel.setManaged(false);
        }
    }

    public void updateUserOnlineStatus(long userId, boolean online) {
        boolean changed = false;
        for (ConversationSummary conv : allConversations) {
            if (conv.getType() == ConversationType.DIRECT && Objects.equals(conv.getPeerUserId(), userId)) {
                conv.setPeerOnline(online);
                changed = true;
                if (activeConversation != null && activeConversation.getId() == conv.getId()) {
                    updateActiveHeader(conv);
                }
            }
        }
        if (changed) {
            conversationListView.refresh();
        }
    }

    public void showTyping(long conversationId, String displayName, boolean typing) {
        if (activeConversation == null || activeConversation.getId() != conversationId) {
            return;
        }
        if (typing) {
            typingLabel.setText(displayName + " is typing...");
            typingLabel.setVisible(true);
            typingLabel.setManaged(true);
            typingResetTimer.playFromStart();
        } else {
            typingLabel.setVisible(false);
            typingLabel.setManaged(false);
        }
    }

    public void showBanner(String message) {
        if (message == null || message.isBlank()) {
            statusBanner.setVisible(false);
            statusBanner.setManaged(false);
        } else {
            statusBanner.setText(message);
            statusBanner.setVisible(true);
            statusBanner.setManaged(true);
        }
    }

    public ConversationSummary getActiveConversation() {
        return activeConversation;
    }

    public void clearActiveConversation() {
        this.activeConversation = null;
        messages.clear();
        activeChatPane.setVisible(false);
        emptyStatePane.setVisible(true);
        conversationListView.getSelectionModel().clearSelection();
    }

    private void selectConversationInternal(ConversationSummary summary) {
        summary.setUnreadCount(0);
        this.activeConversation = summary;
        messages.clear();
        loadOlderBtn.setVisible(false);
        loadOlderBtn.setManaged(false);
        typingLabel.setVisible(false);
        typingLabel.setManaged(false);
        updateActiveHeader(summary);
        emptyStatePane.setVisible(false);
        activeChatPane.setVisible(true);
        conversationListView.refresh();
        composerArea.requestFocus();
    }

    private void updateActiveHeader(ConversationSummary summary) {
        this.activeConversation = summary;
        chatTitleLabel.setText(summary.getName());
        if (summary.getType() == ConversationType.DIRECT) {
            chatSubtitleLabel.setText(summary.isPeerOnline() ? "Online • Direct Message" : "Offline • Direct Message");
            groupActionsBox.setVisible(false);
            groupActionsBox.setManaged(false);
        } else {
            chatSubtitleLabel.setText(summary.getMemberCount() + " members • Group Chat");
            groupActionsBox.setVisible(true);
            groupActionsBox.setManaged(true);
        }
    }

    private void submitMessage() {
        if (actions == null || activeConversation == null) {
            return;
        }
        String text = composerArea.getText();
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        String trimmed = text.trim();
        composerArea.clear();
        actions.onSendMessage(activeConversation.getId(), trimmed);
    }

    private void sortConversations() {
        allConversations.sort(Comparator.comparing(
                ConversationSummary::getLastMessageAt,
                Comparator.nullsLast(Comparator.reverseOrder())
        ));
    }

    private void refreshVisibleConversations() {
        String query = searchConvField.getText() == null ? "" : searchConvField.getText().trim().toLowerCase();
        Long selectedId = activeConversation != null ? activeConversation.getId() : null;

        List<ConversationSummary> filtered = allConversations.stream()
                .filter(c -> query.isEmpty() || (c.getName() != null && c.getName().toLowerCase().contains(query)))
                .toList();
        visibleConversations.setAll(filtered);

        if (selectedId != null) {
            for (ConversationSummary c : visibleConversations) {
                if (c.getId() == selectedId) {
                    conversationListView.getSelectionModel().select(c);
                    break;
                }
            }
        }
    }

    private void scrollToBottom() {
        if (!messages.isEmpty()) {
            messageListView.scrollTo(messages.size() - 1);
        }
    }

    private static String initials(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
    }

    private static class ConversationCell extends ListCell<ConversationSummary> {
        @Override
        protected void updateItem(ConversationSummary item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
                return;
            }

            Label avatar = new Label(item.getType() == ConversationType.GROUP ? "#" : initials(item.getName()));
            avatar.getStyleClass().add(item.getType() == ConversationType.GROUP ? "avatar-group" : "avatar-circle");
            avatar.setMinSize(38, 38);
            avatar.setMaxSize(38, 38);

            StackPane avatarStack = new StackPane(avatar);
            if (item.getType() == ConversationType.DIRECT) {
                Circle dot = new Circle(5, item.isPeerOnline() ? Color.web("#22c55e") : Color.web("#64748b"));
                dot.setStroke(Color.web("#111827"));
                dot.setStrokeWidth(1.5);
                StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);
                avatarStack.getChildren().add(dot);
            }

            Label title = new Label(item.getName());
            title.setStyle("-fx-font-weight: bold; -fx-text-fill: #f8fafc;");
            title.setMaxWidth(150);

            Label time = new Label(formatSidebarTime(item.getLastMessageAt()));
            time.setStyle("-fx-font-size: 11px; -fx-text-fill: #94a3b8;");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox topRow = new HBox(6, title, spacer, time);
            topRow.setAlignment(Pos.CENTER_LEFT);

            String previewText = item.getLastMessagePreview() == null || item.getLastMessagePreview().isBlank()
                    ? (item.getType() == ConversationType.GROUP ? "Group created" : "No messages yet")
                    : item.getLastMessagePreview().replace('\n', ' ');
            Label preview = new Label(previewText);
            preview.setStyle("-fx-font-size: 12px; -fx-text-fill: #94a3b8;");
            preview.setMaxWidth(175);

            HBox bottomRow = new HBox(6, preview);
            bottomRow.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(preview, Priority.ALWAYS);

            if (item.getUnreadCount() > 0) {
                Label badge = new Label(String.valueOf(item.getUnreadCount()));
                badge.getStyleClass().add("unread-badge");
                Region bSpacer = new Region();
                HBox.setHgrow(bSpacer, Priority.ALWAYS);
                bottomRow.getChildren().addAll(bSpacer, badge);
            }

            VBox info = new VBox(3, topRow, bottomRow);
            HBox.setHgrow(info, Priority.ALWAYS);

            HBox card = new HBox(10, avatarStack, info);
            card.getStyleClass().add("conv-card");
            card.setAlignment(Pos.CENTER_LEFT);

            setGraphic(card);
        }

        private String formatSidebarTime(Instant instant) {
            if (instant == null) {
                return "";
            }
            return TIME_FMT.format(instant);
        }
    }

    private class MessageCell extends ListCell<ChatMessage> {
        @Override
        protected void updateItem(ChatMessage msg, boolean empty) {
            super.updateItem(msg, empty);
            if (empty || msg == null) {
                setGraphic(null);
                setText(null);
                return;
            }

            boolean isSelf = currentUser != null && msg.getSenderId() == currentUser.getId();

            Label body = new Label(msg.getContent());
            body.setWrapText(true);
            body.getStyleClass().add("bubble-text");
            body.maxWidthProperty().bind(messageListView.widthProperty().multiply(0.62));

            String timeStr = msg.getCreatedAt() != null ? DAY_FMT.format(msg.getCreatedAt()) : "";
            String metaText = isSelf ? timeStr : msg.getSenderDisplayName() + " • " + timeStr;
            Label meta = new Label(metaText);
            meta.getStyleClass().add(isSelf ? "bubble-meta-self" : "bubble-meta");

            VBox bubble = new VBox(4, body, meta);
            bubble.getStyleClass().add(isSelf ? "bubble-self" : "bubble-peer");
            bubble.setMaxWidth(Region.USE_PREF_SIZE);

            HBox wrapper = new HBox(bubble);
            wrapper.setAlignment(isSelf ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
            wrapper.setFillHeight(false);

            setGraphic(wrapper);
        }
    }
}
