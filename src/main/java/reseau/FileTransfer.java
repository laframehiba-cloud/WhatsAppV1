
package reseau;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class FileTransfer {

    private static final int MAX_FILE_SIZE = 9_000_000;

    // Préparer un fichier pour l'envoi
    public static Packet prepareFile(
            Path filePath,
            String recipient) {

        try {
            if (filePath == null || !Files.isRegularFile(filePath)) {
                throw new IllegalArgumentException(
                        "Fichier introuvable."
                );
            }

            if (recipient == null || recipient.isBlank()) {
                throw new IllegalArgumentException(
                        "Destinataire invalide."
                );
            }

            String fileName = filePath.getFileName().toString();
            byte[] fileData = Files.readAllBytes(filePath);

            if (fileData.length > MAX_FILE_SIZE) {
                throw new IllegalArgumentException(
                        "Fichier trop volumineux."
                );
            }

            byte[] recipientBytes =
                    recipient.getBytes(StandardCharsets.UTF_8);

            byte[] fileNameBytes =
                    fileName.getBytes(StandardCharsets.UTF_8);

            ByteArrayOutputStream buffer =
                    new ByteArrayOutputStream();

            DataOutputStream output =
                    new DataOutputStream(buffer);

            output.writeInt(recipientBytes.length);
            output.write(recipientBytes);

            output.writeInt(fileNameBytes.length);
            output.write(fileNameBytes);

            output.writeInt(fileData.length);
            output.write(fileData);

            output.flush();

            return new Packet(
                    PacketType.FILE_MESSAGE,
                    buffer.toByteArray()
            );

        } catch (IOException e) {
            throw new RuntimeException(
                    "Erreur lors de la préparation du fichier.", e
            );
        }
    }

    // Recevoir un fichier et l'enregistrer sur l'ordinateur
    public static Path receiveFile(Packet packet) throws IOException {

        if (packet == null ||
                packet.getType() != PacketType.FILE_MESSAGE) {
            throw new IllegalArgumentException(
                    "Paquet de fichier invalide."
            );
        }

        byte[] payload = packet.getPayload();

        try (DataInputStream input = new DataInputStream(
                new ByteArrayInputStream(payload))) {

            // Lire le nom de l'expéditeur
            int senderLength = input.readInt();

            if (senderLength <= 0 || senderLength > 1000) {
                throw new IOException("Expéditeur invalide.");
            }

            byte[] senderBytes = new byte[senderLength];
            input.readFully(senderBytes);

            String sender =
                    new String(senderBytes, StandardCharsets.UTF_8);

            // Lire le destinataire
            int recipientLength = input.readInt();

            if (recipientLength <= 0 || recipientLength > 1000) {
                throw new IOException("Destinataire invalide.");
            }

            byte[] recipientBytes = new byte[recipientLength];
            input.readFully(recipientBytes);

            // Lire le nom du fichier
            int fileNameLength = input.readInt();

            if (fileNameLength <= 0 || fileNameLength > 1000) {
                throw new IOException("Nom de fichier invalide.");
            }

            byte[] fileNameBytes = new byte[fileNameLength];
            input.readFully(fileNameBytes);

            String fileName =
                    new String(fileNameBytes, StandardCharsets.UTF_8);

            // Vérifier le nom pour empêcher un chemin dangereux
            if (fileName.isBlank()
                    || fileName.equals(".")
                    || fileName.equals("..")
                    || fileName.contains("/")
                    || fileName.contains("\\")) {

                throw new IOException("Nom de fichier non autorisé.");
            }

            // Lire le contenu du fichier
            int fileLength = input.readInt();

            if (fileLength < 0 || fileLength > MAX_FILE_SIZE
                    || fileLength != input.available()) {
                throw new IOException("Taille du fichier invalide.");
            }

            byte[] fileData = new byte[fileLength];
            input.readFully(fileData);

            // Créer le dossier de réception
            Path receivedFolder = Path.of("received_files");
            Files.createDirectories(receivedFolder);

            // Éviter d'écraser un fichier déjà reçu
            Path destination = receivedFolder.resolve(fileName);
            int number = 1;

            while (Files.exists(destination)) {
                int dotIndex = fileName.lastIndexOf('.');

                String baseName;
                String extension;

                if (dotIndex > 0) {
                    baseName = fileName.substring(0, dotIndex);
                    extension = fileName.substring(dotIndex);
                } else {
                    baseName = fileName;
                    extension = "";
                }

                destination = receivedFolder.resolve(
                        baseName + " (" + number + ")" + extension
                );

                number++;
            }

            // Enregistrer le fichier
            Files.write(destination, fileData);

            System.out.println(
                    "Fichier reçu de " + sender + " : " + destination
            );

            return destination;
        }
    }
}
