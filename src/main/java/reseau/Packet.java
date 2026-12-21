
package reseau;

public class Packet {

    private final PacketType type;
    private final byte[] payload;

    public Packet(PacketType type, byte[] payload) {

        if (type == null) {
            throw new IllegalArgumentException(
                    "Le type du paquet ne peut pas être null."
            );
        }

        this.type = type;
        this.payload = payload == null ? new byte[0] : payload.clone();
    }

    public PacketType getType() {
        return type;
    }

    public byte[] getPayload() {
        return payload.clone();
    }
}

