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
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.Group;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class ChatView extends BorderPane {

    private final ChatClient client;
    private final String username;
    private final VBox conversationsList = new VBox(12);
    private final VBox messagesBox = new VBox(12);
    private final Map<String, List<ChatEntry>> conversations = new ConcurrentHashMap<>();
    private final Map<String, Label> previews = new ConcurrentHashMap<>();
    private final Map<String, String> sendStates = new java.util.HashMap<>();
    private final LinkedHashSet<String> onlineUsers = new LinkedHashSet<>();
    private final LinkedHashSet<String> recentChats = new LinkedHashSet<>();
    private ToggleButton chatsTab;
    private ToggleButton onlineTab;
    private final Map<String, GroupInfo> groups = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<String, GroupEntry>> groupMessages = new LinkedHashMap<>();
    private final ScheduledExecutorService networkExecutor;
    private long presenceVersion = -1;
    private final Consumer<Packet> packetListener = this::handlePacket;
    private final Consumer<RuntimeException> disconnectListener = error ->
            Platform.runLater(() -> this.connectionStatus.setText("Disconnected from the server."));

    private TextField messageField;
    private Label contactName;
    private Label contactStatus;
    private Label headerInitials;
    private Group headerGroupIcon;
    private Circle headerAvatarCircle;
    private Rectangle headerGroupBackground;
    private Button groupInfoButton;
    private Button phoneButton;
    private Button videoButton;
    private Button audioMeetingButton;
    private Button videoMeetingButton;
    private Button endMeetingButton;
    private final Map<String, String> hostedMeetings = new LinkedHashMap<>();
    private String pendingMeetingGroup;
    private GroupCreation pendingGroup;
    private String groupToSelect;
    private Label connectionStatus;
    private ScrollPane messagesScroll;
    private String selectedUser;
    private String selectedGroupId;
    private String searchText = "";
    private CallView activeCallView;
    private IncomingCall pendingIncomingCall;
    private MeetingView activeMeetingView;
    private Stage chatStage;
    private Scene chatScene;
    private javafx.event.EventHandler<javafx.stage.WindowEvent> previousCloseHandler;

    /** Keeps the original constructor usable by the existing CallView navigation. */
    public ChatView() {
        this(null, null, List.of());
    }

    public ChatView(ChatClient client) {
        this(client, client == null ? null : client.getUsername(), List.of());
    }

    public ChatView(ChatClient client, String username, List<String> initialUsers) {
        this.client = client;
        this.username = username;
        networkExecutor = Executors.newSingleThreadScheduledExecutor(task -> {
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
                client.addDisconnectListener(disconnectListener);
                client.addPacketListener(packetListener);
                networkExecutor.scheduleWithFixedDelay(this::refreshOnlineUsers, 0, 15,
                        java.util.concurrent.TimeUnit.SECONDS);
                networkExecutor.execute(() -> {
                    try {
                        client.requestGroups();
                    } catch (RuntimeException e) {
                        Platform.runLater(() -> connectionStatus.setText(
                                "Could not load groups: " + readableMessage(e)));
                    }
                });
            } catch (RuntimeException e) {
                connectionStatus.setText("Network error: " + readableMessage(e));
            }
        }
    }

    private void buildLayout() {
        getStyleClass().add("chat-shell");
        getStylesheets().add(getClass().getResource("/css/chat.css").toExternalForm());

        VBox sidebar = new VBox(12);
        sidebar.getStyleClass().add("chat-sidebar");
        sidebar.setPrefWidth(300);
        sidebar.setMinWidth(245);

        Label appTitle = new Label("WhatsAppV1");
        appTitle.getStyleClass().add("app-title");
        connectionStatus = new Label();
        connectionStatus.getStyleClass().add("connection-status");
        connectionStatus.setWrapText(true);

        TextField searchField = new TextField();
        searchField.setPromptText("Search chats or users...");
        searchField.textProperty().addListener((obs, oldValue, newValue) -> {
            searchText = newValue == null ? "" : newValue.trim().toLowerCase(java.util.Locale.ROOT);
            applyUserFilter();
        });

        ToggleGroup tabs = new ToggleGroup();
        chatsTab = new ToggleButton("Chats");
        onlineTab = new ToggleButton("Online users");
        chatsTab.setToggleGroup(tabs);
        onlineTab.setToggleGroup(tabs);
        chatsTab.getStyleClass().add("chat-tab");
        onlineTab.getStyleClass().add("chat-tab");
        onlineTab.setSelected(true);
        HBox.setHgrow(chatsTab, Priority.ALWAYS);
        HBox.setHgrow(onlineTab, Priority.ALWAYS);
        chatsTab.setMaxWidth(Double.MAX_VALUE);
        onlineTab.setMaxWidth(Double.MAX_VALUE);
        HBox tabBar = new HBox(5, chatsTab, onlineTab);
        tabs.selectedToggleProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == null) {
                if (oldTab != null) oldTab.setSelected(true);
            } else {
                refreshContactList();
            }
        });

        Button newGroupButton = new Button("+ New group");
        newGroupButton.getStyleClass().add("secondary-button");
        newGroupButton.setMaxWidth(Double.MAX_VALUE);
        newGroupButton.setDisable(client == null);
        newGroupButton.setOnAction(event -> createGroup());
        Button refreshButton = new Button("Refresh users");
        refreshButton.getStyleClass().add("secondary-button");
        refreshButton.setMaxWidth(Double.MAX_VALUE);
        refreshButton.setDisable(client == null);
        refreshButton.setOnAction(event -> networkExecutor.execute(this::refreshOnlineUsers));

        conversationsList.setSpacing(5);
        ScrollPane contactsScroll = new ScrollPane(conversationsList);
        contactsScroll.setFitToWidth(true);
        contactsScroll.getStyleClass().add("contacts-scroll");
        VBox.setVgrow(contactsScroll, Priority.ALWAYS);

        Button logoutButton = new Button("Log out");
        logoutButton.getStyleClass().add("secondary-button");
        logoutButton.setMaxWidth(Double.MAX_VALUE);
        logoutButton.setOnAction(event -> logout());
        sidebar.getChildren().addAll(appTitle, connectionStatus, searchField,
                tabBar, refreshButton, newGroupButton, contactsScroll, logoutButton);

        headerAvatarCircle = new Circle(23, Color.web("#3f55d4"));
        headerGroupBackground = groupBackground();
        headerGroupBackground.setVisible(false);
        headerInitials = new Label("?");
        headerInitials.getStyleClass().add("avatar-text");
        headerGroupIcon = groupGlyph(23);
        headerGroupIcon.setVisible(false);
        StackPane avatar = new StackPane(headerAvatarCircle, headerGroupBackground, headerInitials, headerGroupIcon);
        contactName = new Label("Select a chat");
        contactName.getStyleClass().add("contact-title");
        contactStatus = new Label("Choose a conversation or an online user");
        contactStatus.getStyleClass().add("muted-text");
        VBox contactInfo = new VBox(4, contactName, contactStatus);
        HBox profile = new HBox(12, avatar, contactInfo);
        profile.setAlignment(Pos.CENTER_LEFT);

        phoneButton = new Button("Audio");
        videoButton = new Button("Video");
        groupInfoButton = new Button("Group info");
        groupInfoButton.getStyleClass().add("secondary-button");
        groupInfoButton.setOnAction(event -> showGroupInfo());
        groupInfoButton.setVisible(false);
        groupInfoButton.managedProperty().bind(groupInfoButton.visibleProperty());
        audioMeetingButton = meetingButton("Start audio meeting", "AUDIO");
        videoMeetingButton = meetingButton("Start video meeting", "VIDEO");
        endMeetingButton = new Button("End meeting");
        endMeetingButton.getStyleClass().add("secondary-button");
        endMeetingButton.setOnAction(event -> endHostedMeeting());
        for (Button button : List.of(audioMeetingButton, videoMeetingButton, endMeetingButton)) {
            button.setVisible(false);
            button.managedProperty().bind(button.visibleProperty());
        }
        phoneButton.getStyleClass().add("secondary-button");
        videoButton.getStyleClass().add("secondary-button");
        phoneButton.setTooltip(new Tooltip("Voice call"));
        videoButton.setTooltip(new Tooltip("Video call"));
        phoneButton.setOnAction(event -> openCall("AUDIO"));
        videoButton.setOnAction(event -> openCall("VIDEO"));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(10, profile, spacer, phoneButton, videoButton, groupInfoButton,
                audioMeetingButton, videoMeetingButton, endMeetingButton);
        header.getStyleClass().add("chat-header");
        header.setAlignment(Pos.CENTER_LEFT);

        messagesBox.setPadding(new Insets(24));
        messagesScroll = new ScrollPane(messagesBox);
        messagesScroll.setFitToWidth(true);
        messagesScroll.getStyleClass().add("messages-scroll");
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        Button attachmentButton = new Button("+");
        attachmentButton.getStyleClass().add("secondary-button");
        attachmentButton.setTooltip(new Tooltip("Attach a file"));
        attachmentButton.setOnAction(event -> chooseAndSendFile());
        Button emojiButton = new Button(":)");
        emojiButton.getStyleClass().add("secondary-button");
        emojiButton.setTooltip(new Tooltip("Choose an emoji"));
        messageField = new TextField();
        messageField.setPromptText("Type a message...");
        emojiButton.setOnAction(event -> {
            ContextMenu menu = new ContextMenu();
            for (String emoji : List.of(Character.toString(0x1F600), Character.toString(0x1F44D),
                    Character.toString(0x2764) + Character.toString(0xFE0F), Character.toString(0x1F602))) {
                MenuItem item = new MenuItem(emoji);
                item.setOnAction(e -> {
                    messageField.appendText(emoji);
                    messageField.requestFocus();
                });
                menu.getItems().add(item);
            }
            menu.show(emojiButton, javafx.geometry.Side.TOP, 0, 0);
        });
        HBox.setHgrow(messageField, Priority.ALWAYS);
        Button sendButton = new Button("Send");
        sendButton.getStyleClass().add("primary-button");
        sendButton.setOnAction(event -> sendMessage());
        messageField.setOnAction(event -> sendMessage());
        HBox inputArea = new HBox(10, attachmentButton, emojiButton, messageField, sendButton);
        inputArea.getStyleClass().add("chat-composer");
        inputArea.setAlignment(Pos.CENTER);
        VBox chatArea = new VBox(header, messagesScroll, inputArea);
        setLeft(sidebar);
        setCenter(chatArea);
        setPrefSize(1100, 700);
    }

    private void updateUsers(List<String> users) {
        String previousSelection = selectedUser;
        onlineUsers.clear();
        for (String user : users) {
            if (user != null && !user.isBlank() && !user.equals(username)) onlineUsers.add(user);
        }
        onlineTab.setText("Online users (" + onlineUsers.size() + ")");
        previews.forEach((user, label) -> {
            if (!conversations.containsKey(user)) label.setText(onlineUsers.contains(user) ? "Online" : "Offline");
        });

        refreshContactList();

        if (previousSelection != null) {
            selectedUser = previousSelection;
            contactName.setText(previousSelection);
            headerInitials.setText(initials(previousSelection));
            boolean online = onlineUsers.contains(previousSelection);
            contactStatus.setText(online ? "Online" : "Offline");
            contactStatus.getStyleClass().setAll(online ? "online-text" : "muted-text");
            renderConversation();
        }
        if (onlineUsers.isEmpty()) connectionStatus.setText("Connected; no other users are online.");
        else if (client != null) connectionStatus.setText("Connected as " + username);
    }

    private void refreshOnlineUsers() {
        if (client == null || !client.isConnected()) return;
        try {
            client.requestOnlineUsers();
        } catch (RuntimeException e) {
            Platform.runLater(() -> connectionStatus.setText("Could not refresh users: " + readableMessage(e)));
        }
    }

    private void refreshContactList() {
        if (chatsTab == null || onlineTab == null) return;
        conversationsList.getChildren().clear();
        boolean online = onlineTab.isSelected();
        for (String user : online ? onlineUsers : recentChats) {
            conversationsList.getChildren().add(createUserRow(user));
        }
        if (!online) {
            for (GroupInfo group : groups.values()) conversationsList.getChildren().add(createGroupRow(group));
        }
        if (conversationsList.getChildren().isEmpty()) {
            Label empty = new Label(online ? "No other users are online." : "No chats yet. Open Online users to start a chat.");
            empty.setWrapText(true);
            empty.getStyleClass().add("empty-list");
            conversationsList.getChildren().add(empty);
        }
        applyUserFilter();
    }

    private HBox createUserRow(String user) {
        Circle circle = new Circle(23, Color.web("#3f55d4"));
        Label initialLabel = new Label(initials(user));
        initialLabel.getStyleClass().add("avatar-text");
        StackPane avatar = new StackPane(circle, initialLabel);

        Label nameLabel = new Label(user);
        nameLabel.getStyleClass().add("row-title");
        Label previewLabel = new Label();
        Label savedPreview = previews.get(user);
        previewLabel.textProperty().bind(savedPreview == null
                ? previews.computeIfAbsent(user, ignored -> new Label(onlineUsers.contains(user) ? "Online" : "Offline")).textProperty()
                : savedPreview.textProperty());
        previewLabel.getStyleClass().add("muted-text");
        previewLabel.setMaxWidth(180);
        VBox details = new VBox(5, nameLabel, previewLabel);
        HBox.setHgrow(details, Priority.ALWAYS);

        HBox row = new HBox(10, avatar, details);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10));
        row.setUserData(user);
        row.getStyleClass().add("contact-row");
        if (user.equals(selectedUser)) row.getStyleClass().add("selected-row");
        row.setOnMouseClicked(event -> selectUser(user));
        return row;
    }

    private HBox createGroupRow(GroupInfo group) {
        StackPane avatar = new StackPane(groupBackground(), groupGlyph(22));
        Label name = new Label(group.name());
        name.getStyleClass().add("row-title");
        int count = group.memberNames().size();
        Label members = new Label(count + (count == 1 ? " member" : " members"));
        members.getStyleClass().add("muted-text");
        HBox row = new HBox(10, avatar, new VBox(5, name, members));
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10));
        row.setUserData(group);
        row.getStyleClass().add("contact-row");
        if (group.id().equals(selectedGroupId)) row.getStyleClass().add("selected-row");
        row.setOnMouseClicked(event -> selectGroup(group));
        if (username != null && username.equals(group.owner())) {
            MenuItem add = new MenuItem("Add member");
            add.setOnAction(event -> changeGroupMember(group, true));
            MenuItem remove = new MenuItem("Remove member");
            remove.setOnAction(event -> changeGroupMember(group, false));
            row.setOnContextMenuRequested(event ->
                    new ContextMenu(add, remove).show(row, event.getScreenX(), event.getScreenY()));
        }
        return row;
    }

    private static Group groupGlyph(double size) {
        SVGPath people = new SVGPath();
        people.setContent("M16 11c1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3 1.34 3 3 3z "
                + "M8 11c1.66 0 3-1.34 3-3S9.66 5 8 5 5 6.34 5 8s1.34 3 3 3z "
                + "M8 13c-2.33 0-7 1.17-7 3.5V19h12v-2.5c0-1.04.5-1.94 1.3-2.68C12.56 13.3 9.55 13 8 13z "
                + "M16 13c-.4 0-.9.03-1.4.1 1.5.95 2.4 2.1 2.4 3.4V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z");
        people.setFill(Color.WHITE);
        people.setScaleX(size / 24);
        people.setScaleY(size / 24);
        return new Group(people);
    }

    private static Rectangle groupBackground() {
        Rectangle background = new Rectangle(46, 46, Color.web("#3f55d4"));
        background.setArcWidth(22);
        background.setArcHeight(22);
        return background;
    }

    private void setGroupHeader(boolean group) {
        headerGroupIcon.setVisible(group);
        headerGroupBackground.setVisible(group);
        headerAvatarCircle.setVisible(!group);
        headerInitials.setVisible(!group);
        groupInfoButton.setVisible(group);
        phoneButton.setVisible(!group);
        videoButton.setVisible(!group);
        phoneButton.setManaged(!group);
        videoButton.setManaged(!group);
        updateMeetingButtons();
    }

    private Button meetingButton(String label, String mediaType) {
        Button button = new Button(label);
        button.getStyleClass().add("secondary-button");
        button.setOnAction(event -> startGroupMeeting(mediaType));
        return button;
    }

    private void updateMeetingButtons() {
        boolean group = selectedGroupId != null;
        boolean hosting = group && hostedMeetings.containsKey(selectedGroupId);
        audioMeetingButton.setVisible(group && !hosting);
        videoMeetingButton.setVisible(group && !hosting);
        endMeetingButton.setVisible(hosting);
        boolean waiting = client == null || pendingMeetingGroup != null;
        audioMeetingButton.setDisable(waiting);
        videoMeetingButton.setDisable(waiting);
        endMeetingButton.setDisable(client == null);
    }

    private void startGroupMeeting(String mediaType) {
        String groupId = selectedGroupId;
        if (client == null || groupId == null || pendingMeetingGroup != null
                || hostedMeetings.containsKey(groupId)) return;
        pendingMeetingGroup = groupId;
        updateMeetingButtons();
        connectionStatus.setText("Starting " + mediaType.toLowerCase(java.util.Locale.ROOT) + " meeting...");
        networkExecutor.execute(() -> {
            try {
                client.startMeeting(groupId, mediaType);
            } catch (RuntimeException e) {
                Platform.runLater(() -> {
                    if (groupId.equals(pendingMeetingGroup)) pendingMeetingGroup = null;
                    updateMeetingButtons();
                    connectionStatus.setText("Could not start meeting: " + readableMessage(e));
                });
            }
        });
        networkExecutor.schedule(() -> Platform.runLater(() -> {
            if (groupId.equals(pendingMeetingGroup)) {
                pendingMeetingGroup = null;
                updateMeetingButtons();
                connectionStatus.setText("Meeting start was not confirmed. Check the server before retrying.");
            }
        }), 20, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void endHostedMeeting() {
        String meetingId = hostedMeetings.get(selectedGroupId);
        if (client == null || meetingId == null) return;
        networkExecutor.execute(() -> {
            try {
                client.endMeeting(meetingId);
            } catch (RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText("Could not end meeting: " + readableMessage(e)));
            }
        });
    }

    private void showGroupInfo() {
        GroupInfo group = groups.get(selectedGroupId);
        if (group == null) return;
        boolean owner = username != null && username.equals(group.owner());
        PrototypePanel panel = new PrototypePanel(getScene().getWindow(), "Group info");
        Label name = new Label(group.name() + " - " + group.memberNames().size() + " members");
        name.setStyle("-fx-font-weight: bold; -fx-text-fill: #1c2340;");
        VBox members = new VBox(8);
        for (String member : group.memberNames()) {
            Label label = new Label(member + (member.equals(group.owner()) ? " (admin)" : ""));
            HBox.setHgrow(label, Priority.ALWAYS);
            HBox row = new HBox(8, label);
            row.setAlignment(Pos.CENTER_LEFT);
            if (owner && !member.equals(username)) {
                Button remove = PrototypePanel.action("Remove", "secondary");
                remove.setOnAction(event -> { panel.close(); updateGroupMember(group, member, false); });
                row.getChildren().add(remove);
            }
            members.getChildren().add(row);
        }
        ScrollPane scroll = new ScrollPane(members);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(Math.min(180, Math.max(60, group.memberNames().size() * 36)));
        panel.body.getChildren().addAll(name, scroll);
        if (owner) {
            List<String> available = onlineUsers.stream()
                    .filter(user -> !group.memberNames().contains(user)).sorted().toList();
            if (!available.isEmpty()) {
                panel.body.getChildren().add(new Label("Add an online member"));
                for (String user : available) {
                    Button add = PrototypePanel.action("+ " + user, "secondary");
                    add.setOnAction(event -> { panel.close(); updateGroupMember(group, user, true); });
                    panel.body.getChildren().add(add);
                }
            }
        }
        Button done = PrototypePanel.action("Done", "primary");
        done.setOnAction(event -> panel.close());
        panel.footer.getChildren().add(done);
        panel.show();
    }

    private void changeGroupMember(GroupInfo group, boolean add) {
        List<String> choices = add
                ? onlineUsers.stream().filter(user -> !group.memberNames().contains(user)).toList()
                : group.memberNames().stream().filter(user -> !user.equals(username)).toList();
        if (choices.isEmpty()) {
            connectionStatus.setText(add ? "No online users available to add." : "No members to remove.");
            return;
        }
        ChoiceDialog<String> dialog = new ChoiceDialog<>(choices.get(0), choices);
        dialog.setTitle(add ? "Add member" : "Remove member");
        dialog.setHeaderText(group.name());
        dialog.setContentText("Choose a user:");
        dialog.showAndWait().ifPresent(user -> updateGroupMember(group, user, add));
    }

    private void updateGroupMember(GroupInfo group, String user, boolean add) {
        networkExecutor.execute(() -> {
            try {
                if (add) client.addGroupMember(group.id(), user);
                else client.removeGroupMember(group.id(), user);
            } catch (RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText("Could not update group: " + readableMessage(e)));
            }
        });
    }

    private void selectGroup(GroupInfo group) {
        selectedUser = null;
        selectedGroupId = group.id();
        setGroupHeader(true);
        contactName.setText(group.name());
        headerInitials.setText(initials(group.name()));
        int count = group.memberNames().size();
        contactStatus.setText(count + (count == 1 ? " member" : " members"));
        contactStatus.getStyleClass().setAll("muted-text");
        chatsTab.setSelected(true);
        refreshContactList();
        renderConversation();
        requestGroupPage(group.id(), 0);
    }

    private void requestGroupPage(String groupId, int offset) {
        networkExecutor.execute(() -> {
            try {
                client.requestGroupHistory(groupId, offset, 100);
            } catch (RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText(
                        "Could not load group history: " + readableMessage(e)));
            }
        });
    }

    private void selectUser(String user) {
        selectedGroupId = null;
        setGroupHeader(false);
        selectedUser = user;
        contactName.setText(user);
        headerInitials.setText(initials(user));
        contactStatus.setText(onlineUsers.contains(user) ? "Online" : "Offline");
        contactStatus.getStyleClass().setAll(onlineUsers.contains(user) ? "online-text" : "muted-text");
        recentChats.add(user);
        chatsTab.setSelected(true);
        refreshContactList();
        renderConversation();
    }

    private void applyUserFilter() {
        for (var node : conversationsList.getChildren()) {
            if (node instanceof HBox row) {
                Object data = row.getUserData();
                String name = data instanceof String user ? user
                        : data instanceof GroupInfo group ? group.name() : "";
                boolean matches = name.toLowerCase(java.util.Locale.ROOT).contains(searchText);
                row.setVisible(matches);
                row.setManaged(matches);
            }
        }
    }

    private void sendMessage() {
        String recipient = selectedUser;
        String content = messageField.getText().trim();
        if (content.isEmpty()) return;
        if (client != null && selectedGroupId != null) {
            String groupId = selectedGroupId;
            messageField.clear();
            networkExecutor.execute(() -> {
                try {
                    client.sendGroupMessage(groupId, content);
                } catch (RuntimeException e) {
                    Platform.runLater(() -> connectionStatus.setText(
                            "Group message was not sent: " + readableMessage(e)));
                }
            });
            return;
        }
        if (client == null || recipient == null) {
            connectionStatus.setText("Select an online user before sending a message.");
            return;
        }
        if (!onlineUsers.contains(recipient)) {
            connectionStatus.setText(recipient + " is offline.");
            return;
        }

        JsonObject request = new JsonObject();
        String messageId = java.util.UUID.randomUUID().toString();
        request.addProperty("to", recipient);
        request.addProperty("content", content);
        request.addProperty("clientMessageId", messageId);
        Packet packet = new Packet(PacketType.TEXT_MESSAGE,
                request.toString().getBytes(StandardCharsets.UTF_8));
        sendStates.put(messageId, "Sending…");
        addMessage(recipient, new ChatEntry(username, content, true, messageId));
        updatePreview(recipient, "You: " + content);
        messageField.clear();

        networkExecutor.execute(() -> {
            try {
                client.send(packet);
            } catch (RuntimeException e) {
                Platform.runLater(() -> setSendState(recipient, messageId, "Failed: " + readableMessage(e)));
            }
        });
        java.util.concurrent.CompletableFuture.delayedExecutor(10, java.util.concurrent.TimeUnit.SECONDS)
                .execute(() -> Platform.runLater(() -> {
                    if ("Sending…".equals(sendStates.get(messageId))) {
                        setSendState(recipient, messageId, "Unconfirmed — check the server connection");
                    }
                }));
    }

    private void setSendState(String peer, String id, String state) {
        sendStates.put(id, state);
        if (peer.equals(selectedUser)) renderConversation();
    }

    private void handlePacket(Packet packet) {
        if (packet.getType() == PacketType.MEETING_INVITE) {
            JsonObject meeting = readObject(packet);
            if (meeting == null) return;
            Platform.runLater(() -> showMeetingInvite(meeting));
        } else if (packet.getType() == PacketType.MEETING_STARTED
                || packet.getType() == PacketType.MEETING_JOINED) {
            JsonObject meeting = readObject(packet);
            if (meeting == null) return;
            String groupId = stringValue(meeting, "groupId");
            String meetingId = stringValue(meeting, "meetingId");
            String token = stringValue(meeting, "token");
            int port = meeting.has("udpPort") ? meeting.get("udpPort").getAsInt() : 0;
            boolean hosting = packet.getType() == PacketType.MEETING_STARTED;
            if (groupId == null || meetingId == null || token == null || port <= 0) return;
            Platform.runLater(() -> {
                if (hosting) hostedMeetings.put(groupId, meetingId);
                if (groupId.equals(pendingMeetingGroup)) pendingMeetingGroup = null;
                updateMeetingButtons();
                if (hosting && activeMeetingView == null && activeCallView == null) {
                    showMeetingView(meeting);
                }
                if (activeMeetingView != null && meetingId.equals(activeMeetingView.meetingId())) {
                    activeMeetingView.activate(token, port, stringList(meeting, "participants"));
                } else {
                    networkExecutor.execute(() -> {
                        try {
                            if (hosting) client.endMeeting(meetingId);
                            else client.leaveMeeting(meetingId);
                        } catch (RuntimeException ignored) { }
                    });
                }
            });
        } else if (packet.getType() == PacketType.MEETING_REJECTED) {
            JsonObject meeting = readObject(packet);
            if (meeting == null) return;
            String id = stringValue(meeting, "meetingId");
            String member = stringValue(meeting, "username");
            Platform.runLater(() -> {
                if (activeMeetingView != null && activeMeetingView.meetingId().equals(id) && member != null) {
                    activeMeetingView.notice(member + " declined the invitation.");
                }
            });
        } else if (packet.getType() == PacketType.MEETING_PARTICIPANTS) {
            JsonObject meeting = readObject(packet);
            if (meeting == null) return;
            String meetingId = stringValue(meeting, "meetingId");
            List<String> names = stringList(meeting, "participants");
            Platform.runLater(() -> {
                if (activeMeetingView != null && activeMeetingView.meetingId().equals(meetingId)) {
                    activeMeetingView.updateParticipants(names);
                }
            });
        } else if (packet.getType() == PacketType.MEETING_ENDED) {
            JsonObject meeting = readObject(packet);
            String meetingId = meeting == null ? null : stringValue(meeting, "meetingId");
            if (meetingId == null) return;
            Platform.runLater(() -> {
                hostedMeetings.values().removeIf(meetingId::equals);
                updateMeetingButtons();
                connectionStatus.setText("Meeting ended.");
                if (activeMeetingView != null && activeMeetingView.meetingId().equals(meetingId)) {
                    activeMeetingView.ended();
                }
            });
        } else if (packet.getType() == PacketType.CALL_REQUEST) {
            JsonObject call = readObject(packet);
            if (call == null) return;
            String caller = stringValue(call, "caller");
            String callId = stringValue(call, "callId");
            String mediaType = stringValue(call, "mediaType");
            if (caller != null && callId != null && mediaType != null) {
                Platform.runLater(() -> showIncomingCall(caller, callId, mediaType));
            }
        } else if (packet.getType() == PacketType.GROUP_CREATED) {
            JsonObject body = readObject(packet);
            String id = body == null ? null : stringValue(body, "groupId");
            if (id == null) return;
            Platform.runLater(() -> {
                GroupCreation creation = pendingGroup;
                pendingGroup = null;
                groupToSelect = id;
                if (creation == null) return;
                networkExecutor.execute(() -> {
                    for (String member : creation.members()) {
                        try {
                            client.addGroupMember(id, member);
                        } catch (RuntimeException e) {
                            Platform.runLater(() -> connectionStatus.setText(
                                    "Could not add " + member + ": " + readableMessage(e)));
                        }
                    }
                });
            });
        } else if (packet.getType() == PacketType.GROUP_LIST) {
            JsonObject body = readObject(packet);
            if (body == null || !body.has("groups") || !body.get("groups").isJsonArray()) return;
            List<GroupInfo> received = new ArrayList<>();
            for (JsonElement item : body.getAsJsonArray("groups")) {
                if (!item.isJsonObject()) continue;
                JsonObject group = item.getAsJsonObject();
                String id = stringValue(group, "groupId");
                String name = stringValue(group, "name");
                if (id != null && name != null) {
                    List<String> members = new ArrayList<>();
                    if (group.has("members") && group.get("members").isJsonArray()) {
                        for (JsonElement member : group.getAsJsonArray("members")) {
                            if (member.isJsonPrimitive()) members.add(member.getAsString());
                        }
                    }
                    received.add(new GroupInfo(id, name, stringValue(group, "owner"), List.copyOf(members)));
                }
            }
            Platform.runLater(() -> {
                groups.clear();
                for (GroupInfo group : received) groups.put(group.id(), group);
                if (selectedGroupId != null && !groups.containsKey(selectedGroupId)) {
                    selectedGroupId = null;
                    setGroupHeader(false);
                    contactName.setText("Select a user");
                    headerInitials.setText("?");
                    contactStatus.setText("Choose someone to chat");
                    renderConversation();
                }
                updateUsers(new ArrayList<>(onlineUsers));
                if (groupToSelect != null && groups.containsKey(groupToSelect)) {
                    GroupInfo created = groups.get(groupToSelect);
                    groupToSelect = null;
                    selectGroup(created);
                } else if (selectedGroupId != null && groups.containsKey(selectedGroupId)) {
                    GroupInfo current = groups.get(selectedGroupId);
                    int count = current.memberNames().size();
                    contactStatus.setText(count + (count == 1 ? " member" : " members"));
                }
            });
        } else if (packet.getType() == PacketType.GROUP_MEMBER_UPDATED) {
            networkExecutor.execute(() -> {
                try {
                    client.requestGroups();
                } catch (RuntimeException e) {
                    Platform.runLater(() -> connectionStatus.setText(
                            "Could not refresh groups: " + readableMessage(e)));
                }
            });
        } else if (packet.getType() == PacketType.GROUP_MESSAGE) {
            JsonObject body = readObject(packet);
            if (body != null) Platform.runLater(() -> addGroupMessage(body));
        } else if (packet.getType() == PacketType.GROUP_HISTORY) {
            JsonObject body = readObject(packet);
            if (body == null || !body.has("messages") || !body.get("messages").isJsonArray()) return;
            Platform.runLater(() -> {
                JsonArray messages = body.getAsJsonArray("messages");
                for (JsonElement item : messages) {
                    if (item.isJsonObject()) addGroupMessage(item.getAsJsonObject());
                }
                String id = stringValue(body, "groupId");
                int offset = body.has("offset") ? body.get("offset").getAsInt() : 0;
                if (id != null && messages.size() == 100) requestGroupPage(id, offset + 100);
            });
        } else if (packet.getType() == PacketType.USER_LIST) {
            List<String> users = readUsers(packet);
            JsonObject body = readObject(packet);
            long version = body != null && body.has("version") ? body.get("version").getAsLong() : -1;
            Platform.runLater(() -> {
                if (version < presenceVersion) return;
                presenceVersion = version;
                updateUsers(users);
            });
        } else if (packet.getType() == PacketType.MESSAGE_RESULT) {
            JsonObject result = readObject(packet);
            if (result == null) return;
            String id = stringValue(result, "clientMessageId");
            String status = stringValue(result, "status");
            boolean sent = result.has("sent") && result.get("sent").isJsonPrimitive()
                    && result.get("sent").getAsBoolean();
            if (id != null) Platform.runLater(() -> {
                sendStates.put(id, sent ? "Sent" : "Failed: " + (status == null ? "Server rejected message" : status));
                renderConversation();
            });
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
                addMessage(file.sender(), ChatEntry.file(file.sender(), false,
                        new FileAttachment(file.fileName(), file.data().length, null, file.data())));
                updatePreview(file.sender(), "File: " + file.fileName());
                connectionStatus.setText("File received from " + file.sender());
            });
        } else if (packet.getType() == PacketType.ERROR) {
            String error = readErrorMessage(packet);
            Platform.runLater(() -> {
                pendingGroup = null;
                if (pendingMeetingGroup != null) {
                    pendingMeetingGroup = null;
                    updateMeetingButtons();
                }
                if (activeMeetingView != null && activeMeetingView.isJoining()) {
                    activeMeetingView.joinFailed(error);
                }
                connectionStatus.setText("Network error: " + error);
            });
        }
    }

    private void addGroupMessage(JsonObject body) {
        String groupId = stringValue(body, "groupId");
        String id = stringValue(body, "messageId");
        String from = stringValue(body, "from");
        String content = stringValue(body, "content");
        if (groupId == null || id == null || from == null || content == null) return;
        java.time.Instant time;
        try {
            time = java.time.Instant.parse(stringValue(body, "timestamp"));
        } catch (RuntimeException e) {
            time = java.time.Instant.EPOCH;
        }
        groupMessages.computeIfAbsent(groupId, ignored -> new LinkedHashMap<>())
                .putIfAbsent(id, new GroupEntry(time, new ChatEntry(from, content, from.equals(username), null, time)));
        if (groupId.equals(selectedGroupId)) renderConversation();
    }

    private void addMessage(String peer, ChatEntry entry) {
        conversations.computeIfAbsent(peer, ignored -> new ArrayList<>()).add(entry);
        if (recentChats.add(peer)) refreshContactList();
        if (peer.equals(selectedUser)) renderConversation();
    }

    private void renderConversation() {
        messagesBox.getChildren().clear();
        if (selectedUser == null && selectedGroupId == null) {
            Label title = new Label("Your messages");
            title.getStyleClass().add("empty-title");
            Label hint = new Label("Open Online users to choose someone to chat with.");
            hint.getStyleClass().add("muted-text");
            hint.setWrapText(true);
            VBox empty = new VBox(8, title, hint);
            empty.getStyleClass().add("empty-card");
            empty.setMaxWidth(360);
            HBox centered = new HBox(empty);
            centered.setAlignment(Pos.CENTER);
            messagesBox.getChildren().add(centered);
            return;
        }
        Iterable<ChatEntry> entries = selectedGroupId == null
                ? conversations.getOrDefault(selectedUser, List.of())
                : groupMessages.getOrDefault(selectedGroupId, new LinkedHashMap<>()).values().stream()
                        .sorted(java.util.Comparator.comparing(GroupEntry::time))
                        .map(GroupEntry::entry).toList();
        for (ChatEntry entry : entries) {
            VBox bubble = new VBox(4);
            bubble.getStyleClass().addAll("message-bubble", entry.outgoing() ? "outgoing-bubble" : "incoming-bubble");
            bubble.setMaxWidth(550);
            if (!entry.outgoing() && selectedGroupId != null) {
                Label sender = new Label(entry.sender());
                sender.getStyleClass().add("row-title");
                bubble.getChildren().add(sender);
            }
            if (entry.attachment() != null) {
                bubble.getChildren().add(fileCard(entry.attachment(), entry.outgoing()));
            } else {
                Label message = new Label(entry.content());
                message.setWrapText(true);
                message.setMaxWidth(520);
                message.getStyleClass().add("bubble-text");
                bubble.getChildren().add(message);
            }
            String time = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .withZone(java.time.ZoneId.systemDefault()).format(entry.time());
            String state = entry.id() == null ? null : sendStates.get(entry.id());
            Label status = new Label(state == null ? time : time + "  " + state);
            status.setWrapText(true);
            status.getStyleClass().add("bubble-status");
            bubble.getChildren().add(status);
            HBox row = new HBox(bubble);
            row.setAlignment(entry.outgoing() ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
            messagesBox.getChildren().add(row);
        }
        Platform.runLater(() -> messagesScroll.setVvalue(1.0));
    }

    private VBox fileCard(FileAttachment file, boolean outgoing) {
        Color ink = Color.web(outgoing ? "#ffffff" : "#1c2340");
        SVGPath icon = new SVGPath();
        icon.setContent("M5 2h9l5 5v15H5z M14 2v6h5 M8 12h8 M8 16h8");
        icon.setFill(Color.TRANSPARENT);
        icon.setStroke(ink);
        icon.setStrokeWidth(1.8);
        Label name = new Label(file.name());
        name.setStyle("-fx-text-fill: " + (outgoing ? "white" : "#1c2340") + "; -fx-font-weight: bold;");
        name.setWrapText(true);
        name.setMaxWidth(320);
        Label size = new Label(formatFileSize(file.size()));
        size.setStyle("-fx-text-fill: " + (outgoing ? "white" : "#666f8c") + "; -fx-font-size: 11px;");
        HBox heading = new HBox(10, icon, new VBox(2, name, size));
        heading.setAlignment(Pos.CENTER_LEFT);
        heading.setCursor(javafx.scene.Cursor.HAND);
        heading.setOnMouseClicked(event -> {
            if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY) openAttachment(file);
        });
        Button open = new Button("Open");
        Button save = new Button("Save as");
        for (Button button : List.of(open, save)) {
            button.setStyle("-fx-background-color: transparent; -fx-border-color: "
                    + (outgoing ? "#b8c2ff" : "#dce0ec") + "; -fx-border-radius: 6;"
                    + " -fx-text-fill: " + (outgoing ? "white" : "#1c2340") + "; -fx-padding: 4 9;");
        }
        open.setOnAction(event -> openAttachment(file));
        save.setOnAction(event -> saveAttachment(file));
        HBox buttons = new HBox(6, open, save);
        VBox card = new VBox(7, heading, buttons);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(9));
        card.setStyle("-fx-border-color: " + (outgoing ? "#b8c2ff" : "#dce0ec")
                + "; -fx-border-style: dashed; -fx-border-radius: 8; -fx-background-radius: 8;");
        return card;
    }

    private void openAttachment(FileAttachment file) {
        if (file.data() != null && isExecutableName(file.name())) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "This attachment may run code. Open it only if you trust its sender?",
                    ButtonType.CANCEL, ButtonType.OK);
            confirm.setTitle("Open attachment");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        }
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                if (!java.awt.Desktop.isDesktopSupported()
                        || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                    throw new IOException("Opening files is unavailable. Use Save as instead.");
                }
                Path path = file.source();
                if (file.data() != null) {
                    Path directory = java.nio.file.Files.createTempDirectory("whatsapp-attachment-");
                    directory.toFile().deleteOnExit();
                    path = directory.resolve(safeFileName(file.name()));
                    java.nio.file.Files.write(path, file.data());
                    path.toFile().deleteOnExit();
                }
                if (path == null || !java.nio.file.Files.isRegularFile(path)) {
                    throw new IOException("The original file is no longer available.");
                }
                java.awt.Desktop.getDesktop().open(path.toFile());
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> attachmentError("Could not open file", e));
            }
        });
    }

    private void saveAttachment(FileAttachment file) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save attachment as");
        chooser.setInitialFileName(safeFileName(file.name()));
        java.io.File destination = chooser.showSaveDialog(getScene().getWindow());
        if (destination == null) return;
        Path target = destination.toPath();
        if (java.nio.file.Files.exists(target)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Replace the existing file?", ButtonType.CANCEL, ButtonType.OK);
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        }
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                if (file.data() != null) java.nio.file.Files.write(target, file.data());
                else if (file.source() != null) java.nio.file.Files.copy(file.source(), target,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                else throw new IOException("File contents are unavailable.");
                Platform.runLater(() -> connectionStatus.setText("Saved " + target.getFileName()));
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> attachmentError("Could not save file", e));
            }
        });
    }

    private void attachmentError(String title, Exception error) {
        connectionStatus.setText(title + ": " + readableMessage(error));
        Alert alert = new Alert(Alert.AlertType.ERROR, readableMessage(error), ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private static String safeFileName(String name) {
        StringBuilder safe = new StringBuilder();
        for (char c : name.toCharArray()) {
            safe.append(c < 32 || "/\\:*?\"<>|".indexOf(c) >= 0 ? '_' : c);
        }
        String result = safe.toString().trim();
        while (result.endsWith(".")) result = result.substring(0, result.length() - 1);
        if (result.isEmpty()) return "attachment";
        if (result.matches("(?i)^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?$")) return "_" + result;
        return result;
    }

    private static boolean isExecutableName(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return List.of(".exe", ".bat", ".cmd", ".ps1", ".msi", ".jar", ".com", ".scr", ".vbs", ".js", ".lnk", ".url")
                .stream().anyMatch(lower::endsWith);
    }

    private static String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private void updatePreview(String user, String text) {
        previews.computeIfAbsent(user, ignored -> new Label()).setText(text);
    }

    private void logout() {
        if (client != null) {
            client.removePacketListener(packetListener);
            client.removeDisconnectListener(disconnectListener);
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
        stage.getScene().getStylesheets().add(getClass().getResource("/css/login.css").toExternalForm());
        stage.setResizable(false);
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
                long size = java.nio.file.Files.size(filePath);
                client.sendFile(filePath, recipient);
                Platform.runLater(() -> {
                    addMessage(recipient, ChatEntry.file(username, true,
                            new FileAttachment(fileName, size, filePath.toAbsolutePath(), null)));
                    updatePreview(recipient, "You sent " + fileName);
                    connectionStatus.setText("File sent to " + recipient);
                });
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> connectionStatus.setText(
                        "File was not sent: " + readableMessage(e)));
            }
        });
    }

    private void createGroup() {
        if (client == null || pendingGroup != null) return;
        PrototypePanel panel = new PrototypePanel(getScene().getWindow(), "New group");
        TextField name = new TextField();
        name.setPromptText("Group name");
        name.setStyle("-fx-background-color: white; -fx-background-radius: 8; -fx-border-color: #dce0ec;"
                + " -fx-border-radius: 8; -fx-padding: 10 12; -fx-text-fill: #1c2340;");
        VBox choices = new VBox(10);
        List<CheckBox> boxes = new ArrayList<>();
        for (String user : onlineUsers.stream().sorted().toList()) {
            CheckBox box = new CheckBox(user);
            boxes.add(box);
            choices.getChildren().add(box);
        }
        if (boxes.isEmpty()) {
            Label hint = new Label("No friends are online. Ask them to log in first.");
            hint.setWrapText(true);
            choices.getChildren().add(hint);
        }
        ScrollPane scroll = new ScrollPane(choices);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(Math.min(160, Math.max(65, boxes.size() * 32)));
        Label error = new Label();
        error.setStyle("-fx-text-fill: #c5394a; -fx-font-size: 12px;");
        error.setWrapText(true);
        panel.body.getChildren().addAll(name, new Label("Select members"), scroll, error);
        Button cancel = PrototypePanel.action("Cancel", "secondary");
        Button create = PrototypePanel.action("Create group", "primary");
        GroupCreation[] result = new GroupCreation[1];
        cancel.setOnAction(event -> panel.close());
        create.setOnAction(event -> {
            String groupName = name.getText().trim();
            List<String> members = boxes.stream().filter(CheckBox::isSelected).map(CheckBox::getText).toList();
            if (groupName.isEmpty() || groupName.length() > 100 || members.isEmpty()) {
                error.setText("Enter a name of up to 100 characters and select at least one member.");
                return;
            }
            result[0] = new GroupCreation(groupName, members);
            panel.close();
        });
        panel.footer.getChildren().addAll(cancel, create);
        panel.show();
        if (result[0] != null) submitGroupCreation(result[0]);
    }

    private void submitGroupCreation(GroupCreation creation) {
        pendingGroup = creation;
        connectionStatus.setText("Creating group...");
        networkExecutor.execute(() -> {
            try {
                client.createGroup(creation.name());
            } catch (RuntimeException e) {
                Platform.runLater(() -> {
                    if (pendingGroup == creation) pendingGroup = null;
                    connectionStatus.setText("Could not create group: " + readableMessage(e));
                });
            }
        });
        networkExecutor.schedule(() -> Platform.runLater(() -> {
            if (pendingGroup == creation) {
                pendingGroup = null;
                connectionStatus.setText("Group creation timed out. Refresh the chat list before trying again.");
            }
        }), 20, java.util.concurrent.TimeUnit.SECONDS);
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
        if (activeMeetingView != null) {
            networkExecutor.execute(() -> {
                try { client.rejectCall(callId); } catch (RuntimeException ignored) { }
            });
            connectionStatus.setText("Call from " + caller + " declined while in a meeting.");
            return;
        }
        if (activeCallView != null) {
            if (activeCallView.isCallEnded()) {
                pendingIncomingCall = new IncomingCall(caller, callId, mediaType);
                activeCallView.returnIfEnded();
            }
            return;
        }
        showCallView(new CallView(client, username, caller, mediaType,
                callId, this::returnToChat));
    }

    private void showMeetingInvite(JsonObject meeting) {
        String id = stringValue(meeting, "meetingId");
        if (id == null) return;
        if (activeMeetingView != null && id.equals(activeMeetingView.meetingId())) return;
        if (activeMeetingView != null || activeCallView != null) {
            networkExecutor.execute(() -> {
                try { client.rejectMeeting(id); } catch (RuntimeException ignored) { }
            });
            connectionStatus.setText("Meeting invitation received while busy.");
            return;
        }
        showMeetingView(meeting);
    }

    private void showMeetingView(JsonObject meeting) {
        String id = stringValue(meeting, "meetingId");
        String groupId = stringValue(meeting, "groupId");
        String host = stringValue(meeting, "host");
        String type = stringValue(meeting, "mediaType");
        if (id == null || getScene() == null || getScene().getWindow() == null) return;
        GroupInfo group = groups.get(groupId);
        LinkedHashSet<String> names = new LinkedHashSet<>(stringList(meeting, "participants"));
        names.addAll(stringList(meeting, "invited"));
        MeetingView view = new MeetingView(client, username, id, group == null ? "Group meeting" : group.name(),
                host, type, List.copyOf(names), this::returnToChat);
        activeMeetingView = view;
        Stage stage = (Stage) getScene().getWindow();
        chatStage = stage;
        chatScene = stage.getScene();
        previousCloseHandler = stage.getOnCloseRequest();
        var originalCloseHandler = previousCloseHandler;
        stage.setOnCloseRequest(event -> {
            view.closeForWindow();
            if (originalCloseHandler != null) originalCloseHandler.handle(event);
        });
        stage.setScene(new Scene(view, 900, 620));
        stage.setTitle("WhatsAppV1 - Meeting");
        stage.centerOnScreen();
    }

    private static List<String> stringList(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonArray()) return List.of();
        List<String> result = new ArrayList<>();
        for (JsonElement element : object.getAsJsonArray(key)) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                result.add(element.getAsString());
            }
        }
        return List.copyOf(result);
    }

    private void showCallView(CallView callView) {
        activeCallView = callView;
        callView.setOnSwitchCall((peer, type) ->
                showCallView(new CallView(client, username, peer, type, null, this::returnToChat)));
        Stage stage = (Stage) getScene().getWindow();
        chatStage = stage;
        chatScene = stage.getScene();
        stage.setScene(new Scene(callView, callView.isVideoCall() ? 1000 : 760, callView.isVideoCall() ? 650 : 600));
        stage.setTitle("WhatsAppV1 - Call");
        stage.centerOnScreen();
    }

    private void returnToChat() {
        boolean wasMeeting = activeMeetingView != null;
        activeCallView = null;
        activeMeetingView = null;
        Stage stage = chatStage;
        if (stage == null) return;
        Scene previousScene = chatScene;
        if (wasMeeting) {
            stage.setOnCloseRequest(previousCloseHandler);
            previousCloseHandler = null;
        }
        chatStage = null;
        chatScene = null;
        if (previousScene != null) stage.setScene(previousScene);
        stage.setTitle("WhatsAppV1 - " + username);
        stage.centerOnScreen();
        if (pendingIncomingCall != null) {
            IncomingCall incoming = pendingIncomingCall;
            pendingIncomingCall = null;
            Platform.runLater(() -> showIncomingCall(incoming.caller(), incoming.id(), incoming.type()));
        }
    }

    private static ReceivedFile readReceivedFile(Packet packet) {
        try (DataInputStream input = new DataInputStream(
                new ByteArrayInputStream(packet.getPayload()))) {
            String sender = readString(input);
            String recipient = readString(input);
            String fileName = readString(input);
            int fileLength = input.readInt();
            if (fileLength < 0 || fileLength != input.available()) return null;
            byte[] data = input.readNBytes(fileLength);
            return new ReceivedFile(sender, recipient, fileName, data);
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

    private record GroupCreation(String name, List<String> members) { }
    private record IncomingCall(String caller, String id, String type) { }
    private record GroupInfo(String id, String name, String owner, List<String> memberNames) { }
    private record GroupEntry(java.time.Instant time, ChatEntry entry) { }
    private record ChatEntry(String sender, String content, boolean outgoing, String id, java.time.Instant time,
                             FileAttachment attachment) {
        ChatEntry(String sender, String content, boolean outgoing, String id, java.time.Instant time) {
            this(sender, content, outgoing, id, time, null);
        }
        ChatEntry(String sender, String content, boolean outgoing, String id) {
            this(sender, content, outgoing, id, java.time.Instant.now(), null);
        }
        ChatEntry(String sender, String content, boolean outgoing) {
            this(sender, content, outgoing, null, java.time.Instant.now(), null);
        }
        static ChatEntry file(String sender, boolean outgoing, FileAttachment file) {
            return new ChatEntry(sender, "", outgoing, null, java.time.Instant.now(), file);
        }
    }
    private record FileAttachment(String name, long size, Path source, byte[] data) { }
    private record ReceivedFile(String sender, String recipient, String fileName, byte[] data) { }
}
