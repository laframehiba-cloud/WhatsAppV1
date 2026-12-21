
package medias;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.ByteArrayInputStream;

public class VideoPlayer {

    private final ImageView imageView;

    public VideoPlayer() {

        imageView = new ImageView();

        imageView.setFitWidth(400);
        imageView.setFitHeight(300);
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
    }

    // Afficher une image JavaFX
    public void display(Image frame) {

        if (frame == null) {
            return;
        }

        Platform.runLater(() -> imageView.setImage(frame));
    }

    // Afficher une image reçue sous forme de bytes
    public void display(byte[] frameData) {

        if (frameData == null || frameData.length == 0) {
            return;
        }

        Image frame = new Image(
                new ByteArrayInputStream(frameData),
                0,
                0,
                true,
                true
        );

        if (frame.isError() || frame.getWidth() == 0) {
            System.out.println("Impossible de charger l'image reçue.");
            return;
        }

        display(frame);
    }

    // Arrêter l'affichage
    public void stop() {

        Platform.runLater(() -> imageView.setImage(null));
    }

    // Récupérer ImageView pour l'interface graphique
    public ImageView getImageView() {
        return imageView;
    }
}
