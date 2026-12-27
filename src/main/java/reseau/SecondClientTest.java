
package reseau;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class SecondClientTest {

    public static void main(String[] args) {

        ClientConnection hiba = new ClientConnection();
        ClientConnection manar = new ClientConnection();

        try {
            // 1. Créer un fichier de test
            Path testFile = Path.of("test-file.txt");

            Files.writeString(
                    testFile,
                    "Bonjour Manar ! Ceci est un test de transfert.",
                    StandardCharsets.UTF_8
            );

            // 2. Connecter Hiba
            System.out.println("Connexion de Hiba...");

            hiba.connect();
            sendLogin(hiba, "hiba");

            afficherReponse("Hiba", hiba.receive());

            // 3. Connecter Manar
            System.out.println("\nConnexion de Manar...");

            manar.connect();
            sendLogin(manar, "manar");

            afficherReponse("Manar", manar.receive());
            afficherReponse("Hiba", hiba.receive());

            // 4. Hiba envoie un fichier à Manar
            System.out.println("\nHiba envoie un fichier à Manar...");

            Packet filePacket = FileTransfer.prepareFile(
                    testFile,
                    "manar"
            );

            hiba.send(filePacket);

            // 5. Manar reçoit le fichier
            Packet receivedPacket = manar.receive();

            System.out.println(
                    "\nManar reçoit : " + receivedPacket.getType()
            );

            // 6. Enregistrer le fichier
            Path receivedFile =
                    FileTransfer.receiveFile(receivedPacket);

            System.out.println(
                    "Fichier enregistré : " + receivedFile
            );

            // 7. Vérifier le contenu
            String originalContent = Files.readString(
                    testFile,
                    StandardCharsets.UTF_8
            );

            String receivedContent = Files.readString(
                    receivedFile,
                    StandardCharsets.UTF_8
            );

            if (originalContent.equals(receivedContent)) {
                System.out.println("\nTEST RÉUSSI !");
                System.out.println(
                        "Le fichier reçu est identique au fichier envoyé."
                );
            } else {
                System.out.println("\nTEST ÉCHOUÉ !");
            }

        } catch (IOException | RuntimeException e) {

            System.out.println("Erreur : " + e.getMessage());
            e.printStackTrace();

        } finally {

            hiba.disconnect();
            manar.disconnect();

            System.out.println("\nDéconnexion des clients.");
        }
    }

    private static void sendLogin(
            ClientConnection client,
            String username) {

        String json = "{\"username\":\"" + username + "\"}";

        byte[] payload = json.getBytes(StandardCharsets.UTF_8);

        client.send(new Packet(PacketType.LOGIN, payload));
    }

    private static void afficherReponse(
            String nom,
            Packet packet) {

        String contenu;

        if (packet.getType() == PacketType.FILE_MESSAGE) {
            contenu = "Contenu binaire du fichier";
        } else {
            contenu = new String(
                    packet.getPayload(),
                    StandardCharsets.UTF_8
            );
        }

        System.out.println(nom + " reçoit : " + packet.getType());
        System.out.println("Contenu : " + contenu);
    }
}
