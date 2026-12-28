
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
import java.util.ArrayList;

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
            case USER_LIST_REQUEST:
                if (username != null && clientManager != null) sendUserList(false);
                else sendError("Connect before requesting online users.");
                break;

            case TEXT_MESSAGE:
                handleTextMessage(packet);
                break;

            case FILE_MESSAGE:
                handleFileMessage(packet);
                break;

            case GROUP_CREATE:
                handleGroupCreate(packet);
                break;

            case GROUP_LIST_REQUEST:
                handleGroupListRequest();
                break;

            case GROUP_ADD_MEMBER:
                handleGroupAddMember(packet);
                break;

            case GROUP_REMOVE_MEMBER:
                handleGroupRemoveMember(packet);
                break;

            case GROUP_MESSAGE:
                handleGroupMessage(packet);
                break;

            case GROUP_HISTORY_REQUEST:
                handleGroupHistoryRequest(packet);
                break;

            case MEETING_START:
                handleMeetingStart(packet);
                break;

            case MEETING_ACCEPT:
                handleMeetingAccept(packet);
                break;

            case MEETING_REJECT:
                handleMeetingReject(packet);
                break;

            case MEETING_LEAVE:
                handleMeetingLeave(packet);
                break;

            case MEETING_END:
                handleMeetingEnd(packet);
                break;

            case CALL_REQUEST:
                handleCallRequest(packet);
                break;

            case CALL_ACCEPT:
                handleCallAccept(packet);
                break;

            case CALL_REJECT:
                handleCallReject(packet);
                break;

            case CALL_END:
                handleCallEnd(packet);
                break;

            case AUDIO_DATA:
            case VIDEO_DATA:
                handleCallMedia(packet);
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

            String password = object.has("password") && object.get("password").isJsonPrimitive()
                    && object.getAsJsonPrimitive("password").isString()
                    ? object.get("password").getAsString() : "";
            boolean registering = object.has("register") && object.get("register").isJsonPrimitive()
                    && object.get("register").getAsBoolean();
            try {
                if (registering) clientManager.accounts().register(requestedUsername, password);
                if (!registering && !clientManager.accounts().verify(requestedUsername, password)) {
                    sendError("Incorrect username or password. Create an account first if you are new.");
                    return;
                }
            } catch (IllegalArgumentException | IllegalStateException e) {
                sendError(e.getMessage());
                return;
            }

            if (!clientManager.registerIfAbsent(requestedUsername, this)) {
                sendError("Ce nom d'utilisateur est déjà utilisé.");
                return;
            }

            username = requestedUsername;
            JsonObject authenticated = new JsonObject();
            JsonArray users = new JsonArray();
            for (String user : clientManager.getConnectedUsers()) users.add(user);
            authenticated.add("users", users);
            sendJson(PacketType.LOGIN_OK, authenticated);

            System.out.println("Connexion réussie pour : " + username);

            sendUserList();
            sendGroupList(username);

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
                if (object.has("clientMessageId")) {
                    sendMessageResult(object.get("clientMessageId").getAsString(), false,
                            "Recipient is offline or unavailable.");
                } else {
                    sendError("Utilisateur introuvable : " + recipient);
                }
                return;
            }

            if (object.has("clientMessageId")) {
                sendMessageResult(object.get("clientMessageId").getAsString(), true, "Sent");
            }

            System.out.println(
                    "Message envoyé de " + username + " à " + recipient
            );

        } catch (JsonParseException | IllegalStateException e) {
            sendError("JSON du message invalide.");
        }
    }

    private void sendMessageResult(String id, boolean sent, String status) {
        JsonObject result = new JsonObject();
        result.addProperty("clientMessageId", id);
        result.addProperty("sent", sent);
        result.addProperty("status", status);
        sendJson(PacketType.MESSAGE_RESULT, result);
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
        sendUserList(true);
    }

    private void sendUserList(boolean broadcast) {

        if (clientManager == null) {
            return;
        }

        JsonObject response = new JsonObject();
        JsonArray users = new JsonArray();

        ClientManager.Presence presence = clientManager.presence();
        response.addProperty("version", presence.version());
        for (String connectedUser : presence.users()) {
            users.add(connectedUser);
        }

        response.add("users", users);

        Packet packet = new Packet(
                PacketType.USER_LIST,
                gson.toJson(response).getBytes(StandardCharsets.UTF_8)
        );

        if (broadcast) clientManager.broadcast(packet);
        else send(packet);
    }

    private void handleGroupCreate(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String name = requiredString(request, "name");
            GroupRegistry.GroupSnapshot group = clientManager.getGroupRegistry()
                    .createGroup(username, name);
            sendJson(PacketType.GROUP_CREATED, groupToJson(group));
            sendGroupList(username);
        } catch (RuntimeException e) {
            sendError("Création du groupe impossible : " + e.getMessage());
        }
    }

    private void handleGroupListRequest() {
        if (!requireLogin()) {
            return;
        }
        sendGroupList(username);
    }

    private void handleGroupAddMember(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String groupId = requiredString(request, "groupId");
            String member = requiredString(request, "username");
            if (!clientManager.isConnected(member)) {
                throw new IllegalArgumentException(
                        "Le membre doit être connecté pour être ajouté.");
            }

            GroupRegistry.GroupSnapshot group = clientManager.getGroupRegistry()
                    .addMember(groupId, username, member);
            sendGroupUpdate(group);
            sendGroupList(member);
        } catch (RuntimeException e) {
            sendError("Ajout du membre impossible : " + e.getMessage());
        }
    }

    private void handleGroupRemoveMember(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String groupId = requiredString(request, "groupId");
            String member = requiredString(request, "username");
            GroupRegistry.GroupSnapshot group = clientManager.getGroupRegistry()
                    .removeMember(groupId, username, member);
            sendMeetingChanges(clientManager.getMeetingRegistry()
                    .removeUserFromGroup(groupId, member), member);
            sendGroupUpdate(group);
            sendGroupList(member);
        } catch (RuntimeException e) {
            sendError("Retrait du membre impossible : " + e.getMessage());
        }
    }

    private void handleGroupMessage(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String groupId = requiredString(request, "groupId");
            String content = requiredString(request, "content");
            GroupRegistry.GroupMessage message = clientManager.getGroupRegistry()
                    .appendMessage(groupId, username, content);
            clientManager.broadcastToUsers(
                    clientManager.getGroupRegistry().getMembers(groupId),
                    new Packet(PacketType.GROUP_MESSAGE,
                            gson.toJson(message).getBytes(StandardCharsets.UTF_8)));
        } catch (RuntimeException e) {
            sendError("Envoi du message de groupe impossible : " + e.getMessage());
        }
    }

    private void handleGroupHistoryRequest(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String groupId = requiredString(request, "groupId");
            int offset = optionalInt(request, "offset", 0);
            int limit = optionalInt(request, "limit", 50);
            var messages = clientManager.getGroupRegistry()
                    .getHistory(groupId, username, offset, limit);

            JsonObject response = new JsonObject();
            response.addProperty("groupId", groupId);
            response.addProperty("offset", offset);
            response.addProperty("limit", limit);
            JsonArray messageArray = new JsonArray();
            for (GroupRegistry.GroupMessage message : messages) {
                messageArray.add(gson.toJsonTree(message));
            }
            response.add("messages", messageArray);
            sendJson(PacketType.GROUP_HISTORY, response);
        } catch (RuntimeException e) {
            sendError("Historique du groupe indisponible : " + e.getMessage());
        }
    }

    private boolean requireLogin() {
        if (username != null && clientManager != null) {
            return true;
        }
        sendError("Connectez-vous avant d'utiliser les groupes.");
        return false;
    }

    private void sendGroupList(String targetUsername) {
        JsonObject response = new JsonObject();
        JsonArray groups = new JsonArray();
        for (GroupRegistry.GroupSnapshot group :
                clientManager.getGroupRegistry().getGroupsFor(targetUsername)) {
            groups.add(groupToJson(group));
        }
        response.add("groups", groups);
        clientManager.sendToUser(targetUsername,
                new Packet(PacketType.GROUP_LIST,
                        gson.toJson(response).getBytes(StandardCharsets.UTF_8)));
    }

    private void sendGroupUpdate(GroupRegistry.GroupSnapshot group) {
        JsonObject payload = groupToJson(group);
        clientManager.broadcastToUsers(group.members(),
                new Packet(PacketType.GROUP_MEMBER_UPDATED,
                        gson.toJson(payload).getBytes(StandardCharsets.UTF_8)));
    }

    private static JsonObject groupToJson(GroupRegistry.GroupSnapshot group) {
        JsonObject response = new JsonObject();
        response.addProperty("groupId", group.groupId());
        response.addProperty("name", group.name());
        response.addProperty("owner", group.owner());
        JsonArray members = new JsonArray();
        for (String member : group.members()) {
            members.add(member);
        }
        response.add("members", members);
        return response;
    }

    private static JsonObject readJsonObject(Packet packet) {
        JsonElement element = gson.fromJson(
                new String(packet.getPayload(), StandardCharsets.UTF_8), JsonElement.class);
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException("Le paquet doit contenir un objet JSON.");
        }
        return element.getAsJsonObject();
    }

    private static String requiredString(JsonObject object, String field) {
        if (!object.has(field) || !object.get(field).isJsonPrimitive()
                || !object.get(field).getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Champ texte invalide : " + field);
        }
        String value = object.get(field).getAsString().trim();
        if (value.isBlank()) {
            throw new IllegalArgumentException("Champ texte vide : " + field);
        }
        return value;
    }

    private static int optionalInt(JsonObject object, String field, int defaultValue) {
        if (!object.has(field)) {
            return defaultValue;
        }
        if (!object.get(field).isJsonPrimitive()
                || !object.get(field).getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Champ numérique invalide : " + field);
        }
        return object.get(field).getAsInt();
    }

    private void sendJson(PacketType type, JsonObject payload) {
        send(new Packet(type, gson.toJson(payload).getBytes(StandardCharsets.UTF_8)));
    }

    private void handleCallRequest(Packet packet) {
        if (!requireLogin()) return;
        try {
            JsonObject request = readJsonObject(packet);
            String receiver = requiredString(request, "to");
            if (!clientManager.isConnected(receiver)) {
                throw new IllegalArgumentException("Utilisateur introuvable : " + receiver);
            }
            String mediaType = request.has("mediaType")
                    ? requiredString(request, "mediaType") : "AUDIO";
            CallRegistry.CallSnapshot call = clientManager.getCallRegistry()
                    .start(username, receiver, mediaType);
            JsonObject payload = callToJson(call);
            sendJson(PacketType.CALL_RINGING, payload);
            sendJsonToUser(receiver, PacketType.CALL_REQUEST, payload);
        } catch (RuntimeException e) {
            sendError("Démarrage de l'appel impossible : " + e.getMessage());
        }
    }

    private void handleCallAccept(Packet packet) {
        handleCallTransition(packet, PacketType.CALL_STARTED, true);
    }

    private void handleCallReject(Packet packet) {
        handleCallTransition(packet, PacketType.CALL_REJECTED, false);
    }

    private void handleCallTransition(Packet packet, PacketType responseType, boolean accepted) {
        if (!requireLogin()) return;
        try {
            String callId = requiredString(readJsonObject(packet), "callId");
            CallRegistry.CallSnapshot call = accepted
                    ? clientManager.getCallRegistry().accept(callId, username)
                    : clientManager.getCallRegistry().reject(callId, username);
            JsonObject payload = callToJson(call);
            if (accepted) {
                sendJsonToUser(call.caller(), responseType, payload);
                sendJson(responseType, payload);
            } else {
                sendJsonToUser(call.caller(), responseType, payload);
                sendJson(responseType, payload);
            }
        } catch (RuntimeException e) {
            sendError("Action sur l'appel impossible : " + e.getMessage());
        }
    }

    private void handleCallEnd(Packet packet) {
        if (!requireLogin()) return;
        try {
            String callId = requiredString(readJsonObject(packet), "callId");
            CallRegistry.CallSnapshot call = clientManager.getCallRegistry().end(callId, username);
            JsonObject payload = callToJson(call);
            String other = call.caller().equals(username) ? call.receiver() : call.caller();
            sendJsonToUser(other, PacketType.CALL_ENDED, payload);
            sendJson(PacketType.CALL_ENDED, payload);
        } catch (RuntimeException e) {
            sendError("Fin de l'appel impossible : " + e.getMessage());
        }
    }

    private void handleCallMedia(Packet packet) {
        if (!requireLogin()) return;
        try {
            CallMediaPacket media;
            try {
                media = CallMediaPacket.decode(packet.getPayload());
            } catch (IOException legacyPayload) {
                CallRegistry.CallSnapshot active = clientManager.getCallRegistry()
                        .getActiveCallForUser(username);
                if (active == null) throw legacyPayload;
                media = new CallMediaPacket(active.callId(), username, packet.getPayload());
            }
            if (!username.equals(media.from())) {
                throw new IllegalArgumentException("L'expéditeur média ne correspond pas à la session.");
            }
            CallRegistry.CallSnapshot call = clientManager.getCallRegistry().getCall(media.callId());
            if (!"ACTIVE".equals(call.status())) {
                throw new IllegalArgumentException("L'appel n'est pas actif.");
            }
            String other = clientManager.getCallRegistry().getOtherParticipant(media.callId(), username);
            if (packet.getType() == PacketType.VIDEO_DATA && !"VIDEO".equals(call.mediaType())) {
                throw new IllegalArgumentException("La vidéo est désactivée pour cet appel audio.");
            }
            clientManager.sendToUser(other, new Packet(packet.getType(), media.encode()));
        } catch (IOException | RuntimeException e) {
            sendError("Relais média d'appel impossible : " + e.getMessage());
        }
    }

    private static JsonObject callToJson(CallRegistry.CallSnapshot call) {
        JsonObject payload = new JsonObject();
        payload.addProperty("callId", call.callId());
        payload.addProperty("caller", call.caller());
        payload.addProperty("receiver", call.receiver());
        payload.addProperty("mediaType", call.mediaType());
        payload.addProperty("status", call.status());
        return payload;
    }

    private void handleMeetingStart(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String groupId = requiredString(request, "groupId");
            String mediaType = request.has("mediaType")
                    ? requiredString(request, "mediaType") : "VIDEO";
            GroupRegistry.GroupSnapshot group = clientManager.getGroupRegistry()
                    .getGroupForMember(groupId, username);
            MeetingRegistry.MeetingStart started = clientManager.getMeetingRegistry()
                    .start(groupId, username, mediaType, group.members());

            JsonObject hostPayload = meetingToJson(started.meeting());
            hostPayload.addProperty("token", started.token());
            hostPayload.addProperty("udpPort", clientManager.getMediaPort());
            sendJson(PacketType.MEETING_STARTED, hostPayload);

            JsonObject invitation = meetingToJson(started.meeting());
            for (String invitee : group.members()) {
                if (!invitee.equals(username)) {
                    clientManager.sendToUser(invitee,
                            new Packet(PacketType.MEETING_INVITE,
                                    gson.toJson(invitation).getBytes(StandardCharsets.UTF_8)));
                }
            }
        } catch (RuntimeException e) {
            sendError("Démarrage de la réunion impossible : " + e.getMessage());
        }
    }

    private void handleMeetingAccept(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String meetingId = requiredString(request, "meetingId");
            MeetingRegistry.MeetingSnapshot before = clientManager.getMeetingRegistry()
                    .getMeeting(meetingId);
            clientManager.getGroupRegistry().getGroupForMember(before.groupId(), username);
            MeetingRegistry.JoinResult joined = clientManager.getMeetingRegistry()
                    .accept(meetingId, username);

            JsonObject response = meetingToJson(joined.meeting());
            response.addProperty("token", joined.token());
            response.addProperty("udpPort", clientManager.getMediaPort());
            sendJson(PacketType.MEETING_JOINED, response);
            sendMeetingParticipants(joined.meeting());
        } catch (RuntimeException e) {
            sendError("Impossible de rejoindre la réunion : " + e.getMessage());
        }
    }

    private void handleMeetingReject(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String meetingId = requiredString(request, "meetingId");
            MeetingRegistry.MeetingSnapshot meeting = clientManager.getMeetingRegistry()
                    .getMeeting(meetingId);
            clientManager.getGroupRegistry().getGroupForMember(meeting.groupId(), username);
            String host = clientManager.getMeetingRegistry().reject(meetingId, username);

            JsonObject response = new JsonObject();
            response.addProperty("meetingId", meetingId);
            response.addProperty("username", username);
            sendJsonToUser(host, PacketType.MEETING_REJECTED, response);
        } catch (RuntimeException e) {
            sendError("Refus de l'invitation impossible : " + e.getMessage());
        }
    }

    private void handleMeetingLeave(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String meetingId = requiredString(request, "meetingId");
            MeetingRegistry.MeetingChange change = clientManager.getMeetingRegistry()
                    .leave(meetingId, username);
            if (change.ended()) {
                sendMeetingEnded(change.meeting());
            } else {
                sendMeetingParticipants(change.meeting());
            }
        } catch (RuntimeException e) {
            sendError("Impossible de quitter la réunion : " + e.getMessage());
        }
    }

    private void handleMeetingEnd(Packet packet) {
        if (!requireLogin()) {
            return;
        }

        try {
            JsonObject request = readJsonObject(packet);
            String meetingId = requiredString(request, "meetingId");
            MeetingRegistry.MeetingSnapshot ended = clientManager.getMeetingRegistry()
                    .end(meetingId, username);
            sendMeetingEnded(ended);
        } catch (RuntimeException e) {
            sendError("Impossible de terminer la réunion : " + e.getMessage());
        }
    }

    private void sendMeetingParticipants(MeetingRegistry.MeetingSnapshot meeting) {
        clientManager.broadcastToUsers(meeting.participants(),
                new Packet(PacketType.MEETING_PARTICIPANTS,
                        gson.toJson(meetingToJson(meeting)).getBytes(StandardCharsets.UTF_8)));
    }

    private void sendMeetingEnded(MeetingRegistry.MeetingSnapshot meeting) {
        sendMeetingEnded(meeting, null);
    }

    private void sendMeetingEnded(MeetingRegistry.MeetingSnapshot meeting, String extraRecipient) {
        JsonObject payload = meetingToJson(meeting);
        payload.addProperty("ended", true);
        ArrayList<String> recipients = new ArrayList<>(meeting.participants());
        for (String invitee : meeting.invited()) {
            if (!recipients.contains(invitee)) recipients.add(invitee);
        }
        if (extraRecipient != null && !recipients.contains(extraRecipient)) recipients.add(extraRecipient);
        clientManager.broadcastToUsers(recipients,
                new Packet(PacketType.MEETING_ENDED,
                        gson.toJson(payload).getBytes(StandardCharsets.UTF_8)));
    }

    private void sendMeetingChanges(
            java.util.List<MeetingRegistry.MeetingChange> changes, String removedMember) {
        for (MeetingRegistry.MeetingChange change : changes) {
            if (change.ended()) {
                sendMeetingEnded(change.meeting(), removedMember);
            } else {
                ArrayList<String> recipients = new ArrayList<>(change.meeting().participants());
                if (!recipients.contains(removedMember)) recipients.add(removedMember);
                clientManager.broadcastToUsers(recipients,
                        new Packet(PacketType.MEETING_PARTICIPANTS,
                                gson.toJson(meetingToJson(change.meeting()))
                                        .getBytes(StandardCharsets.UTF_8)));
            }
        }
    }

    private void sendJsonToUser(String targetUsername, PacketType type, JsonObject payload) {
        clientManager.sendToUser(targetUsername,
                new Packet(type, gson.toJson(payload).getBytes(StandardCharsets.UTF_8)));
    }

    private static JsonObject meetingToJson(MeetingRegistry.MeetingSnapshot meeting) {
        JsonObject payload = new JsonObject();
        payload.addProperty("meetingId", meeting.meetingId());
        payload.addProperty("groupId", meeting.groupId());
        payload.addProperty("host", meeting.host());
        payload.addProperty("mediaType", meeting.mediaType());
        payload.addProperty("ended", meeting.ended());
        JsonArray participants = new JsonArray();
        for (String participant : meeting.participants()) {
            participants.add(participant);
        }
        payload.add("participants", participants);
        JsonArray invited = new JsonArray();
        for (String invitee : meeting.invited()) {
            invited.add(invitee);
        }
        payload.add("invited", invited);
        return payload;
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

    public synchronized boolean send(Packet packet) {

        if (packet == null || !running || clientSocket.isClosed()) {
            return false;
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
            return true;

        } catch (IOException e) {
            System.out.println(
                    "Erreur lors de l'envoi : " + e.getMessage()
            );

            closeConnection();
            return false;
        }
    }

    public String getUsername() {
        return username;
    }

    public void closeConnection() {

        running = false;

        boolean wasRegistered = false;

        if (clientManager != null && username != null) {
            CallRegistry.CallSnapshot endedCall = clientManager.getCallRegistry().removeForUser(username);
            if (endedCall != null) {
                String other = endedCall.caller().equals(username)
                        ? endedCall.receiver() : endedCall.caller();
                sendJsonToUser(other, PacketType.CALL_ENDED, callToJson(endedCall));
            }
            for (MeetingRegistry.MeetingChange change :
                    clientManager.getMeetingRegistry().removeUser(username)) {
                if (change.ended()) {
                    sendMeetingEnded(change.meeting());
                } else {
                    sendMeetingParticipants(change.meeting());
                }
            }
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
