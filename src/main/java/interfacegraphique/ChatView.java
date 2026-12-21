
package interfacegraphique;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;

public class ChatView extends BorderPane {

    private VBox conversationsList;
    private VBox messagesBox;
    private TextField messageField;

    private Label contactName;
    private Label contactStatus;
    private Label headerInitials;

    public ChatView() {

        // LEFT SIDEBAR
        VBox sidebar = new VBox(15);
        sidebar.setPadding(new Insets(20));
        sidebar.setPrefWidth(290);
        sidebar.setStyle("-fx-background-color: #f7f9f8;");

        Label appTitle = new Label("WhatsAppV1");
        appTitle.setStyle(
                "-fx-font-size: 25px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-text-fill: #128C7E;"
        );

        TextField searchField = new TextField();
        searchField.setPromptText("Search conversations...");

        Label conversationTitle = new Label("Messages");
        conversationTitle.setStyle(
                "-fx-font-size: 18px; -fx-font-weight: bold;"
        );

        conversationsList = new VBox(12);

        ScrollPane contactsScroll = new ScrollPane(conversationsList);
        contactsScroll.setFitToWidth(true);
        contactsScroll.setStyle("-fx-background-color: transparent;");
        VBox.setVgrow(contactsScroll, Priority.ALWAYS);

        Button logoutButton = new Button("Logout");
        logoutButton.setMaxWidth(Double.MAX_VALUE);

        logoutButton.setOnAction(event -> {
            Stage stage = (Stage) getScene().getWindow();
            stage.setScene(new Scene(new LoginView(), 500, 450));
            stage.setTitle("WhatsAppV1 - Login");
        });

        sidebar.getChildren().addAll(
                appTitle, searchField, conversationTitle,
                contactsScroll, logoutButton
        );

        // SAMPLE CONVERSATIONS
        addConversation("Hiba", "Hey! How are you?", "00:45", "H", true);
        addConversation("Sara", "See you tomorrow!", "Yesterday", "S", false);
        addConversation("Youssef", "Send me the file.", "Yesterday", "Y", true);
        addConversation("Amal", "Thank you ❤️", "Monday", "A", false);
        addConversation("Adam", "Let's talk later.", "Sunday", "A", false);

        searchField.textProperty().addListener((obs, oldValue, newValue) -> {
            String search = newValue.toLowerCase();

            for (var node : conversationsList.getChildren()) {
                if (node instanceof HBox row) {
                    String name = (String) row.getUserData();
                    row.setVisible(name.toLowerCase().contains(search));
                    row.setManaged(row.isVisible());
                }
            }
        });

        // CHAT HEADER
        Circle avatarCircle = new Circle(23, Color.web("#128C7E"));
        headerInitials = new Label("H");
        headerInitials.setStyle(
                "-fx-text-fill: white; -fx-font-weight: bold;"
        );

        StackPane avatar = new StackPane(avatarCircle, headerInitials);

        contactName = new Label("Hiba");
        contactName.setStyle(
                "-fx-font-size: 18px; -fx-font-weight: bold;"
        );

        contactStatus = new Label("Online");
        contactStatus.setStyle("-fx-text-fill: #128C7E;");

        VBox contactInfo = new VBox(4, contactName, contactStatus);
        HBox profile = new HBox(12, avatar, contactInfo);
        profile.setAlignment(Pos.CENTER_LEFT);

        Button phoneButton = new Button("☎");
        phoneButton.setTooltip(new Tooltip("Voice call"));

        Button videoButton = new Button("▣");
        videoButton.setTooltip(new Tooltip("Video call"));

        Button callButton = new Button("Start Call");
        callButton.setOnAction(event -> openCall());

        phoneButton.setOnAction(event -> openCall());
        videoButton.setOnAction(event -> openCall());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(
                15, profile, spacer, phoneButton, videoButton, callButton
        );
        header.setPadding(new Insets(15));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color: white;");

        // MESSAGES AREA
        messagesBox = new VBox(12);
        messagesBox.setPadding(new Insets(20));

        ScrollPane messagesScroll = new ScrollPane(messagesBox);
        messagesScroll.setFitToWidth(true);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        // MESSAGE INPUT
        Button attachmentButton = new Button("+");
        attachmentButton.setTooltip(new Tooltip("Attach a file"));

        Button emojiButton = new Button("☺");
        emojiButton.setTooltip(new Tooltip("Emoji"));

        messageField = new TextField();
        messageField.setPromptText("Type a message...");
        HBox.setHgrow(messageField, Priority.ALWAYS);

        Button sendButton = new Button("Send");
        sendButton.setStyle(
                "-fx-background-color: #128C7E; -fx-text-fill: white;"
        );

        sendButton.setOnAction(event -> sendMessage());
        messageField.setOnAction(event -> sendMessage());

        HBox inputArea = new HBox(
                10, attachmentButton, emojiButton, messageField, sendButton
        );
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

    private void addConversation(
            String name, String preview, String time,
            String initials, boolean online) {

        Circle circle = new Circle(23, Color.web("#128C7E"));
        Label initialLabel = new Label(initials);
        initialLabel.setStyle(
                "-fx-text-fill: white; -fx-font-weight: bold;"
        );

        StackPane avatar = new StackPane(circle, initialLabel);

        Label nameLabel = new Label(name);
        nameLabel.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");

        Label previewLabel = new Label(preview);
        previewLabel.setStyle("-fx-text-fill: #777777;");

        Label timeLabel = new Label(time);
        timeLabel.setStyle("-fx-font-size: 10px; -fx-text-fill: #777777;");

        VBox details = new VBox(5, nameLabel, previewLabel);
        HBox.setHgrow(details, Priority.ALWAYS);

        VBox timeBox = new VBox(timeLabel);
        timeBox.setAlignment(Pos.TOP_RIGHT);

        HBox row = new HBox(10, avatar, details, timeBox);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10));
        row.setUserData(name);
        row.setStyle(
                "-fx-background-color: white;" +
                        "-fx-background-radius: 12;"
        );

        row.setOnMouseClicked(event -> {
            contactName.setText(name);
            headerInitials.setText(initials);
            contactStatus.setText(online ? "Online" : "Offline");
            contactStatus.setStyle(
                    online ? "-fx-text-fill: #128C7E;"
                            : "-fx-text-fill: #888888;"
            );
            messagesBox.getChildren().clear();
        });

        conversationsList.getChildren().add(row);
    }

    private void sendMessage() {
        String content = messageField.getText().trim();

        if (content.isEmpty()) return;

        Label message = new Label(content);
        message.setPadding(new Insets(10));
        message.setStyle(
                "-fx-background-color: #dcf8c6;" +
                        "-fx-background-radius: 12;"
        );

        HBox messageRow = new HBox(message);
        messageRow.setAlignment(Pos.CENTER_RIGHT);

        messagesBox.getChildren().add(messageRow);
        messageField.clear();
    }

    private void openCall() {
        Stage stage = (Stage) getScene().getWindow();
        stage.setScene(new Scene(
                new CallView(contactName.getText()), 500, 450
        ));
        stage.setTitle("WhatsAppV1 - Call");
    }
}
