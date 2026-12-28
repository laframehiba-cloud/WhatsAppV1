
package reseau;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

public class ClientConnection {

    private final String serverAddress;
    private final int port;

    private Socket socket;
    private DataInputStream input;
    private DataOutputStream output;

    public ClientConnection() {
        this("localhost", 5000);
    }

    public ClientConnection(String serverAddress, int port) {
        this.serverAddress = serverAddress;
        this.port = port;
    }

    public void connect() {
        try {
            if (socket != null && socket.isConnected()
                    && !socket.isClosed()) {
                System.out.println("Client déjà connecté.");
                return;
            }

            socket = new Socket(serverAddress, port);

            input = new DataInputStream(socket.getInputStream());
            output = new DataOutputStream(socket.getOutputStream());

            System.out.println("Connexion au serveur réussie.");

        } catch (IOException e) {
            disconnect();

            throw new RuntimeException(
                    "Erreur de connexion au serveur : " + e.getMessage(), e
            );
        }
    }

    public synchronized void disconnect() {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }

            System.out.println("Client déconnecté.");

        } catch (IOException e) {
            System.out.println(
                    "Erreur lors de la déconnexion : " + e.getMessage()
            );

        } finally {
            socket = null;
            input = null;
            output = null;
        }
    }

    public synchronized void send(Packet packet) {

        if (packet == null) {
            throw new IllegalArgumentException(
                    "Le paquet ne peut pas être null."
            );
        }

        try {
            if (!isConnected()) {
                throw new IOException("Client non connecté.");
            }

            byte[] payload = packet.getPayload();

            if (payload == null) {
                payload = new byte[0];
            }

            if (payload.length > 10_000_000) {
                throw new IOException("Paquet trop volumineux.");
            }

            output.writeUTF(packet.getType().name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur lors de l'envoi : " + e.getMessage(), e
            );
        }
    }

    public Packet receive() {

        try {
            if (!isConnected()) {
                throw new IOException("Client non connecté.");
            }

            String type = input.readUTF();

            int length = input.readInt();

            if (length < 0 || length > 10_000_000) {
                throw new IOException("Taille de paquet invalide.");
            }

            byte[] payload = new byte[length];

            input.readFully(payload);

            return new Packet(
                    PacketType.valueOf(type),
                    payload
            );

        } catch (IOException | IllegalArgumentException e) {
            throw new RuntimeException(
                    "Erreur lors de la réception : " + e.getMessage(), e
            );
        }
    }

    public boolean isConnected() {
        return socket != null
                && socket.isConnected()
                && !socket.isClosed()
                && !socket.isInputShutdown()
                && !socket.isOutputShutdown();
    }
}
