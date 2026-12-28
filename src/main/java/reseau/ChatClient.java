
package reseau;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class ChatClient {

    private static final Gson gson = new Gson();

    private ClientConnection connection;
    private Thread receiveThread;
    private volatile boolean listening;
    private volatile String username;
    private final CopyOnWriteArrayList<Consumer<Packet>> packetListeners =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Consumer<RuntimeException>> disconnectListeners =
            new CopyOnWriteArrayList<>();

    private final String serverAddress;
    private final int port;

    public ChatClient() {
        this(configuredServerAddress(), configuredServerPort());
    }

    public ChatClient(int port) {
        this(configuredServerAddress(), port);
    }

    public ChatClient(String serverAddress, int port) {
        if (serverAddress == null || serverAddress.isBlank()) {
            throw new IllegalArgumentException("L'adresse du serveur est obligatoire.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Le port du serveur doit être compris entre 1 et 65535.");
        }
        this.serverAddress = serverAddress.trim();
        this.port = port;
        connection = new ClientConnection(this.serverAddress, port);
    }

    // Connexion au serveur
    public void connect() {

        if (connection == null || !connection.isConnected()) {
            connection = new ClientConnection(serverAddress, port);
            connection.connect();
        }
    }

    public String getServerAddress() {
        return serverAddress;
    }

    public int getServerPort() {
        return port;
    }

    private static String configuredServerAddress() {
        String address = System.getProperty("whatsapp.server.host");
        if (address == null || address.isBlank()) {
            address = System.getenv("WHATSAPP_SERVER_HOST");
        }
        return address == null || address.isBlank() ? "localhost" : address.trim();
    }

    private static int configuredServerPort() {
        String configured = System.getProperty("whatsapp.server.port");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("WHATSAPP_SERVER_PORT");
        }
        if (configured == null || configured.isBlank()) return 5000;
        try {
            return Integer.parseInt(configured.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Port WhatsApp invalide : " + configured, e);
        }
    }

    public void login(String username) {
        login(username, "", false);
    }

    public void login(String username, String password, boolean register) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Le nom d'utilisateur est obligatoire.");
        }
        String normalized = username.trim();
        JsonObject request = new JsonObject();
        request.addProperty("username", normalized);
        request.addProperty("password", password);
        request.addProperty("register", register);
        this.username = normalized;
        sendJson(PacketType.LOGIN, request);
    }

    public String getUsername() {
        return username;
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

    public void createGroup(String name) {
        JsonObject request = new JsonObject();
        request.addProperty("name", name);
        sendJson(PacketType.GROUP_CREATE, request);
    }

    public void requestGroups() {
        send(new Packet(PacketType.GROUP_LIST_REQUEST, new byte[0]));
    }

    public void requestOnlineUsers() {
        send(new Packet(PacketType.USER_LIST_REQUEST, new byte[0]));
    }

    public void addGroupMember(String groupId, String username) {
        JsonObject request = new JsonObject();
        request.addProperty("groupId", groupId);
        request.addProperty("username", username);
        sendJson(PacketType.GROUP_ADD_MEMBER, request);
    }

    public void removeGroupMember(String groupId, String username) {
        JsonObject request = new JsonObject();
        request.addProperty("groupId", groupId);
        request.addProperty("username", username);
        sendJson(PacketType.GROUP_REMOVE_MEMBER, request);
    }

    public void sendGroupMessage(String groupId, String content) {
        JsonObject request = new JsonObject();
        request.addProperty("groupId", groupId);
        request.addProperty("content", content);
        sendJson(PacketType.GROUP_MESSAGE, request);
    }

    public void requestGroupHistory(String groupId, int offset, int limit) {
        JsonObject request = new JsonObject();
        request.addProperty("groupId", groupId);
        request.addProperty("offset", offset);
        request.addProperty("limit", limit);
        sendJson(PacketType.GROUP_HISTORY_REQUEST, request);
    }

    public void startMeeting(String groupId, String mediaType) {
        JsonObject request = new JsonObject();
        request.addProperty("groupId", groupId);
        request.addProperty("mediaType", mediaType);
        sendJson(PacketType.MEETING_START, request);
    }

    /** Accepting an invite also joins the meeting and returns UDP credentials. */
    public void acceptMeeting(String meetingId) {
        sendMeetingRequest(PacketType.MEETING_ACCEPT, meetingId);
    }

    public void rejectMeeting(String meetingId) {
        sendMeetingRequest(PacketType.MEETING_REJECT, meetingId);
    }

    public void leaveMeeting(String meetingId) {
        sendMeetingRequest(PacketType.MEETING_LEAVE, meetingId);
    }

    public void endMeeting(String meetingId) {
        sendMeetingRequest(PacketType.MEETING_END, meetingId);
    }

    public void startCall(String recipient, String mediaType) {
        JsonObject request = new JsonObject();
        request.addProperty("to", recipient);
        request.addProperty("mediaType", mediaType);
        sendJson(PacketType.CALL_REQUEST, request);
    }

    public void acceptCall(String callId) {
        sendCallRequest(PacketType.CALL_ACCEPT, callId);
    }

    public void rejectCall(String callId) {
        sendCallRequest(PacketType.CALL_REJECT, callId);
    }

    public void endCall(String callId) {
        sendCallRequest(PacketType.CALL_END, callId);
    }

    /** username must be the username used to authenticate this client connection. */
    public void sendCallAudio(String callId, String username, byte[] audio) {
        send(new Packet(PacketType.AUDIO_DATA,
                new CallMediaPacket(callId, username, audio).encode()));
    }

    public void sendCallAudio(String callId, byte[] audio) {
        sendCallAudio(callId, requireUsername(), audio);
    }

    /** username must be the username used to authenticate this client connection. */
    public void sendCallVideo(String callId, String username, byte[] frame) {
        send(new Packet(PacketType.VIDEO_DATA,
                new CallMediaPacket(callId, username, frame).encode()));
    }

    public void sendCallVideo(String callId, byte[] frame) {
        sendCallVideo(callId, requireUsername(), frame);
    }

    private String requireUsername() {
        if (username == null) throw new IllegalStateException("Client non authentifié.");
        return username;
    }

    private void sendCallRequest(PacketType type, String callId) {
        JsonObject request = new JsonObject();
        request.addProperty("callId", callId);
        sendJson(type, request);
    }

    private void sendMeetingRequest(PacketType type, String meetingId) {
        JsonObject request = new JsonObject();
        request.addProperty("meetingId", meetingId);
        sendJson(type, request);
    }

    private void sendJson(PacketType type, JsonObject request) {
        send(new Packet(type, gson.toJson(request).getBytes(StandardCharsets.UTF_8)));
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

        packetListeners.addIfAbsent(onPacketReceived);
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
                    for (Consumer<Packet> listener : packetListeners) {
                        try {
                            listener.accept(packet);
                        } catch (RuntimeException listenerError) {
                            System.err.println("Erreur dans un gestionnaire de paquet : "
                                    + listenerError.getMessage());
                        }
                    }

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

    /** Registers an additional packet consumer and starts the receiver if needed. */
    public void addPacketListener(Consumer<Packet> listener) {
        if (listener == null) throw new IllegalArgumentException("Le gestionnaire est obligatoire.");
        packetListeners.addIfAbsent(listener);
        if (!listening) startListening(packet -> { });
    }

    public void removePacketListener(Consumer<Packet> listener) {
        packetListeners.remove(listener);
    }

    public void addDisconnectListener(Consumer<RuntimeException> listener) {
        disconnectListeners.addIfAbsent(java.util.Objects.requireNonNull(listener));
    }

    public void removeDisconnectListener(Consumer<RuntimeException> listener) {
        disconnectListeners.remove(listener);
    }

    // Arrêter l'écoute
    public void stopListening() {
        listening = false;
    }

    // Déconnexion
    public void disconnect() {

        stopListening();
        packetListeners.clear();
        disconnectListeners.clear();

        if (connection != null) {
            connection.disconnect();
        }
    }

    // Vérifier la connexion
    public boolean isConnected() {
        return connection != null && connection.isConnected();
    }
}
