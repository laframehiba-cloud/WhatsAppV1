
package reseau;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

public class ChatClient {

    private ClientConnection connection;
    private Thread receiveThread;
    private volatile boolean listening;

    public ChatClient() {
        connection = new ClientConnection();
    }

    // Connexion au serveur
    public void connect() {

        if (connection == null || !connection.isConnected()) {
            connection = new ClientConnection();
            connection.connect();
        }
    }

    // Envoyer un paquet
    public void send(Packet packet) {

        if (!isConnected()) {
            throw new IllegalStateException(
                    "Le client n'est pas connecté au serveur."
            );
        }

        connection.send(packet);
    }

    // Envoyer un fichier à un utilisateur
    public void sendFile(Path filePath, String recipient) {

        if (!isConnected()) {
            throw new IllegalStateException(
                    "Le client n'est pas connecté au serveur."
            );
        }

        Packet packet = FileTransfer.prepareFile(
                filePath,
                recipient
        );

        send(packet);

        System.out.println(
                "Fichier envoyé au serveur : "
                        + filePath.getFileName()
        );
    }

    // Recevoir un paquet
    public Packet receive() {

        if (!isConnected()) {
            throw new IllegalStateException(
                    "Le client n'est pas connecté au serveur."
            );
        }

        return connection.receive();
    }

    // Commencer l'écoute des messages en arrière-plan
    public void startListening(Consumer<Packet> onPacketReceived) {

        if (!isConnected()) {
            throw new IllegalStateException(
                    "Connectez-vous avant de commencer l'écoute."
            );
        }

        if (onPacketReceived == null) {
            throw new IllegalArgumentException(
                    "Le gestionnaire de réception ne peut pas être null."
            );
        }

        if (listening) {
            return;
        }

        listening = true;

        receiveThread = new Thread(() -> {

            while (listening && isConnected()) {

                try {
                    Packet packet = receive();

                    // Si un fichier arrive, l'enregistrer
                    if (packet.getType() == PacketType.FILE_MESSAGE) {

                        try {
                            Path receivedFile =
                                    FileTransfer.receiveFile(packet);

                            System.out.println(
                                    "Fichier enregistré : " + receivedFile
                            );

                        } catch (IOException e) {
                            System.out.println(
                                    "Erreur lors de l'enregistrement du fichier : "
                                            + e.getMessage()
                            );
                        }
                    }

                    // Transmettre le paquet au gestionnaire
                    onPacketReceived.accept(packet);

                } catch (RuntimeException e) {

                    if (listening) {
                        System.out.println(
                                "Erreur de réception : " + e.getMessage()
                        );
                    }

                    break;
                }
            }

            listening = false;

        });

        receiveThread.setName("ChatClient-ReceiveThread");
        receiveThread.setDaemon(true);
        receiveThread.start();
    }

    // Arrêter l'écoute
    public void stopListening() {
        listening = false;
    }

    // Déconnexion
    public void disconnect() {

        stopListening();

        if (connection != null) {
            connection.disconnect();
        }
    }

    // Vérifier la connexion
    public boolean isConnected() {
        return connection != null && connection.isConnected();
    }
}
