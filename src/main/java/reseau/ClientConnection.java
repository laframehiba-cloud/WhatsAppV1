
package reseau;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

public class ClientConnection {

    private String serverAddress;
    private int port;

    private Socket socket;
    private DataInputStream input;
    private DataOutputStream output;

    public ClientConnection() {
        this.serverAddress = "localhost";
        this.port = 5000;
    }

    public void connect() {
        try {
            socket = new Socket(serverAddress, port);

            input = new DataInputStream(socket.getInputStream());
            output = new DataOutputStream(socket.getOutputStream());

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur de connexion au serveur", e
            );
        }
    }

    public void disconnect() {
        try {
            if (socket != null) {
                socket.close();
                socket = null;
                input = null;
                output = null;
            }
        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur lors de la déconnexion", e
            );
        }
    }

    public synchronized void send(Packet packet) {
        try {
            if (socket == null || socket.isClosed()) {
                throw new IOException("Client non connecté");
            }

            byte[] payload = packet.getPayload();

            output.writeUTF(packet.getType().name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur lors de l'envoi", e
            );
        }
    }

    public Packet receive() {
        try {
            if (socket == null || socket.isClosed()) {
                throw new IOException("Client non connecté");
            }

            String type = input.readUTF();
            int length = input.readInt();

            if (length < 0 || length > 10_000_000) {
                throw new IOException("Taille de paquet invalide");
            }

            byte[] payload = new byte[length];
            input.readFully(payload);

            return new Packet(PacketType.valueOf(type), payload);

        } catch (IOException | IllegalArgumentException e) {
            throw new RuntimeException(
                    "Erreur lors de la réception", e
            );
        }
    }
}
