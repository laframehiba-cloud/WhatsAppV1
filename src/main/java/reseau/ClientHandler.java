
package reseau;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;

public class ClientHandler implements Runnable {

    private final Socket clientSocket;
    private final ClientManager clientManager;

    private DataInputStream input;
    private DataOutputStream output;

    private volatile boolean running;

    private String username;

    // Constructeur conservé pour compatibilité
    public ClientHandler(Socket clientSocket) {
        this(clientSocket, null);
    }

    // Constructeur avec le gestionnaire des clients
    public ClientHandler(Socket clientSocket, ClientManager clientManager) {

        this.clientSocket = clientSocket;
        this.clientManager = clientManager;

        try {
            input = new DataInputStream(clientSocket.getInputStream());
            output = new DataOutputStream(clientSocket.getOutputStream());

            running = true;

        } catch (IOException e) {
            closeConnection();
            throw new RuntimeException(
                    "Erreur d'initialisation du client", e
            );
        }
    }

    @Override
    public void run() {

        System.out.println("Gestion du client démarrée.");

        try {
            while (running && !clientSocket.isClosed()) {

                String type = input.readUTF();
                int length = input.readInt();

                if (length < 0 || length > 10_000_000) {
                    throw new IOException("Taille de paquet invalide.");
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

                // Le traitement des paquets sera ajouté ensuite.
            }

        } catch (EOFException e) {
            System.out.println("Le client a fermé sa connexion.");

        } catch (IOException | IllegalArgumentException e) {
            if (running) {
                System.out.println(
                        "Erreur de communication : " + e.getMessage()
                );
            }

        } finally {
            closeConnection();
            System.out.println("Gestion du client terminée.");
        }
    }

    public synchronized void send(Packet packet) {

        if (packet == null || !running || clientSocket.isClosed()) {
            return;
        }

        try {
            byte[] payload = packet.getPayload();

            if (payload.length > 10_000_000) {
                throw new IOException("Paquet trop volumineux.");
            }

            output.writeUTF(packet.getType().name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();

        } catch (IOException e) {
            System.out.println(
                    "Erreur lors de l'envoi : " + e.getMessage()
            );
            closeConnection();
        }
    }

    public String getUsername() {
        return username;
    }

    public void closeConnection() {

        running = false;

        if (clientManager != null && username != null) {
            clientManager.unregister(username, this);
            username = null;
        }

        try {
            if (input != null) {
                input.close();
            }
        } catch (IOException e) {
            System.out.println("Erreur de fermeture du flux d'entrée.");
        }

        try {
            if (output != null) {
                output.close();
            }
        } catch (IOException e) {
            System.out.println("Erreur de fermeture du flux de sortie.");
        }

        try {
            if (clientSocket != null && !clientSocket.isClosed()) {
                clientSocket.close();
            }
        } catch (IOException e) {
            System.out.println("Erreur de fermeture du socket.");
        }
    }
}
