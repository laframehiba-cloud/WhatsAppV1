
package medias;

import reseau.ClientConnection;
import reseau.Packet;
import reseau.PacketType;

public class MediaStream {

    private int participantId;
    private ClientConnection connection;

    public MediaStream(int participantId, ClientConnection connection) {
        this.participantId = participantId;
        this.connection = connection;
    }

    public void sendFrame(byte[] data) {
        Packet packet = new Packet(
                PacketType.VIDEO_DATA,
                data
        );

        connection.send(packet);
    }

    public int getParticipantId() {
        return participantId;
    }
}
