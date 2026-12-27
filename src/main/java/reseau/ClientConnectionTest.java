
package reseau;

import java.nio.charset.StandardCharsets;

public class ClientConnectionTest {

    public static void main(String[] args) {

        ClientConnection client = new ClientConnection();

        try {
            // 1. Connexion au serveur
            client.connect();

            // 2. Préparer les données LOGIN en JSON
            String json = "{\"username\":\"hiba\"}";

            // 3. Transformer le JSON en tableau d'octets
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);

            // 4. Créer le paquet LOGIN
            Packet loginPacket = new Packet(
                    PacketType.LOGIN,
                    payload
            );

            // 5. Envoyer le paquet au serveur
            client.send(loginPacket);

            System.out.println("Paquet LOGIN envoyé au serveur.");

            // 6. Attendre la réponse du serveur
            Packet response = client.receive();

            System.out.println(
                    "Réponse du serveur : " + response.getType()
            );

            String responseJson = new String(
                    response.getPayload(),
                    StandardCharsets.UTF_8
            );

            System.out.println("Contenu : " + responseJson);

        } catch (RuntimeException e) {

            System.out.println(
                    "Échec du test : " + e.getMessage()
            );

        } finally {
            client.disconnect();
        }
    }
}
