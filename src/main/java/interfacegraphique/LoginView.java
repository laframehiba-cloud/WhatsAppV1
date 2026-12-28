package interfacegraphique;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import reseau.ChatClient;
import reseau.Packet;
import reseau.PacketType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class LoginView extends VBox {

    private final TextField usernameField;
    private final PasswordField passwordField;
    private final Button loginButton;
    private final Label messageLabel;
    private volatile Consumer<Packet> currentLoginListener;
    private volatile Consumer<RuntimeException> currentDisconnectListener;

    public LoginView() {
        Label title = new Label("WhatsAppV1");
        title.setStyle("-fx-font-size: 30px; -fx-font-weight: bold;");

        Label subtitle = new Label("Connect to the WhatsAppV1 server.");

        usernameField = new TextField();
        usernameField.setPromptText("Username");

        passwordField = new PasswordField();
        passwordField.setPromptText("Password is not checked by the server yet");
        passwordField.setDisable(true);

        Label passwordNote = new Label("The server currently checks only the username.");
        passwordNote.setWrapText(true);
        passwordNote.setStyle("-fx-text-fill: #777777; -fx-font-size: 11px;");

        loginButton = new Button("Connect");
        loginButton.setMaxWidth(Double.MAX_VALUE);

        messageLabel = new Label();
        messageLabel.setWrapText(true);

        loginButton.setOnAction(event -> startLogin());
        usernameField.setOnAction(event -> startLogin());

        setAlignment(Pos.CENTER);
        setPadding(new Insets(40));
        setSpacing(15);
        setMaxWidth(350);
        getChildren().addAll(title, subtitle, usernameField, passwordField,
                passwordNote, loginButton, messageLabel);
    }

    private void startLogin() {
        String username = usernameField.getText().trim();
        if (username.isEmpty()) {
            messageLabel.setText("Enter a username.");
            return;
        }

        loginButton.setDisable(true);
        usernameField.setDisable(true);
        messageLabel.setText("Connecting to the server...");

        ChatClient client = new ChatClient();
        AtomicBoolean completed = new AtomicBoolean(false);
        Consumer<Packet> loginListener = packet -> handleLoginPacket(
                client, username, completed, packet);
        currentLoginListener = loginListener;
        Consumer<RuntimeException> disconnectListener = error -> {
            if (completed.compareAndSet(false, true)) {
                Platform.runLater(() -> showLoginError(client, "The server disconnected."));
            }
        };
        currentDisconnectListener = disconnectListener;
        client.addDisconnectListener(disconnectListener);

        Thread connectionThread = new Thread(() -> {
            try {
                client.connect();
                if (completed.get()) {
                    client.disconnect();
                    return;
                }
                client.startListening(loginListener);
                if (completed.get()) {
                    client.disconnect();
                    return;
                }
                client.login(username);
            } catch (RuntimeException e) {
                if (completed.compareAndSet(false, true)) {
                    Platform.runLater(() -> showLoginError(client,
                            "Unable to connect: " + readableMessage(e)));
                }
            }
        }, "WhatsApp-Login-Connect");
        connectionThread.setDaemon(true);
        connectionThread.start();
        java.util.concurrent.CompletableFuture.delayedExecutor(10, java.util.concurrent.TimeUnit.SECONDS)
                .execute(() -> {
                    if (completed.compareAndSet(false, true)) {
                        Platform.runLater(() -> showLoginError(client, "Login timed out. Please try again."));
                    }
                });
    }

    private void handleLoginPacket(ChatClient client, String username,
                                   AtomicBoolean completed, Packet packet) {
        if (packet.getType() == PacketType.ERROR) {
            if (completed.compareAndSet(false, true)) {
                String message = readErrorMessage(packet);
                Platform.runLater(() -> showLoginError(client, message));
            }
            return;
        }

        if (packet.getType() != PacketType.USER_LIST || completed.get()) return;

        List<String> users = readUsers(packet);
        if (!users.contains(username) || !completed.compareAndSet(false, true)) return;

        Platform.runLater(() -> openChat(client, username, users));
    }

    private void openChat(ChatClient client, String username, List<String> users) {
        if (!client.isConnected()) {
            showLoginError(client, "The server disconnected before the chat opened.");
            return;
        }

        ChatView chatView = new ChatView(client, username, users);
        Consumer<Packet> listener = currentLoginListener;
        if (listener != null) client.removePacketListener(listener);
        currentLoginListener = null;
        Consumer<RuntimeException> disconnectListener = currentDisconnectListener;
        if (disconnectListener != null) client.removeDisconnectListener(disconnectListener);
        currentDisconnectListener = null;
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(chatView, 1000, 650));
        stage.setTitle("WhatsAppV1 - " + username);
        stage.centerOnScreen();
        messageLabel.setText("Connection successful.");
    }

    private void showLoginError(ChatClient client, String message) {
        client.disconnect();
        loginButton.setDisable(false);
        usernameField.setDisable(false);
        messageLabel.setText(message);
    }

    private static List<String> readUsers(Packet packet) {
        try {
            JsonObject object = JsonParser.parseString(new String(
                    packet.getPayload(), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray array = object.getAsJsonArray("users");
            List<String> users = new ArrayList<>();
            for (JsonElement item : array) {
                if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                    users.add(item.getAsString());
                }
            }
            return users;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static String readErrorMessage(Packet packet) {
        try {
            JsonObject object = JsonParser.parseString(new String(
                    packet.getPayload(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (object.has("message")) return object.get("message").getAsString();
        } catch (RuntimeException ignored) {
            // Use the generic message if the server sent an unexpected payload.
        }
        return "The server rejected the connection.";
    }

    private static String readableMessage(Exception error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }
}
