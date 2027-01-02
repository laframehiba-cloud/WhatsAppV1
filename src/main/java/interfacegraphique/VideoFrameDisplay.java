package interfacegraphique;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.ByteArrayInputStream;

/** Updates an image directly on the JavaFX thread so a queued frame cannot undo a camera-off clear. */
final class VideoFrameDisplay {
    private VideoFrameDisplay() { }

    static void show(ImageView view, byte[] jpeg) {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("Video frames must be displayed on the JavaFX thread.");
        }
        if (jpeg == null || jpeg.length == 0) return;
        Image frame = new Image(new ByteArrayInputStream(jpeg));
        if (!frame.isError() && frame.getWidth() > 0) view.setImage(frame);
    }
}
