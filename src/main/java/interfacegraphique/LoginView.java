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
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;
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

    public LoginView() {
        Label brandMark = new Label("W");
        brandMark.setStyle("-fx-text-fill: white; -fx-font-size: 22px; -fx-font-weight: bold;");
        StackPane logo = new StackPane(new Circle(27, javafx.scene.paint.Color.web("#087f68")), brandMark);

        Label title = new Label("Welcome back");
        title.setStyle("-fx-font-size: 27px; -fx-font-weight: bold; -fx-text-fill: #173c32;");

        Label subtitle = new Label("Sign in to continue to WhatsAppV1");
        subtitle.setStyle("-fx-text-fill: #71847c; -fx-font-size: 13px;");

        usernameField = new TextField();
        usernameField.setPromptText("Username");

        passwordField = new PasswordField();
        passwordField.setPromptText("Password sign-in coming later");
        passwordField.setDisable(true);

        Label passwordNote = new Label("Password sign-in is not enabled yet. Connect with your username.");
        passwordNote.setWrapText(true);
        passwordNote.setStyle("-fx-text-fill: #777777; -fx-font-size: 11px;");

        loginButton = new Button("Connect");
        loginButton.setMaxWidth(Double.MAX_VALUE);

        messageLabel = new Label();
        messageLabel.setWrapText(true);

        loginButton.setOnAction(event -> startLogin());
        usernameField.setOnAction(event -> startLogin());

        VBox card = new VBox(15, logo, title, subtitle, usernameField, passwordField,
                passwordNote, loginButton, messageLabel);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(38, 40, 36, 40));
        card.setMaxWidth(410);
        card.setStyle("-fx-background-color: white; -fx-background-radius: 22; "
                + "-fx-effect: dropshadow(gaussian, rgba(28, 60, 49, 0.13), 28, 0.16, 0, 9);");
        VBox.setMargin(logo, new Insets(0, 0, 8, 0));
        usernameField.setPrefHeight(44);
        passwordField.setPrefHeight(44);
        loginButton.setPrefHeight(46);
        messageLabel.setStyle("-fx-text-fill: #a33f3f; -fx-font-size: 12px;");
        setAlignment(Pos.CENTER);
        setPadding(new Insets(30));
        setStyle("-fx-background-color: linear-gradient(to bottom right, #eff7f2, #e3f1ea);");
        getChildren().add(card);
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

        Thread connectionThread = new Thread(() -> {
            try {
                client.connect();
                client.startListening(loginListener);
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
