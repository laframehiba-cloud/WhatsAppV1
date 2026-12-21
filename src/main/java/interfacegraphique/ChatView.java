package interfacegraphique;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ChatView extends BorderPane {

    private ListView<String> usersList;
    private VBox messagesBox;
    private TextField messageField;

    public ChatView() {

        // LEFT SIDEBAR: Connected users
        Label usersTitle = new Label("Contacts");
        usersTitle.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        usersList = new ListView<>();
        usersList.setPlaceholder(new Label("No users connected"));

        VBox sidebar = new VBox(15, usersTitle, usersList);
        sidebar.setPadding(new Insets(15));
        sidebar.setPrefWidth(220);
        sidebar.setStyle("-fx-background-color: #f0f0f0;");

        // TOP: Conversation header
        Label conversationTitle = new Label("WhatsAppV1");
        conversationTitle.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");

        Label statusLabel = new Label("Select a contact to start chatting");
        Button callButton = new Button("Start Call");
        Button logoutButton = new Button("Logout");

        callButton.setOnAction(event -> {
            CallView callView = new CallView("Hiba");

            Stage stage = (Stage) getScene().getWindow();

            stage.setScene(new Scene(callView, 500, 450));
            stage.setTitle("WhatsAppV1 - Call");
        });
        logoutButton.setOnAction(event -> {
            LoginView loginView = new LoginView();

            Stage stage = (Stage) getScene().getWindow();

            stage.setScene(new Scene(loginView, 500, 450));
            stage.setTitle("WhatsAppV1 - Login");
        });

        VBox titleArea = new VBox(5, conversationTitle, statusLabel);

        HBox header = new HBox(15, titleArea, callButton, logoutButton);
        header.setPadding(new Insets(15));
        header.setAlignment(Pos.CENTER_LEFT);

        HBox.setHgrow(titleArea, Priority.ALWAYS);
        header.setPadding(new Insets(15));
        header.setStyle("-fx-background-color: #ffffff;");

        // CENTER: Messages area
        messagesBox = new VBox(10);
        messagesBox.setPadding(new Insets(15));

        ScrollPane scrollPane = new ScrollPane(messagesBox);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: white;");

        // BOTTOM: Message input and Send button
        messageField = new TextField();
        messageField.setPromptText("Type a message...");

        Button sendButton = new Button("Send");

        HBox inputArea = new HBox(10, messageField, sendButton);
        inputArea.setPadding(new Insets(15));
        inputArea.setAlignment(Pos.CENTER);
        HBox.setHgrow(messageField, Priority.ALWAYS);

        // Send message (local preview for now)
        sendButton.setOnAction(event -> sendMessage());
        messageField.setOnAction(event -> sendMessage());

        VBox chatArea = new VBox(header, scrollPane, inputArea);
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        // Main layout
        setLeft(sidebar);
        setCenter(chatArea);
        setPrefSize(900, 600);
    }

    private void sendMessage() {

        String content = messageField.getText().trim();

        if (content.isEmpty()) {
            return;
        }

        Label messageLabel = new Label("You: " + content);
        messageLabel.setPadding(new Insets(10));
        messageLabel.setStyle(
                "-fx-background-color: #dcf8c6;" +
                        "-fx-background-radius: 10;"
        );

        messagesBox.getChildren().add(messageLabel);

        messageField.clear();
    }
}