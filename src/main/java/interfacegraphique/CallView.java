
package interfacegraphique;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class CallView extends VBox {

    private Label statusLabel;
    private Button startButton;
    private Button endButton;
    private final Runnable returnToChat;

    public CallView(String contactName) {
        this(contactName, null);
    }

    public CallView(String contactName, Runnable returnToChat) {
        this.returnToChat = returnToChat;

        Label title = new Label("WhatsAppV1 Call");
        title.setStyle("-fx-font-size: 26px; -fx-font-weight: bold;");

        Label contactLabel = new Label("Calling: " + contactName);
        contactLabel.setStyle("-fx-font-size: 20px;");

        statusLabel = new Label("Call not started");

        startButton = new Button("Start Call");
        endButton = new Button("End Call");

        Button microphoneButton = new Button("Microphone");
        Button cameraButton = new Button("Camera");

        startButton.setOnAction(event -> {
            statusLabel.setText("Calling " + contactName + "...");
            startButton.setDisable(true);
        });

        endButton.setOnAction(event -> {
            statusLabel.setText("Call ended.");
            startButton.setDisable(false);
        });

        microphoneButton.setOnAction(event ->
                statusLabel.setText("Microphone control is not connected yet.")
        );

        cameraButton.setOnAction(event ->
                statusLabel.setText("Camera control is not connected yet.")
        );
        Button backButton = new Button("Back to Chat");

        backButton.setOnAction(event -> {
            if (this.returnToChat != null) {
                this.returnToChat.run();
            } else {
                ChatView chatView = new ChatView();
                Stage stage = (Stage) getScene().getWindow();
                stage.setScene(new Scene(chatView, 900, 600));
                stage.setTitle("WhatsAppV1 - Chat");
            }
        });

        setAlignment(Pos.CENTER);
        setPadding(new Insets(30));
        setSpacing(20);

        getChildren().addAll(
                title,
                contactLabel,
                statusLabel,
                startButton,
                endButton,
                microphoneButton,
                cameraButton,
                backButton
        );

        setPrefSize(500, 450);
    }
}
