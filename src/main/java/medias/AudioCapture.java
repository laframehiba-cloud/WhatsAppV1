
package medias;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class AudioCapture {

    private TargetDataLine microphone;
    private boolean capturing;

    public void startCapture() {
        try {
            AudioFormat format = new AudioFormat(
                    16000,
                    16,
                    1,
                    true,
                    false
            );

            microphone = AudioSystem.getTargetDataLine(format);
            microphone.open(format);
            microphone.start();

            capturing = true;

        } catch (Exception e) {
            throw new RuntimeException("Erreur de capture audio", e);
        }
    }

    public byte[] captureAudio() {
        if (!capturing || microphone == null) {
            return new byte[0];
        }

        byte[] buffer = new byte[1024];
        int bytesRead = microphone.read(buffer, 0, buffer.length);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(buffer, 0, bytesRead);

        return output.toByteArray();
    }

    public void stopCapture() {
        capturing = false;

        if (microphone != null) {
            microphone.stop();
            microphone.close();
            microphone = null;
        }
    }
}
