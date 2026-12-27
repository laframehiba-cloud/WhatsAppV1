package reseau;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Compact authenticated UDP media fragment used by the meeting relay. */
public record MediaDatagram(
        String meetingId,
        String username,
        String token,
        MediaKind kind,
        long sequence,
        int fragmentIndex,
        int fragmentCount,
        byte[] data) {

    public static final int MAX_DATAGRAM_SIZE = 1200;
    private static final int MAGIC = 0x57414D32;
    private static final int VERSION = 1;
    private static final int MAX_FRAGMENTS = 4096;

    public MediaDatagram {
        if (meetingId == null || username == null || token == null || kind == null || data == null) {
            throw new IllegalArgumentException("Datagramme média incomplet.");
        }
        if (fragmentCount < 1 || fragmentCount > MAX_FRAGMENTS
                || fragmentIndex < 0 || fragmentIndex >= fragmentCount) {
            throw new IllegalArgumentException("Index de fragment invalide.");
        }
        data = data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public byte[] encode() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            output.writeInt(MAGIC);
            output.writeByte(VERSION);
            output.writeByte(kind.code);
            output.writeUTF(meetingId);
            output.writeUTF(username);
            output.writeUTF(token);
            output.writeLong(sequence);
            output.writeInt(fragmentIndex);
            output.writeInt(fragmentCount);
            output.write(data);
            output.flush();
            byte[] encoded = bytes.toByteArray();
            if (encoded.length > MAX_DATAGRAM_SIZE) {
                throw new IllegalArgumentException("Fragment UDP trop volumineux.");
            }
            return encoded;
        } catch (IOException e) {
            throw new IllegalStateException("Encodage UDP impossible.", e);
        }
    }

    public static MediaDatagram decode(byte[] bytes, int length) throws IOException {
        if (bytes == null || length < 1 || length > MAX_DATAGRAM_SIZE) {
            throw new IOException("Taille de datagramme invalide.");
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes, 0, length))) {
            if (input.readInt() != MAGIC || input.readUnsignedByte() != VERSION) {
                throw new IOException("Version de datagramme inconnue.");
            }
            MediaKind kind = MediaKind.fromCode(input.readUnsignedByte());
            String meetingId = input.readUTF();
            String username = input.readUTF();
            String token = input.readUTF();
            long sequence = input.readLong();
            int fragmentIndex = input.readInt();
            int fragmentCount = input.readInt();
            byte[] data = input.readAllBytes();
            if (data.length == 0 && kind != MediaKind.HELLO) {
                throw new IOException("Fragment média vide.");
            }
            try {
                return new MediaDatagram(meetingId, username, token, kind,
                        sequence, fragmentIndex, fragmentCount, data);
            } catch (IllegalArgumentException e) {
                throw new IOException(e.getMessage(), e);
            }
        }
    }

    public enum MediaKind {
        HELLO(0), AUDIO(1), VIDEO(2);

        private final int code;

        MediaKind(int code) {
            this.code = code;
        }

        private static MediaKind fromCode(int code) throws IOException {
            for (MediaKind kind : values()) {
                if (kind.code == code) {
                    return kind;
                }
            }
            throw new IOException("Type de média inconnu.");
        }
    }
}
