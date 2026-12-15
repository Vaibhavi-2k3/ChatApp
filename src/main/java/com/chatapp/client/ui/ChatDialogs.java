package com.chatapp.client.ui;

import com.chatapp.common.model.UserSummary;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Modal dialogs for starting direct chats, creating groups, and managing group members.
 */
public final class ChatDialogs {
    private ChatDialogs() {
    }

    public record GroupCreateRequest(String name, List<Long> memberIds) {
    }

    public static Optional<UserSummary> showStartDirectChatDialog(
            Window owner, List<UserSummary> allUsers, long selfUserId) {
        Dialog<UserSummary> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Start Private Chat");
        dialog.setHeaderText("Select a user to message");
        applyStyles(dialog);

        ButtonType startType = new ButtonType("Start Chat", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(startType, ButtonType.CANCEL);

        TextField searchField = new TextField();
        searchField.setPromptText("Search by name or @username...");
        searchField.getStyleClass().add("text-input-modern");

        List<UserSummary> candidates = allUsers.stream()
                .filter(u -> u.getId() != selfUserId)
                .toList();
        ObservableList<UserSummary> filtered = FXCollections.observableArrayList(candidates);
        ListView<UserSummary> listView = new ListView<>(filtered);
        listView.setPrefSize(360, 280);
        listView.setCellFactory(lv -> new UserStatusCell());

        searchField.textProperty().addListener((obs, oldV, newV) -> {
            String q = newV == null ? "" : newV.trim().toLowerCase();
            filtered.setAll(candidates.stream()
                    .filter(u -> q.isEmpty()
                            || u.getDisplayName().toLowerCase().contains(q)
                            || u.getUsername().toLowerCase().contains(q))
                    .toList());
        });

        Button okBtn = (Button) dialog.getDialogPane().lookupButton(startType);
        okBtn.setDisable(true);
        listView.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> okBtn.setDisable(sel == null));

        listView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && listView.getSelectionModel().getSelectedItem() != null) {
                dialog.setResult(listView.getSelectionModel().getSelectedItem());
                dialog.close();
            }
        });

        VBox content = new VBox(10, searchField, listView);
        content.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(content);

        dialog.setResultConverter(btn -> btn == startType ? listView.getSelectionModel().getSelectedItem() : null);
        return dialog.showAndWait();
    }

    public static Optional<GroupCreateRequest> showCreateGroupDialog(
            Window owner, List<UserSummary> allUsers, long selfUserId) {
        Dialog<GroupCreateRequest> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Create Group Chat");
        dialog.setHeaderText("Name your group and choose members");
        applyStyles(dialog);

        ButtonType createType = new ButtonType("Create Group", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(createType, ButtonType.CANCEL);

        TextField groupNameField = new TextField();
        groupNameField.setPromptText("e.g. Engineering Team");
        groupNameField.getStyleClass().add("text-input-modern");

        TextField searchField = new TextField();
        searchField.setPromptText("Filter users...");
        searchField.getStyleClass().add("text-input-modern");

        VBox checkListBox = new VBox(8);
        checkListBox.setPadding(new Insets(6));
        Map<Long, CheckBox> checkBoxes = new HashMap<>();

        List<UserSummary> candidates = allUsers.stream()
                .filter(u -> u.getId() != selfUserId)
                .toList();

        for (UserSummary user : candidates) {
            CheckBox cb = new CheckBox(user.getDisplayName() + " (@" + user.getUsername() + ")");
            cb.setTextFill(Color.web("#e2e8f0"));
            checkBoxes.put(user.getId(), cb);
            checkListBox.getChildren().add(cb);
        }

        searchField.textProperty().addListener((obs, o, qRaw) -> {
            String q = qRaw == null ? "" : qRaw.trim().toLowerCase();
            checkListBox.getChildren().clear();
            for (UserSummary user : candidates) {
                if (q.isEmpty()
                        || user.getDisplayName().toLowerCase().contains(q)
                        || user.getUsername().toLowerCase().contains(q)) {
                    checkListBox.getChildren().add(checkBoxes.get(user.getId()));
                }
            }
        });

        ScrollPane scroll = new ScrollPane(checkListBox);
        scroll.setFitToWidth(true);
        scroll.setPrefSize(360, 220);

        Button okBtn = (Button) dialog.getDialogPane().lookupButton(createType);
        okBtn.setDisable(true);
        groupNameField.textProperty().addListener((obs, o, text) ->
                okBtn.setDisable(text == null || text.trim().length() < 2));

        VBox content = new VBox(10,
                new Label("Group Name"), groupNameField,
                new Label("Members"), searchField, scroll);
        content.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(content);

        dialog.setResultConverter(btn -> {
            if (btn != createType) {
                return null;
            }
            List<Long> selected = new ArrayList<>();
            for (Map.Entry<Long, CheckBox> entry : checkBoxes.entrySet()) {
                if (entry.getValue().isSelected()) {
                    selected.add(entry.getKey());
                }
            }
            return new GroupCreateRequest(groupNameField.getText().trim(), selected);
        });
        return dialog.showAndWait();
    }

    public static Optional<Long> showGroupMembersDialog(
            Window owner, String groupName, List<UserSummary> members, List<UserSummary> allUsers) {
        Dialog<Long> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Group Members — " + groupName);
        dialog.setHeaderText(members.size() + " members in this group");
        applyStyles(dialog);

        ButtonType addType = new ButtonType("Add Selected User", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(addType, ButtonType.CLOSE);

        ListView<UserSummary> memberList = new ListView<>(FXCollections.observableArrayList(members));
        memberList.setPrefSize(360, 200);
        memberList.setCellFactory(lv -> new UserStatusCell());

        List<Long> currentIds = members.stream().map(UserSummary::getId).toList();
        List<UserSummary> addCandidates = allUsers.stream()
                .filter(u -> !currentIds.contains(u.getId()))
                .toList();

        ListView<UserSummary> candidateList = new ListView<>(FXCollections.observableArrayList(addCandidates));
        candidateList.setPrefSize(360, 140);
        candidateList.setCellFactory(lv -> new UserStatusCell());

        Button addBtn = (Button) dialog.getDialogPane().lookupButton(addType);
        addBtn.setDisable(true);
        candidateList.getSelectionModel().selectedItemProperty().addListener(
                (obs, o, sel) -> addBtn.setDisable(sel == null));

        VBox content = new VBox(10,
                new Label("Current Members"), memberList,
                new Label("Add Another User"), candidateList);
        content.setPadding(new Insets(12));
        dialog.getDialogPane().setContent(content);

        dialog.setResultConverter(btn -> {
            if (btn == addType && candidateList.getSelectionModel().getSelectedItem() != null) {
                return candidateList.getSelectionModel().getSelectedItem().getId();
            }
            return null;
        });
        return dialog.showAndWait();
    }

    private static void applyStyles(Dialog<?> dialog) {
        var css = ChatDialogs.class.getResource("/styles/chat.css");
        if (css != null) {
            dialog.getDialogPane().getStylesheets().add(css.toExternalForm());
        }
        dialog.getDialogPane().getStyleClass().add("dialog-pane");
    }

    private static class UserStatusCell extends ListCell<UserSummary> {
        @Override
        protected void updateItem(UserSummary item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Circle dot = new Circle(5, item.isOnline() ? Color.web("#22c55e") : Color.web("#64748b"));
            Label name = new Label(item.getDisplayName());
            name.setStyle("-fx-font-weight: bold; -fx-text-fill: #f8fafc;");
            Label handle = new Label("@" + item.getUsername());
            handle.setStyle("-fx-text-fill: #94a3b8;");
            HBox row = new HBox(10, dot, name, handle);
            row.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(handle, Priority.ALWAYS);
            setGraphic(row);
        }
    }
}
