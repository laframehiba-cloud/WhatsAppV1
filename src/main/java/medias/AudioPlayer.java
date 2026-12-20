
package medias;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

public class AudioPlayer {

    private SourceDataLine speakers;

    public void play(byte[] audioData) {
        try {
            AudioFormat format = new AudioFormat(
                    16000,
                    16,
                    1,
                    true,
                    false
            );

            speakers = AudioSystem.getSourceDataLine(format);
            speakers.open(format);
            speakers.start();

            speakers.write(audioData, 0, audioData.length);

            speakers.drain();
            speakers.stop();
            speakers.close();

        } catch (Exception e) {
            throw new RuntimeException("Erreur de lecture audio", e);
        }
    }

    public void stop() {
        if (speakers != null) {
            speakers.stop();
            speakers.close();
            speakers = null;
        }
    }
}
