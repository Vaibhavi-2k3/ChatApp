package com.chatapp.client.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Authentication screen supporting Sign In, Account Registration, and Server Host/Port configuration.
 */
public class AuthView extends StackPane {
    @FunctionalInterface
    public interface AuthSubmitHandler {
        void submit(boolean registerMode, String host, int port, String username, String displayName, String password);
    }

    private final Button signInTab = new Button("Sign In");
    private final Button registerTab = new Button("Create Account");

    private final TextField usernameField = new TextField();
    private final VBox displayNameBox = new VBox(6);
    private final TextField displayNameField = new TextField();
    private final PasswordField passwordField = new PasswordField();

    private final TextField hostField = new TextField("localhost");
    private final TextField portField = new TextField("5555");

    private final Label errorLabel = new Label();
    private final Button submitButton = new Button("Sign In");
    private final ProgressIndicator spinner = new ProgressIndicator();

    private boolean registerMode;
    private AuthSubmitHandler submitHandler;

    public AuthView() {
        getStyleClass().add("auth-backdrop");
        setPadding(new Insets(24));

        VBox card = new VBox(18);
        card.getStyleClass().add("auth-card");
        card.setMaxWidth(420);
        card.setMaxHeight(USE_PREF_SIZE);

        Label title = new Label("PulseChat");
        title.getStyleClass().add("brand-title");
        Label subtitle = new Label("Real-time messaging powered by Java Sockets & MySQL");
        subtitle.getStyleClass().add("brand-subtitle");
        subtitle.setWrapText(true);
        VBox header = new VBox(4, title, subtitle);

        HBox tabRow = new HBox(8, signInTab, registerTab);
        signInTab.setMaxWidth(Double.MAX_VALUE);
        registerTab.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(signInTab, Priority.ALWAYS);
        HBox.setHgrow(registerTab, Priority.ALWAYS);
        signInTab.getStyleClass().addAll("tab-toggle", "tab-toggle-active");
        registerTab.getStyleClass().add("tab-toggle");

        signInTab.setOnAction(e -> setRegisterMode(false));
        registerTab.setOnAction(e -> setRegisterMode(true));

        Label userLbl = new Label("Username");
        userLbl.getStyleClass().add("field-label");
        usernameField.setPromptText("e.g. alice_dev");
        usernameField.getStyleClass().add("text-input-modern");

        Label displayLbl = new Label("Display Name");
        displayLbl.getStyleClass().add("field-label");
        displayNameField.setPromptText("e.g. Alice Johnson");
        displayNameField.getStyleClass().add("text-input-modern");
        displayNameBox.getChildren().addAll(displayLbl, displayNameField);
        displayNameBox.setVisible(false);
        displayNameBox.setManaged(false);

        Label passLbl = new Label("Password");
        passLbl.getStyleClass().add("field-label");
        passwordField.setPromptText("Minimum 6 characters");
        passwordField.getStyleClass().add("text-input-modern");

        hostField.getStyleClass().add("text-input-modern");
        portField.getStyleClass().add("text-input-modern");
        HBox serverFields = new HBox(10,
                labeledField("Host", hostField, Priority.ALWAYS),
                labeledField("Port", portField, Priority.NEVER));
        portField.setPrefWidth(95);
        TitledPane serverPane = new TitledPane("Server Connection", serverFields);
        serverPane.setExpanded(false);

        errorLabel.getStyleClass().add("error-banner");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(Double.MAX_VALUE);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        submitButton.getStyleClass().add("primary-button");
        submitButton.setMaxWidth(Double.MAX_VALUE);

        spinner.setPrefSize(20, 20);
        spinner.setVisible(false);
        spinner.setManaged(false);

        HBox submitRow = new HBox(10, submitButton, spinner);
        submitRow.setAlignment(Pos.CENTER);
        HBox.setHgrow(submitButton, Priority.ALWAYS);

        card.getChildren().addAll(
                header,
                tabRow,
                new VBox(6, userLbl, usernameField),
                displayNameBox,
                new VBox(6, passLbl, passwordField),
                serverPane,
                errorLabel,
                submitRow
        );

        getChildren().add(card);

        submitButton.setOnAction(e -> triggerSubmit());
        passwordField.setOnAction(e -> triggerSubmit());
        usernameField.setOnAction(e -> triggerSubmit());
        displayNameField.setOnAction(e -> triggerSubmit());
    }

    private VBox labeledField(String labelText, TextField field, Priority grow) {
        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("field-label");
        VBox box = new VBox(4, lbl, field);
        HBox.setHgrow(box, grow);
        return box;
    }

    private void setRegisterMode(boolean register) {
        this.registerMode = register;
        clearError();
        if (register) {
            signInTab.getStyleClass().remove("tab-toggle-active");
            if (!registerTab.getStyleClass().contains("tab-toggle-active")) {
                registerTab.getStyleClass().add("tab-toggle-active");
            }
            submitButton.setText("Create Account");
        } else {
            registerTab.getStyleClass().remove("tab-toggle-active");
            if (!signInTab.getStyleClass().contains("tab-toggle-active")) {
                signInTab.getStyleClass().add("tab-toggle-active");
            }
            submitButton.setText("Sign In");
        }
        displayNameBox.setVisible(register);
        displayNameBox.setManaged(register);
    }

    private void triggerSubmit() {
        if (submitHandler == null) {
            return;
        }
        clearError();
        String host = hostField.getText() == null ? "localhost" : hostField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            showError("Port must be a valid number.");
            return;
        }
        submitHandler.submit(
                registerMode,
                host.isEmpty() ? "localhost" : host,
                port,
                usernameField.getText(),
                displayNameField.getText(),
                passwordField.getText()
        );
    }

    public void setSubmitHandler(AuthSubmitHandler handler) {
        this.submitHandler = handler;
    }

    public void setBusy(boolean busy) {
        submitButton.setDisable(busy);
        signInTab.setDisable(busy);
        registerTab.setDisable(busy);
        spinner.setVisible(busy);
        spinner.setManaged(busy);
    }

    public void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    public void clearError() {
        errorLabel.setText("");
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    public void clearPassword() {
        passwordField.clear();
    }
}
