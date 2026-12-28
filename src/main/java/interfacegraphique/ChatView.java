package interfacegraphique;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;
import javafx.stage.FileChooser;
import reseau.ChatClient;
import reseau.Packet;
import reseau.PacketType;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class ChatView extends BorderPane {

    private final ChatClient client;
    private final String username;
    private final VBox conversationsList = new VBox(12);
    private final VBox messagesBox = new VBox(12);
    private final Map<String, List<ChatEntry>> conversations = new ConcurrentHashMap<>();
    private final Map<String, Label> previews = new ConcurrentHashMap<>();
    private final LinkedHashSet<String> onlineUsers = new LinkedHashSet<>();
    private final ExecutorService networkExecutor;
    private final Consumer<Packet> packetListener = this::handlePacket;

    private TextField messageField;
    private Label contactName;
    private Label contactStatus;
    private Label headerInitials;
    private Label connectionStatus;
    private ScrollPane messagesScroll;
    private String selectedUser;
    private String searchText = "";
    private CallView activeCallView;

    /** Keeps the original constructor usable by the existing CallView navigation. */
    public ChatView() {
        this(null, null, List.of());
    }

    public ChatView(ChatClient client, String username, List<String> initialUsers) {
        this.client = client;
        this.username = username;
        networkExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "WhatsApp-Chat-Send");
            thread.setDaemon(true);
            return thread;
        });

        buildLayout();
        updateUsers(initialUsers == null ? List.of() : initialUsers);
        renderConversation();

        if (client == null) {
            connectionStatus.setText("No server session. Return to Login to connect.");
        } else {
            connectionStatus.setText("Connection successful. Connected as " + username);
            try {
                client.addPacketListener(packetListener);
            } catch (RuntimeException e) {
                connectionStatus.setText("Network error: " + readableMessage(e));
            }
        }
    }

    private void buildLayout() {
        VBox sidebar = new VBox(15);
        sidebar.setPadding(new Insets(22, 16, 18, 16));
        sidebar.setPrefWidth(305);
        sidebar.setStyle("-fx-background-color: #f8fbf9; -fx-border-color: transparent #e2ebe6 transparent transparent;");

        Label appTitle = new Label("WhatsAppV1");
        appTitle.setStyle("-fx-font-size: 25px; -fx-font-weight: bold; -fx-text-fill: #087f68;");

        connectionStatus = new Label();
        connectionStatus.setWrapText(true);
        connectionStatus.setStyle("-fx-text-fill: #628077; -fx-font-size: 11px;");

        TextField searchField = new TextField();
        searchField.setPromptText("Search connected users...");
        searchField.setPrefHeight(40);
        searchField.textProperty().addListener((obs, oldValue, newValue) -> {
            searchText = newValue == null ? "" : newValue.trim().toLowerCase();
            applyUserFilter();
        });

        Label conversationTitle = new Label("Connected users");
        conversationTitle.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-padding: 8 0 0 2;");

        ScrollPane contactsScroll = new ScrollPane(conversationsList);
        contactsScroll.setFitToWidth(true);
        contactsScroll.setStyle("-fx-background-color: transparent;");
        VBox.setVgrow(contactsScroll, Priority.ALWAYS);

        Button logoutButton = new Button("Logout");
        logoutButton.setMaxWidth(Double.MAX_VALUE);
        logoutButton.setOnAction(event -> logout());

        sidebar.getChildren().addAll(appTitle, connectionStatus, searchField,
                conversationTitle, contactsScroll, logoutButton);

        Circle avatarCircle = new Circle(23, Color.web("#087f68"));
        headerInitials = new Label("?");
        headerInitials.setStyle("-fx-text-fill: white; -fx-font-weight: bold;");
        StackPane avatar = new StackPane(avatarCircle, headerInitials);

        contactName = new Label("Select a user");
        contactName.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        contactStatus = new Label("Choose someone who is online");
        contactStatus.setStyle("-fx-text-fill: #70847b; -fx-font-size: 11px;");
        VBox contactInfo = new VBox(4, contactName, contactStatus);
        HBox profile = new HBox(12, avatar, contactInfo);
        profile.setAlignment(Pos.CENTER_LEFT);

        Button phoneButton = new Button("Audio");
        phoneButton.setTooltip(new Tooltip("Voice call"));
        Button videoButton = new Button("Video");
        videoButton.setTooltip(new Tooltip("Video call"));
        phoneButton.setOnAction(event -> openCall("AUDIO"));
        videoButton.setOnAction(event -> openCall("VIDEO"));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(15, profile, spacer, phoneButton, videoButton);
        header.setPadding(new Insets(15, 22, 15, 22));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color: white; -fx-border-color: transparent transparent #e8efeb transparent;");

        messagesBox.setPadding(new Insets(20));
        messagesScroll = new ScrollPane(messagesBox);
        messagesScroll.setFitToWidth(true);
        messagesScroll.setStyle("-fx-background-color: #edf4f0; -fx-background: #edf4f0;");
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        Button attachmentButton = new Button("＋");
        attachmentButton.setTooltip(new Tooltip("Attach a file"));
        attachmentButton.setOnAction(event -> chooseAndSendFile());
        Button emojiButton = new Button("☺");
        emojiButton.setTooltip(new Tooltip("Emoji"));
        messageField = new TextField();
        messageField.setPromptText("Type a message...");
        HBox.setHgrow(messageField, Priority.ALWAYS);
        Button sendButton = new Button("Send");
        sendButton.setStyle("-fx-background-color: #087f68; -fx-text-fill: white; -fx-background-radius: 10;");
        sendButton.setOnAction(event -> sendMessage());
        messageField.setOnAction(event -> sendMessage());

        HBox inputArea = new HBox(10, attachmentButton, emojiButton, messageField, sendButton);
        inputArea.setAlignment(Pos.CENTER);
        inputArea.setPadding(new Insets(14, 18, 14, 18));
        inputArea.setStyle("-fx-background-color: white; -fx-border-color: #e8efeb transparent transparent transparent;");

        VBox chatArea = new VBox(header, messagesScroll, inputArea);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);
        setLeft(sidebar);
        setCenter(chatArea);
        setPrefSize(1000, 650);
        setStyle("-fx-background-color: #edf4f0;");
    }

    private void updateUsers(List<String> users) {
        String previousSelection = selectedUser;
        onlineUsers.clear();
        for (String user : users) {
            if (user != null && !user.isBlank() && !user.equals(username)) onlineUsers.add(user);
        }

        conversationsList.getChildren().clear();
        previews.keySet().retainAll(onlineUsers);
        for (String user : onlineUsers) conversationsList.getChildren().add(createUserRow(user));
        applyUserFilter();

        if (previousSelection != null) {
            selectedUser = previousSelection;
            contactName.setText(previousSelection);
            headerInitials.setText(initials(previousSelection));
            boolean online = onlineUsers.contains(previousSelection);
            contactStatus.setText(online ? "Online" : "Offline");
        contactStatus.setStyle(online ? "-fx-text-fill: #087f68;" : "-fx-text-fill: #8a9b94;");
            renderConversation();
        }
        if (onlineUsers.isEmpty()) connectionStatus.setText("Connected; no other users are online.");
        else if (client != null) connectionStatus.setText("Connected as " + username);
    }

    private HBox createUserRow(String user) {
        Circle circle = new Circle(22, Color.web("#087f68"));
        Label initialLabel = new Label(initials(user));
        initialLabel.setStyle("-fx-text-fill: white; -fx-font-weight: bold;");
        StackPane avatar = new StackPane(circle, initialLabel);

        Label nameLabel = new Label(user);
        nameLabel.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");
        Label previewLabel = previews.computeIfAbsent(user, ignored -> new Label("Online"));
        previewLabel.setStyle("-fx-text-fill: #777777;");
        VBox details = new VBox(5, nameLabel, previewLabel);
        HBox.setHgrow(details, Priority.ALWAYS);

        HBox row = new HBox(10, avatar, details);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(11));
        row.setUserData(user);
        row.setStyle("-fx-background-color: white; -fx-background-radius: 14; "
                + "-fx-border-color: #edf2ef; -fx-border-radius: 14; -fx-cursor: hand;");
        row.setOnMouseClicked(event -> selectUser(user));
        return row;
    }

    private void selectUser(String user) {
        selectedUser = user;
        contactName.setText(user);
        headerInitials.setText(initials(user));
        contactStatus.setText("Online");
        contactStatus.setStyle("-fx-text-fill: #087f68;");
        renderConversation();
    }

    private void applyUserFilter() {
        for (var node : conversationsList.getChildren()) {
            if (node instanceof HBox row && row.getUserData() instanceof String user) {
                boolean matches = user.toLowerCase().contains(searchText);
                row.setVisible(matches);
                row.setManaged(matches);
            }
        }
    }

    private void sendMessage() {
        String recipient = selectedUser;
        String content = messageField.getText().trim();
        if (content.isEmpty()) return;
        if (client == null || recipient == null) {
            connectionStatus.setText("Select an online user before sending a message.");
            return;
        }
        if (!onlineUsers.contains(recipient)) {
            connectionStatus.setText(recipient + " is offline.");
            return;
        }

        JsonObject request = new JsonObject();
        request.addProperty("to", recipient);
        request.addProperty("content", content);
        Packet packet = new Packet(PacketType.TEXT_MESSAGE,
                request.toString().getBytes(StandardCharsets.UTF_8));
        messageField.clear();

        networkExecutor.execute(() -> {
            try {
                client.send(packet);
                Platform.runLater(() -> {
                    addMessage(recipient, new ChatEntry(username, content, true));
                    updatePreview(recipient, "You: " + content);
                    connectionStatus.setText("Connected as " + username);
                });
            } catch (RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText(
                        "Message was not sent: " + readableMessage(e)));
            }
        });
    }

    private void handlePacket(Packet packet) {
        if (packet.getType() == PacketType.CALL_REQUEST) {
            JsonObject call = readObject(packet);
            if (call == null) return;
            String caller = stringValue(call, "caller");
            String callId = stringValue(call, "callId");
            String mediaType = stringValue(call, "mediaType");
            if (caller != null && callId != null && mediaType != null) {
                Platform.runLater(() -> showIncomingCall(caller, callId, mediaType));
            }
        } else if (packet.getType() == PacketType.USER_LIST) {
            List<String> users = readUsers(packet);
            Platform.runLater(() -> updateUsers(users));
        } else if (packet.getType() == PacketType.TEXT_MESSAGE) {
            JsonObject message = readObject(packet);
            if (message == null) return;
            String from = stringValue(message, "from");
            String to = stringValue(message, "to");
            String content = stringValue(message, "content");
            if (from == null || content == null || !username.equals(to)) return;
            Platform.runLater(() -> {
                addMessage(from, new ChatEntry(from, content, false));
                updatePreview(from, from + ": " + content);
                if (from.equals(selectedUser)) connectionStatus.setText("New message from " + from);
            });
        } else if (packet.getType() == PacketType.FILE_MESSAGE) {
            ReceivedFile file = readReceivedFile(packet);
            if (file == null || !username.equals(file.recipient())) return;
            Platform.runLater(() -> {
                addMessage(file.sender(), new ChatEntry(file.sender(),
                        "📎 " + file.fileName() + " (saved in received_files/)", false));
                updatePreview(file.sender(), "📎 " + file.fileName());
                connectionStatus.setText("File received from " + file.sender());
            });
        } else if (packet.getType() == PacketType.ERROR) {
            String error = readErrorMessage(packet);
            Platform.runLater(() -> connectionStatus.setText("Network error: " + error));
        }
    }

    private void addMessage(String peer, ChatEntry entry) {
        conversations.computeIfAbsent(peer, ignored -> new ArrayList<>()).add(entry);
        if (peer.equals(selectedUser)) renderConversation();
    }

    private void renderConversation() {
        messagesBox.getChildren().clear();
        if (selectedUser == null) {
            messagesBox.getChildren().add(new Label("Select a connected user to start chatting."));
            return;
        }
        for (ChatEntry entry : conversations.getOrDefault(selectedUser, List.of())) {
            Label message = new Label((entry.outgoing() ? "You" : entry.sender()) + ": " + entry.content());
            message.setWrapText(true);
            message.setMaxWidth(520);
            message.setPadding(new Insets(11, 14, 11, 14));
            message.setTextFill(Color.web("#263b35"));
            message.setStyle(entry.outgoing()
                    ? "-fx-background-color: #c9f2df; -fx-background-radius: 14 14 4 14;"
                    : "-fx-background-color: white; -fx-background-radius: 14 14 14 4; "
                    + "-fx-effect: dropshadow(gaussian, rgba(28, 60, 49, 0.07), 8, 0.1, 0, 2);");
            HBox row = new HBox(message);
            row.setAlignment(entry.outgoing() ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
            messagesBox.getChildren().add(row);
        }
        Platform.runLater(() -> messagesScroll.setVvalue(1.0));
    }

    private void updatePreview(String user, String text) {
        Label preview = previews.get(user);
        if (preview != null) preview.setText(text);
    }

    private void logout() {
        if (client != null) {
            client.removePacketListener(packetListener);
            networkExecutor.execute(() -> {
                try {
                    if (client.isConnected()) client.send(new Packet(PacketType.LOGOUT, new byte[0]));
                } catch (RuntimeException ignored) {
                    // Closing the socket below still ends the local session.
                } finally {
                    client.disconnect();
                }
            });
        }
        networkExecutor.shutdown();
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(new LoginView(), 500, 450));
        stage.setTitle("WhatsAppV1 - Login");
    }

    private void chooseAndSendFile() {
        String recipient = selectedUser;
        if (client == null || recipient == null) {
            connectionStatus.setText("Select an online user before sending a file.");
            return;
        }
        if (!onlineUsers.contains(recipient)) {
            connectionStatus.setText(recipient + " is offline.");
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a file to send to " + recipient);
        java.io.File selectedFile = chooser.showOpenDialog(getScene().getWindow());
        if (selectedFile == null) return;

        Path filePath = selectedFile.toPath();
        String fileName = selectedFile.getName();
        connectionStatus.setText("Sending " + fileName + "...");
        networkExecutor.execute(() -> {
            try {
                client.sendFile(filePath, recipient);
                Platform.runLater(() -> {
                    addMessage(recipient, new ChatEntry(username,
                            "📎 " + fileName + " sent", true));
                    updatePreview(recipient, "You sent " + fileName);
                    connectionStatus.setText("File sent to " + recipient);
                });
            } catch (RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText(
                        "File was not sent: " + readableMessage(e)));
            }
        });
    }

    private void openCall(String mediaType) {
        if (client == null || selectedUser == null) {
            connectionStatus.setText("Select an online user before starting a call.");
            return;
        }
        if (!onlineUsers.contains(selectedUser)) {
            connectionStatus.setText(selectedUser + " is offline.");
            return;
        }
        showCallView(new CallView(client, username, selectedUser, mediaType,
                null, this::returnToChat));
    }

    private void showIncomingCall(String caller, String callId, String mediaType) {
        if (activeCallView != null) return;
        showCallView(new CallView(client, username, caller, mediaType,
                callId, this::returnToChat));
    }

    private void showCallView(CallView callView) {
        activeCallView = callView;
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(callView, 760, 600));
        stage.setTitle("WhatsAppV1 - Call");
        stage.centerOnScreen();
    }

    private void returnToChat() {
        activeCallView = null;
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(this, 1000, 650));
        stage.setTitle("WhatsAppV1 - " + username);
        stage.centerOnScreen();
    }

    private static ReceivedFile readReceivedFile(Packet packet) {
        try (DataInputStream input = new DataInputStream(
                new ByteArrayInputStream(packet.getPayload()))) {
            String sender = readString(input);
            String recipient = readString(input);
            String fileName = readString(input);
            int fileLength = input.readInt();
            if (fileLength < 0 || fileLength != input.available()) return null;
            return new ReceivedFile(sender, recipient, fileName);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String readString(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length <= 0 || length > 1000 || length > input.available()) {
            throw new IOException("Invalid file packet field.");
        }
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static List<String> readUsers(Packet packet) {
        try {
            JsonArray array = JsonParser.parseString(new String(
                    packet.getPayload(), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("users");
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

    private static JsonObject readObject(Packet packet) {
        try {
            return JsonParser.parseString(new String(
                    packet.getPayload(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String stringValue(JsonObject object, String field) {
        if (!object.has(field) || !object.get(field).isJsonPrimitive()
                || !object.get(field).getAsJsonPrimitive().isString()) return null;
        return object.get(field).getAsString();
    }

    private static String readErrorMessage(Packet packet) {
        JsonObject error = readObject(packet);
        String message = error == null ? null : stringValue(error, "message");
        return message == null ? "Unexpected server response." : message;
    }

    private static String initials(String name) {
        return name == null || name.isBlank() ? "?" : name.substring(0, 1).toUpperCase();
    }

    private static String readableMessage(Exception error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private record ChatEntry(String sender, String content, boolean outgoing) { }
    private record ReceivedFile(String sender, String recipient, String fileName) { }
}
