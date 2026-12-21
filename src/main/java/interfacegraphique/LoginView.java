
package interfacegraphique;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class LoginView extends VBox {

    public LoginView() {

        // Application title
        Label title = new Label("WhatsAppV1");
        title.setStyle("-fx-font-size: 30px; -fx-font-weight: bold;");

        Label subtitle = new Label("Welcome back! Connect to your account.");

        // Username field
        TextField usernameField = new TextField();
        usernameField.setPromptText("Username");

        // Password field
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Password");

        // Login button
        Button loginButton = new Button("Login");
        loginButton.setMaxWidth(Double.MAX_VALUE);

        // Message displayed after clicking
        Label messageLabel = new Label();

        loginButton.setOnAction(event -> {

            String username = usernameField.getText().trim();
            String password = passwordField.getText();

            if (username.isEmpty() || password.isEmpty()) {
                messageLabel.setText("Please fill in all fields.");
            } else {

                ChatView chatView = new ChatView();

                Stage stage = (Stage) getScene().getWindow();

                stage.setScene(new javafx.scene.Scene(chatView, 900, 600));
                stage.setTitle("WhatsAppV1 - " + username);
                stage.centerOnScreen();
            }
        });

        // Layout configuration
        setAlignment(Pos.CENTER);
        setPadding(new Insets(40));
        setSpacing(15);
        setMaxWidth(350);

        getChildren().addAll(
                title,
                subtitle,
                usernameField,
                passwordField,
                loginButton,
                messageLabel
        );
    }
}
