
package reseau;

public class Packet {

    private PacketType type;
    private byte[] payload;

    public Packet(PacketType type, byte[] payload) {
        this.type = type;
        this.payload = payload;
    }

    public PacketType getType() {
        return type;
    }

    public byte[] getPayload() {
        return payload;
    }
}
