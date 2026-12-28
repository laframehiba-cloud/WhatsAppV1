
package com.onetech;

import interfacegraphique.LoginView;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application {

    @Override
    public void start(Stage stage) {

        LoginView loginView = new LoginView();

        Scene scene = new Scene(loginView, 560, 620);

        // Apply the login CSS stylesheet
        scene.getStylesheets().add(
                getClass().getResource("/css/login.css").toExternalForm()
        );

        stage.setTitle("WhatsAppV1 - Login");
        stage.setScene(scene);
        stage.setMinWidth(520);
        stage.setMinHeight(580);
        stage.centerOnScreen();
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
