
package medias;

import reseau.ClientConnection;
import reseau.Packet;
import reseau.PacketType;

public class MediaStream {

    private final int participantId;
    private final ClientConnection connection;

    public MediaStream(int participantId, ClientConnection connection) {

        if (connection == null) {
            throw new IllegalArgumentException(
                    "La connexion ne peut pas être null."
            );
        }

        this.participantId = participantId;
        this.connection = connection;
    }

    // Envoyer une image vidéo
    public void sendFrame(byte[] data) {

        if (data == null || data.length == 0) {
            return;
        }

        if (!connection.isConnected()) {
            throw new IllegalStateException(
                    "Impossible d'envoyer l'image : client non connecté."
            );
        }

        Packet packet = new Packet(
                PacketType.VIDEO_DATA,
                data
        );

        connection.send(packet);
    }

    // Récupérer l'identifiant du participant
    public int getParticipantId() {
        return participantId;
    }

    // Vérifier la connexion
    public boolean isConnected() {
        return connection.isConnected();
    }
}
