
package medias;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

public class AudioPlayer {

    private SourceDataLine speakers;

    private final AudioFormat format = new AudioFormat(
            16000,
            16,
            1,
            true,
            false
    );

    public void start() {

        if (speakers != null && speakers.isOpen()) {
            return;
        }

        try {
            DataLine.Info info = new DataLine.Info(
                    SourceDataLine.class,
                    format
            );

            speakers = (SourceDataLine) AudioSystem.getLine(info);

            speakers.open(format);
            speakers.start();

            System.out.println("Lecture audio démarrée.");

        } catch (Exception e) {
            stop();

            throw new RuntimeException(
                    "Erreur de démarrage audio : " + e.getMessage(), e
            );
        }
    }

    public synchronized void play(byte[] audioData) {

        if (audioData == null || audioData.length == 0) {
            return;
        }

        if (speakers == null || !speakers.isOpen()) {
            start();
        }

        try {
            speakers.write(audioData, 0, audioData.length);

        } catch (Exception e) {
            stop();

            throw new RuntimeException(
                    "Erreur de lecture audio : " + e.getMessage(), e
            );
        }
    }

    public synchronized void stop() {

        if (speakers != null) {
            speakers.stop();
            speakers.flush();
            speakers.close();
            speakers = null;
        }

        System.out.println("Lecture audio arrêtée.");
    }
}
