
package reseau;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class ClientHandler implements Runnable {

    private static final int MAX_PACKET_SIZE = 10_000_000;
    private static final int MAX_NAME_LENGTH = 1000;

    private static final Gson gson = new Gson();

    private final Socket clientSocket;
    private final ClientManager clientManager;

    private DataInputStream input;
    private DataOutputStream output;

    private volatile boolean running;
    private String username;

    public ClientHandler(Socket clientSocket) {
        this(clientSocket, null);
    }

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

                if (length < 0 || length > MAX_PACKET_SIZE) {
                    throw new IOException("Taille de paquet invalide : " + length);
                }

                byte[] payload = new byte[length];
                input.readFully(payload);

                Packet packet = new Packet(
                        PacketType.valueOf(type),
                        payload
                );

                System.out.println("Paquet reçu : " + packet.getType());

                handlePacket(packet);
            }

        } catch (EOFException e) {
            System.out.println("Le client a fermé sa connexion.");

        } catch (IOException | IllegalArgumentException e) {
            if (running) {
                System.out.println(
                        "Erreur de communication : " + e.getMessage()
                );
            }

        } catch (RuntimeException e) {
            if (running) {
                System.out.println(
                        "Erreur inattendue : " + e.getMessage()
                );
                e.printStackTrace();
            }

        } finally {
            closeConnection();
            System.out.println("Gestion du client terminée.");
        }
    }

    private void handlePacket(Packet packet) {

        switch (packet.getType()) {

            case LOGIN:
                handleLogin(packet);
                break;

            case LOGOUT:
                closeConnection();
                break;

            case TEXT_MESSAGE:
                handleTextMessage(packet);
                break;

            case FILE_MESSAGE:
                handleFileMessage(packet);
                break;

            default:
                sendError("Type de paquet non encore pris en charge.");
                break;
        }
    }

    private void handleLogin(Packet packet) {

        if (username != null) {
            sendError("Vous êtes déjà connecté.");
            return;
        }

        if (clientManager == null) {
            sendError("Gestionnaire des clients indisponible.");
            return;
        }

        try {
            String json = new String(
                    packet.getPayload(),
                    StandardCharsets.UTF_8
            );

            JsonElement element = gson.fromJson(json, JsonElement.class);

            if (element == null || !element.isJsonObject()) {
                sendError("Format LOGIN invalide.");
                return;
            }

            JsonObject object = element.getAsJsonObject();

            if (!object.has("username")
                    || !object.get("username").isJsonPrimitive()
                    || !object.get("username").getAsJsonPrimitive().isString()) {
                sendError("Nom d'utilisateur manquant ou invalide.");
                return;
            }

            String requestedUsername =
                    object.get("username").getAsString().trim();

            if (requestedUsername.isBlank()) {
                sendError("Le nom d'utilisateur est vide.");
                return;
            }

            if (clientManager.isConnected(requestedUsername)) {
                sendError("Ce nom d'utilisateur est déjà utilisé.");
                return;
            }

            username = requestedUsername;
            clientManager.register(username, this);

            System.out.println("Connexion réussie pour : " + username);

            sendUserList();

        } catch (JsonParseException | IllegalStateException e) {
            sendError("JSON LOGIN invalide.");
        }
    }

    private void handleTextMessage(Packet packet) {

        if (username == null) {
            sendError("Vous devez vous connecter avant d'envoyer un message.");
            return;
        }

        if (clientManager == null) {
            sendError("Gestionnaire des clients indisponible.");
            return;
        }

        try {
            String json = new String(
                    packet.getPayload(),
                    StandardCharsets.UTF_8
            );

            JsonElement element = gson.fromJson(json, JsonElement.class);

            if (element == null || !element.isJsonObject()) {
                sendError("Format du message invalide.");
                return;
            }

            JsonObject object = element.getAsJsonObject();

            if (!object.has("to")
                    || !object.get("to").isJsonPrimitive()
                    || !object.get("to").getAsJsonPrimitive().isString()
                    || !object.has("content")
                    || !object.get("content").isJsonPrimitive()
                    || !object.get("content").getAsJsonPrimitive().isString()) {

                sendError("Destinataire ou contenu invalide.");
                return;
            }

            String recipient = object.get("to").getAsString().trim();
            String content = object.get("content").getAsString();

            if (recipient.isBlank() || content.isBlank()) {
                sendError("Le destinataire ou le message est vide.");
                return;
            }

            JsonObject message = new JsonObject();

            message.addProperty("from", username);
            message.addProperty("to", recipient);
            message.addProperty("content", content);

            Packet forwardedPacket = new Packet(
                    PacketType.TEXT_MESSAGE,
                    gson.toJson(message).getBytes(StandardCharsets.UTF_8)
            );

            boolean sent = clientManager.sendToUser(
                    recipient,
                    forwardedPacket
            );

            if (!sent) {
                sendError("Utilisateur introuvable : " + recipient);
                return;
            }

            System.out.println(
                    "Message envoyé de " + username + " à " + recipient
            );

        } catch (JsonParseException | IllegalStateException e) {
            sendError("JSON du message invalide.");
        }
    }

    /*
     * Format FILE_MESSAGE envoyé par le client :
     * [longueur destinataire][destinataire]
     * [longueur nom fichier][nom fichier]
     * [longueur fichier][données binaires]
     *
     * Format FILE_MESSAGE transféré au destinataire :
     * [longueur expéditeur][expéditeur]
     * [longueur destinataire][destinataire]
     * [longueur nom fichier][nom fichier]
     * [longueur fichier][données binaires]
     */

    private void handleFileMessage(Packet packet) {

        System.out.println("Début du traitement FILE_MESSAGE.");

        if (username == null) {
            sendError("Vous devez vous connecter avant d'envoyer un fichier.");
            return;
        }

        if (clientManager == null) {
            sendError("Gestionnaire des clients indisponible.");
            return;
        }

        try {
            byte[] payload = packet.getPayload();

            System.out.println("Taille du paquet : " + payload.length);

            DataInputStream dataInput = new DataInputStream(
                    new ByteArrayInputStream(payload)
            );

            // 1. Lecture du destinataire
            int recipientLength = dataInput.readInt();

            if (recipientLength <= 0
                    || recipientLength > MAX_NAME_LENGTH
                    || recipientLength > dataInput.available()) {
                throw new IOException("Longueur du destinataire invalide.");
            }

            byte[] recipientBytes = new byte[recipientLength];
            dataInput.readFully(recipientBytes);

            String recipient = new String(
                    recipientBytes,
                    StandardCharsets.UTF_8
            ).trim();

            System.out.println("Destinataire du fichier : " + recipient);

            // 2. Lecture du nom du fichier
            int fileNameLength = dataInput.readInt();

            if (fileNameLength <= 0
                    || fileNameLength > MAX_NAME_LENGTH
                    || fileNameLength > dataInput.available()) {
                throw new IOException("Longueur du nom de fichier invalide.");
            }

            byte[] fileNameBytes = new byte[fileNameLength];
            dataInput.readFully(fileNameBytes);

            String fileName = new String(
                    fileNameBytes,
                    StandardCharsets.UTF_8
            );

            if (recipient.isBlank()
                    || fileName.isBlank()
                    || fileName.contains("/")
                    || fileName.contains("\\")
                    || fileName.equals(".")
                    || fileName.equals("..")) {
                throw new IOException("Destinataire ou nom de fichier invalide.");
            }

            System.out.println("Nom du fichier : " + fileName);

            // 3. Lecture des données du fichier
            int fileLength = dataInput.readInt();

            if (fileLength < 0 || fileLength > MAX_PACKET_SIZE) {
                throw new IOException("Taille du fichier invalide.");
            }

            if (fileLength != dataInput.available()) {
                throw new IOException(
                        "Données incomplètes : taille annoncée = "
                                + fileLength
                                + ", taille disponible = "
                                + dataInput.available()
                );
            }

            byte[] fileData = new byte[fileLength];
            dataInput.readFully(fileData);

            System.out.println("Taille du fichier : " + fileLength + " octets.");

            // 4. Préparation du paquet à transférer
            ByteArrayOutputStream byteOutput = new ByteArrayOutputStream();

            DataOutputStream dataOutput = new DataOutputStream(byteOutput);

            byte[] senderBytes = username.getBytes(StandardCharsets.UTF_8);

            dataOutput.writeInt(senderBytes.length);
            dataOutput.write(senderBytes);

            dataOutput.writeInt(recipientBytes.length);
            dataOutput.write(recipientBytes);

            dataOutput.writeInt(fileNameBytes.length);
            dataOutput.write(fileNameBytes);

            dataOutput.writeInt(fileLength);
            dataOutput.write(fileData);

            dataOutput.flush();

            Packet forwardedPacket = new Packet(
                    PacketType.FILE_MESSAGE,
                    byteOutput.toByteArray()
            );

            System.out.println(
                    "Tentative d'envoi du fichier à : " + recipient
            );

            // 5. Envoi au destinataire
            boolean sent = clientManager.sendToUser(
                    recipient,
                    forwardedPacket
            );

            if (!sent) {
                System.out.println(
                        "Échec : utilisateur introuvable : " + recipient
                );

                sendError("Utilisateur introuvable : " + recipient);
                return;
            }

            System.out.println(
                    "Fichier " + fileName
                            + " envoyé de " + username
                            + " à " + recipient
            );

        } catch (IOException | RuntimeException e) {
            System.out.println(
                    "Erreur FILE_MESSAGE : " + e.getMessage()
            );

            e.printStackTrace();

            sendError("Erreur lors du traitement du fichier.");
        }
    }

    private void sendUserList() {

        if (clientManager == null) {
            return;
        }

        JsonObject response = new JsonObject();
        JsonArray users = new JsonArray();

        for (String connectedUser : clientManager.getConnectedUsers()) {
            users.add(connectedUser);
        }

        response.add("users", users);

        Packet packet = new Packet(
                PacketType.USER_LIST,
                gson.toJson(response).getBytes(StandardCharsets.UTF_8)
        );

        clientManager.broadcast(packet);
    }

    private void sendError(String message) {

        JsonObject response = new JsonObject();
        response.addProperty("message", message);

        Packet packet = new Packet(
                PacketType.ERROR,
                gson.toJson(response).getBytes(StandardCharsets.UTF_8)
        );

        send(packet);
    }

    public synchronized void send(Packet packet) {

        if (packet == null || !running || clientSocket.isClosed()) {
            return;
        }

        try {
            byte[] payload = packet.getPayload();

            if (payload.length > MAX_PACKET_SIZE) {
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

        boolean wasRegistered = false;

        if (clientManager != null && username != null) {
            clientManager.unregister(username, this);
            username = null;
            wasRegistered = true;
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

        if (wasRegistered && clientManager != null) {
            sendUserList();
        }
    }
}
