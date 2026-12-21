
package reseau;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class ChatServer {

    private final int port;
    private final ClientManager clientManager;

    private ServerSocket serverSocket;
    private volatile boolean running;

    public ChatServer() {
        this.port = 5000;
        this.clientManager = new ClientManager();
    }

    public void start() {

        try {
            serverSocket = new ServerSocket(port);
            running = true;

            System.out.println("Serveur démarré sur le port " + port);

            acceptClients();

        } catch (IOException e) {

            if (running) {
                System.out.println(
                        "Erreur du serveur : " + e.getMessage()
                );
            }

        } finally {
            stop();
        }
    }

    private void acceptClients() {

        while (running) {

            try {
                Socket clientSocket = serverSocket.accept();

                System.out.println(
                        "Nouveau client connecté : "
                                + clientSocket.getInetAddress()
                );

                ClientHandler handler = new ClientHandler(
                        clientSocket,
                        clientManager
                );

                Thread thread = new Thread(handler);
                thread.start();

            } catch (IOException e) {

                if (running) {
                    System.out.println(
                            "Erreur lors de l'acceptation du client : "
                                    + e.getMessage()
                    );
                }
            }
        }
    }

    public void stop() {

        running = false;

        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }

        } catch (IOException e) {
            System.out.println(
                    "Erreur lors de l'arrêt du serveur : " + e.getMessage()
            );
        }

        System.out.println("Serveur arrêté.");
    }

    public ClientManager getClientManager() {
        return clientManager;
    }

    public static void main(String[] args) {
        ChatServer server = new ChatServer();
        server.start();
    }
}
