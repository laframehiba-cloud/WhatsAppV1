
package reseau;

import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;

public class ChatServer {

    private final int port;
    private final int mediaPort;
    private final ClientManager clientManager;

    private volatile ServerSocket serverSocket;
    private volatile MediaRelay mediaRelay;
    private volatile boolean running;

    public ChatServer() {
        this(5000, 5001);
    }

    /** Creates a server with configurable ports, useful for local integration tests. */
    public ChatServer(int port, int mediaPort) {
        if (port < 0 || port > 65535 || mediaPort < 0 || mediaPort > 65535) {
            throw new IllegalArgumentException("Port serveur invalide.");
        }
        this.port = port;
        this.mediaPort = mediaPort;
        this.clientManager = new ClientManager();
    }

    public void start() {

        try {
            serverSocket = new ServerSocket(port);
            mediaRelay = new MediaRelay(clientManager.getMeetingRegistry(), mediaPort);
            mediaRelay.start();
            clientManager.setMediaPort(mediaRelay.getPort());
            running = true;

            System.out.println("Serveur démarré sur le port " + getPort());

            acceptClients();

        } catch (BindException e) {
            if (serverSocket == null) {
                System.out.println("Port TCP " + port + " déjà utilisé. "
                        + "Une autre instance du serveur écoute déjà sur ce port.");
            } else {
                System.out.println("Port UDP média " + mediaPort + " déjà utilisé. "
                        + "Une autre application utilise le port média.");
            }
        } catch (IOException e) {

            System.out.println("Erreur du serveur : " + e.getMessage());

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

        if (mediaRelay != null) {
            mediaRelay.close();
        }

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

    public int getPort() {
        return serverSocket == null ? port : serverSocket.getLocalPort();
    }

    public int getMediaPort() {
        return mediaRelay == null ? mediaPort : mediaRelay.getPort();
    }

    public static void main(String[] args) {
        ChatServer server = new ChatServer();
        server.start();
    }
}
