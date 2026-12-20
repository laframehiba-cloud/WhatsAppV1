
package reseau;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class ChatServer {

    private int port;
    private ServerSocket serverSocket;
    private boolean running;

    public ChatServer() {
        this.port = 5000;
    }

    public void start() {
        try {
            serverSocket = new ServerSocket(port);
            running = true;

            System.out.println("Serveur démarré sur le port " + port);

            acceptClients();

        } catch (IOException e) {
            System.out.println("Erreur du serveur : " + e.getMessage());
        }
    }

    public void acceptClients() {
        while (running) {
            try {
                Socket clientSocket = serverSocket.accept();

                System.out.println("Nouveau client connecté.");

                ClientHandler handler = new ClientHandler(clientSocket);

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
            System.out.println("Erreur lors de l'arrêt du serveur.");
        }
    }
}
