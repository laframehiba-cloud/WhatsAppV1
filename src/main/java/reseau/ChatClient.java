
package reseau;

public class ChatClient {

    private ClientConnection connection;

    public void connect() {
        connection = new ClientConnection();
        connection.connect();
    }

    public void disconnect() {
        if (connection != null) {
            connection.disconnect();
        }
    }
}
