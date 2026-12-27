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
import reseau.ChatClient;
import reseau.Packet;
import reseau.PacketType;

import java.nio.charset.StandardCharsets;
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
        sidebar.setPadding(new Insets(20));
        sidebar.setPrefWidth(290);
        sidebar.setStyle("-fx-background-color: #f7f9f8;");

        Label appTitle = new Label("WhatsAppV1");
        appTitle.setStyle("-fx-font-size: 25px; -fx-font-weight: bold; -fx-text-fill: #128C7E;");

        connectionStatus = new Label();
        connectionStatus.setWrapText(true);
        connectionStatus.setStyle("-fx-text-fill: #128C7E; -fx-font-size: 11px;");

        TextField searchField = new TextField();
        searchField.setPromptText("Search connected users...");
        searchField.textProperty().addListener((obs, oldValue, newValue) -> {
            searchText = newValue == null ? "" : newValue.trim().toLowerCase();
            applyUserFilter();
        });

        Label conversationTitle = new Label("Connected users");
        conversationTitle.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");

        ScrollPane contactsScroll = new ScrollPane(conversationsList);
        contactsScroll.setFitToWidth(true);
        contactsScroll.setStyle("-fx-background-color: transparent;");
        VBox.setVgrow(contactsScroll, Priority.ALWAYS);

        Button logoutButton = new Button("Logout");
        logoutButton.setMaxWidth(Double.MAX_VALUE);
        logoutButton.setOnAction(event -> logout());

        sidebar.getChildren().addAll(appTitle, connectionStatus, searchField,
                conversationTitle, contactsScroll, logoutButton);

        Circle avatarCircle = new Circle(23, Color.web("#128C7E"));
        headerInitials = new Label("?");
        headerInitials.setStyle("-fx-text-fill: white; -fx-font-weight: bold;");
        StackPane avatar = new StackPane(avatarCircle, headerInitials);

        contactName = new Label("Select a user");
        contactName.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        contactStatus = new Label("Choose someone who is online");
        contactStatus.setStyle("-fx-text-fill: #777777;");
        VBox contactInfo = new VBox(4, contactName, contactStatus);
        HBox profile = new HBox(12, avatar, contactInfo);
        profile.setAlignment(Pos.CENTER_LEFT);

        Button phoneButton = new Button("Call");
        phoneButton.setTooltip(new Tooltip("Voice call"));
        Button videoButton = new Button("Video");
        videoButton.setTooltip(new Tooltip("Video call"));
        Button callButton = new Button("Start Call");
        phoneButton.setOnAction(event -> openCall());
        videoButton.setOnAction(event -> openCall());
        callButton.setOnAction(event -> openCall());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(15, profile, spacer, phoneButton, videoButton, callButton);
        header.setPadding(new Insets(15));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color: white;");

        messagesBox.setPadding(new Insets(20));
        messagesScroll = new ScrollPane(messagesBox);
        messagesScroll.setFitToWidth(true);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        Button attachmentButton = new Button("+");
        attachmentButton.setTooltip(new Tooltip("Attach a file"));
        Button emojiButton = new Button(":)");
        emojiButton.setTooltip(new Tooltip("Emoji"));
        messageField = new TextField();
        messageField.setPromptText("Type a message...");
        HBox.setHgrow(messageField, Priority.ALWAYS);
        Button sendButton = new Button("Send");
        sendButton.setStyle("-fx-background-color: #128C7E; -fx-text-fill: white;");
        sendButton.setOnAction(event -> sendMessage());
        messageField.setOnAction(event -> sendMessage());

        HBox inputArea = new HBox(10, attachmentButton, emojiButton, messageField, sendButton);
        inputArea.setAlignment(Pos.CENTER);
        inputArea.setPadding(new Insets(15));
        inputArea.setStyle("-fx-background-color: white;");

        VBox chatArea = new VBox(header, messagesScroll, inputArea);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);
        setLeft(sidebar);
        setCenter(chatArea);
        setPrefSize(1000, 650);
        setStyle("-fx-background-color: #eaf0ed;");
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
            contactStatus.setStyle(online ? "-fx-text-fill: #128C7E;" : "-fx-text-fill: #888888;");
            renderConversation();
        }
        if (onlineUsers.isEmpty()) connectionStatus.setText("Connected; no other users are online.");
        else if (client != null) connectionStatus.setText("Connected as " + username);
    }

    private HBox createUserRow(String user) {
        Circle circle = new Circle(23, Color.web("#128C7E"));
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
        row.setPadding(new Insets(10));
        row.setUserData(user);
        row.setStyle("-fx-background-color: white; -fx-background-radius: 12;");
        row.setOnMouseClicked(event -> selectUser(user));
        return row;
    }

    private void selectUser(String user) {
        selectedUser = user;
        contactName.setText(user);
        headerInitials.setText(initials(user));
        contactStatus.setText("Online");
        contactStatus.setStyle("-fx-text-fill: #128C7E;");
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
        if (packet.getType() == PacketType.USER_LIST) {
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
            message.setMaxWidth(560);
            message.setPadding(new Insets(10));
            message.setStyle(entry.outgoing()
                    ? "-fx-background-color: #dcf8c6; -fx-background-radius: 12;"
                    : "-fx-background-color: white; -fx-background-radius: 12;");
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

    private void openCall() {
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(new CallView(contactName.getText(), () -> {
            stage.setScene(new Scene(this, 1000, 650));
            stage.setTitle("WhatsAppV1 - " + username);
        }), 500, 450));
        stage.setTitle("WhatsAppV1 - Call");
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
}
