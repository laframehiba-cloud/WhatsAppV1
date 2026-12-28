package interfacegraphique;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

/** Rounded, modal panel using the prototype's white card and blue actions. */
final class PrototypePanel {
    private final Stage stage = new Stage(StageStyle.TRANSPARENT);
    final VBox body = new VBox(10);
    final HBox footer = new HBox(8);

    PrototypePanel(Window owner, String title) {
        if (owner != null) stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        Label heading = new Label(title);
        heading.setStyle("-fx-text-fill: #1c2340; -fx-font-size: 20px; -fx-font-weight: bold;");
        VBox card = new VBox(12, heading, body, footer);
        card.setPrefWidth(380);
        card.setPadding(new Insets(20));
        card.setStyle("-fx-background-color: white; -fx-background-radius: 14;"
                + " -fx-effect: dropshadow(gaussian, rgba(28,35,64,0.3), 18, 0, 0, 4);");
        footer.setAlignment(Pos.CENTER_RIGHT);
        StackPane frame = new StackPane(card);
        frame.setPadding(new Insets(16));
        frame.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(frame);
        scene.setFill(Color.TRANSPARENT);
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) close();
        });
        stage.setScene(scene);
        stage.setTitle(title);
    }

    static Button action(String text, String kind) {
        Button button = new Button(text);
        String background = switch (kind) {
            case "primary" -> "#3f55d4";
            case "danger" -> "#c5394a";
            default -> "#ffffff";
        };
        String foreground = "primary".equals(kind) || "danger".equals(kind) ? "white" : "#1c2340";
        button.setStyle("-fx-background-color: " + background + "; -fx-text-fill: " + foreground
                + "; -fx-background-radius: 8; -fx-border-color: #dce0ec; -fx-border-radius: 8;"
                + " -fx-padding: 8 13; -fx-cursor: hand;");
        return button;
    }

    void show() { stage.showAndWait(); }
    void close() { stage.close(); }
}
