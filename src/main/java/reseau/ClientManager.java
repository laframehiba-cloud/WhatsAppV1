
package reseau;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ClientManager {
    private final AccountStore accounts = new AccountStore();

    AccountStore accounts() { return accounts; }

    private final ConcurrentHashMap<String, ClientHandler> clients =
            new ConcurrentHashMap<>();
    private long presenceVersion;

    record Presence(long version, List<String> users) { }

    synchronized Presence presence() {
        return new Presence(presenceVersion, new ArrayList<>(clients.keySet()));
    }
    private final GroupRegistry groupRegistry = new GroupRegistry();
    private final MeetingRegistry meetingRegistry = new MeetingRegistry();
    private final CallRegistry callRegistry = new CallRegistry();
    private volatile int mediaPort = 5001;

    // Enregistrer un utilisateur connecté
    public void register(String username, ClientHandler handler) {

        if (username == null || username.isBlank() || handler == null) {
            throw new IllegalArgumentException(
                    "Nom d'utilisateur ou client invalide."
            );
        }

        if (!registerIfAbsent(username, handler)) {
            throw new IllegalStateException("Ce nom d'utilisateur est déjà utilisé.");
        }

        System.out.println(username + " est connecté.");
    }

    /** Atomically registers a username only when it is not already connected. */
    public synchronized boolean registerIfAbsent(String username, ClientHandler handler) {
        if (username == null || username.isBlank() || handler == null) {
            throw new IllegalArgumentException(
                    "Nom d'utilisateur ou client invalide."
            );
        }
        boolean registered = clients.putIfAbsent(username, handler) == null;
        if (registered) presenceVersion++;
        return registered;
    }

    // Supprimer un utilisateur déconnecté
    public synchronized void unregister(String username, ClientHandler handler) {

        if (username == null || handler == null) {
            return;
        }

        if (clients.remove(username, handler)) presenceVersion++;

        System.out.println(username + " est déconnecté.");
    }

    // Envoyer un paquet à un utilisateur précis
    public boolean sendToUser(String username, Packet packet) {

        ClientHandler handler = clients.get(username);

        if (handler == null) {
            return false;
        }

        return handler.send(packet);
    }

    // Envoyer un paquet à tous les utilisateurs connectés
    public void broadcast(Packet packet) {

        if (packet == null) {
            return;
        }

        for (ClientHandler handler : clients.values()) {
            handler.send(packet);
        }
    }

    public void broadcastToUsers(List<String> usernames, Packet packet) {
        if (usernames == null || packet == null) {
            return;
        }
        for (String username : usernames) {
            sendToUser(username, packet);
        }
    }

    public GroupRegistry getGroupRegistry() {
        return groupRegistry;
    }

    public MeetingRegistry getMeetingRegistry() {
        return meetingRegistry;
    }

    public CallRegistry getCallRegistry() {
        return callRegistry;
    }

    public int getMediaPort() {
        return mediaPort;
    }

    void setMediaPort(int mediaPort) {
        this.mediaPort = mediaPort;
    }

    // Récupérer la liste des utilisateurs connectés
    public List<String> getConnectedUsers() {

        return new ArrayList<>(clients.keySet());
    }

    // Vérifier si un utilisateur est connecté
    public boolean isConnected(String username) {

        return username != null && clients.containsKey(username);
    }

    // Nombre d'utilisateurs connectés
    public int getClientCount() {

        return clients.size();
    }
}
