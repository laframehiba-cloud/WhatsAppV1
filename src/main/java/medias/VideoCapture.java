
package medias;

import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.imgcodecs.Imgcodecs;

public class VideoCapture {

    private org.opencv.videoio.VideoCapture camera;
    private boolean capturing;

    public void startCapture() {
        System.loadLibrary(org.opencv.core.Core.NATIVE_LIBRARY_NAME);

        camera = new org.opencv.videoio.VideoCapture(0);

        if (!camera.isOpened()) {
            throw new RuntimeException("Impossible d'ouvrir la caméra");
        }

        capturing = true;
    }

    public byte[] captureFrame() {
        if (!capturing || camera == null) {
            return new byte[0];
        }

        Mat frame = new Mat();

        if (!camera.read(frame)) {
            frame.release();
            return new byte[0];
        }

        MatOfByte buffer = new MatOfByte();

        Imgcodecs.imencode(".jpg", frame, buffer);

        byte[] imageData = buffer.toArray();

        frame.release();
        buffer.release();

        return imageData;
    }

    public void stopCapture() {
        capturing = false;

        if (camera != null) {
            camera.release();
            camera = null;
        }
    }
}
