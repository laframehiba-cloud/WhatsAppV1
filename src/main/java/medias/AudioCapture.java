
package medias;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;

public class AudioCapture {

    private TargetDataLine microphone;
    private volatile boolean capturing;

    // Démarrer la capture audio
    public void startCapture() {

        if (capturing) {
            return;
        }

        try {
            AudioFormat format = new AudioFormat(
                    16000,
                    16,
                    1,
                    true,
                    false
            );

            DataLine.Info info = new DataLine.Info(
                    TargetDataLine.class,
                    format
            );

            microphone = (TargetDataLine) AudioSystem.getLine(info);

            microphone.open(format);
            microphone.start();

            capturing = true;

            System.out.println("Microphone démarré.");

        } catch (Exception e) {

            stopCapture();

            throw new RuntimeException(
                    "Erreur de capture audio : " + e.getMessage(), e
            );
        }
    }

    // Capturer les données audio
    public byte[] captureAudio() {

        if (!capturing || microphone == null) {
            return new byte[0];
        }

        byte[] buffer = new byte[1024];

        int bytesRead = microphone.read(
                buffer,
                0,
                buffer.length
        );

        if (bytesRead <= 0) {
            return new byte[0];
        }

        byte[] audioData = new byte[bytesRead];

        System.arraycopy(
                buffer,
                0,
                audioData,
                0,
                bytesRead
        );

        return audioData;
    }

    // Arrêter la capture audio
    public void stopCapture() {

        capturing = false;

        if (microphone != null) {

            microphone.stop();
            microphone.close();
            microphone = null;
        }

        System.out.println("Microphone arrêté.");
    }

    // Vérifier si la capture fonctionne
    public boolean isCapturing() {
        return capturing;
    }
}
