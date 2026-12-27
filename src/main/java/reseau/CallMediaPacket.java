package reseau;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Binary payload for authenticated one-to-one audio/video packets. */
public record CallMediaPacket(String callId, String from, byte[] data) {
    public CallMediaPacket {
        if (callId == null || callId.isBlank() || from == null || from.isBlank() || data == null) {
            throw new IllegalArgumentException("Paquet média d'appel invalide.");
        }
        data = data.clone();
    }

    @Override public byte[] data() { return data.clone(); }

    public byte[] encode() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            writeString(output, callId);
            writeString(output, from);
            output.writeInt(data.length);
            output.write(data);
            output.flush();
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static CallMediaPacket decode(byte[] payload) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            String callId = readString(input);
            String from = readString(input);
            int length = input.readInt();
            if (length < 1 || length > input.available()) throw new IOException("Longueur média invalide.");
            byte[] data = new byte[length];
            input.readFully(data);
            if (input.available() != 0) throw new IOException("Données supplémentaires dans le paquet média.");
            return new CallMediaPacket(callId, from, data);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static void writeString(DataOutputStream output, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 1 || bytes.length > 1024) throw new IOException("Champ média trop long.");
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static String readString(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length < 1 || length > 1024 || length > input.available()) throw new IOException("Champ média invalide.");
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
