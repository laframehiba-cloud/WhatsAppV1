
package medias;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.ByteArrayInputStream;

public class VideoPlayer {

    private ImageView imageView;

    public VideoPlayer() {
        imageView = new ImageView();

        imageView.setFitWidth(400);
        imageView.setFitHeight(300);
        imageView.setPreserveRatio(true);
    }

    // Afficher une image JavaFX
    public void display(Image frame) {
        imageView.setImage(frame);
    }

    // Afficher une image reçue sous forme de bytes
    public void display(byte[] frameData) {
        if (frameData == null || frameData.length == 0) {
            return;
        }

        Image frame = new Image(
                new ByteArrayInputStream(frameData)
        );

        imageView.setImage(frame);
    }

    // Arrêter l'affichage
    public void stop() {
        imageView.setImage(null);
    }

    // Récupérer ImageView pour l'interface graphique
    public ImageView getImageView() {
        return imageView;
    }
}
