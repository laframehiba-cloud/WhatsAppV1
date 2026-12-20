
package reseau;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

public class ClientHandler implements Runnable {

    private Socket clientSocket;
    private DataInputStream input;
    private DataOutputStream output;

    public ClientHandler(Socket clientSocket) {
        this.clientSocket = clientSocket;

        try {
            input = new DataInputStream(clientSocket.getInputStream());
            output = new DataOutputStream(clientSocket.getOutputStream());

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur d'initialisation du client", e
            );
        }
    }

    @Override
    public void run() {

        try {
            while (!clientSocket.isClosed()) {

                String type = input.readUTF();

                int length = input.readInt();

                if (length < 0 || length > 10_000_000) {
                    throw new IOException("Taille de paquet invalide");
                }

                byte[] payload = new byte[length];

                input.readFully(payload);

                Packet packet = new Packet(
                        PacketType.valueOf(type),
                        payload
                );

                System.out.println(
                        "Paquet reçu : " + packet.getType()
                );

                // Traitement du paquet à ajouter
                // lors de l'intégration avec les services.
            }

        } catch (IOException e) {
            System.out.println("Client déconnecté.");

        } catch (IllegalArgumentException e) {
            System.out.println("Type de paquet inconnu.");

        } finally {
            try {
                clientSocket.close();
            } catch (IOException e) {
                System.out.println("Erreur de fermeture du client.");
            }
        }
    }

    public synchronized void send(Packet packet) {
        try {
            byte[] payload = packet.getPayload();

            output.writeUTF(packet.getType().name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();

        } catch (IOException e) {
            System.out.println("Erreur lors de l'envoi au client.");
        }
    }
}
