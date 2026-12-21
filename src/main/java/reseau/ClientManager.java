
package reseau;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ClientManager {

    private final ConcurrentHashMap<String, ClientHandler> clients =
            new ConcurrentHashMap<>();

    // Enregistrer un utilisateur connecté
    public void register(String username, ClientHandler handler) {

        if (username == null || username.isBlank() || handler == null) {
            throw new IllegalArgumentException(
                    "Nom d'utilisateur ou client invalide."
            );
        }

        clients.put(username, handler);

        System.out.println(username + " est connecté.");
    }

    // Supprimer un utilisateur déconnecté
    public void unregister(String username, ClientHandler handler) {

        if (username == null || handler == null) {
            return;
        }

        clients.remove(username, handler);

        System.out.println(username + " est déconnecté.");
    }

    // Envoyer un paquet à un utilisateur précis
    public boolean sendToUser(String username, Packet packet) {

        ClientHandler handler = clients.get(username);

        if (handler == null) {
            return false;
        }

        handler.send(packet);

        return true;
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
