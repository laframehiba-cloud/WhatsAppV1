
package medias;

import nu.pattern.OpenCV;

import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.videoio.Videoio;

public class VideoCapture {

    private org.opencv.videoio.VideoCapture camera;
    private volatile boolean capturing;

    // Démarrer la caméra
    public synchronized void startCapture() {

        if (capturing) {
            return;
        }

        try {
            // Charger OpenCV
            OpenCV.loadLocally();

            // Ouvrir la caméra par défaut
            camera = new org.opencv.videoio.VideoCapture(0);

            if (!camera.isOpened()) {
                camera.release();
                camera = null;

                throw new RuntimeException(
                        "Impossible d'ouvrir la caméra."
                );
            }

            // Définir le format de l'image
            camera.set(Videoio.CAP_PROP_FRAME_WIDTH, 640);
            camera.set(Videoio.CAP_PROP_FRAME_HEIGHT, 480);

            capturing = true;

            System.out.println("Caméra démarrée.");

        } catch (Exception e) {

            stopCapture();

            throw new RuntimeException(
                    "Erreur lors du démarrage de la caméra : "
                            + e.getMessage(), e
            );
        }
    }

    // Capturer une image
    public synchronized byte[] captureFrame() {

        if (!capturing || camera == null || !camera.isOpened()) {
            return new byte[0];
        }

        Mat frame = new Mat();
        MatOfByte buffer = new MatOfByte();

        try {
            // Lire une image depuis la caméra
            if (!camera.read(frame) || frame.empty()) {
                return new byte[0];
            }

            // Convertir l'image en JPEG
            boolean success = Imgcodecs.imencode(
                    ".jpg",
                    frame,
                    buffer
            );

            if (!success) {
                return new byte[0];
            }

            return buffer.toArray();

        } finally {
            frame.release();
            buffer.release();
        }
    }

    // Arrêter la caméra
    public synchronized void stopCapture() {

        capturing = false;

        if (camera != null) {
            camera.release();
            camera = null;
        }

        System.out.println("Caméra arrêtée.");
    }

    // Vérifier si la caméra fonctionne
    public synchronized boolean isCapturing() {
        return capturing;
    }
}
