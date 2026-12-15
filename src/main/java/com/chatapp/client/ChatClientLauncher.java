package com.chatapp.client;

import javafx.application.Application;

/**
 * Non-Application launcher so JavaFX starts reliably across IDEs and Maven without module-path issues.
 */
public final class ChatClientLauncher {
    private ChatClientLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(ChatClientApp.class, args);
    }
}
