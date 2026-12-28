package reseau;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Local end-to-end check of message delivery and sender confirmation. */
public final class MessageFlowSmokeTest {
    public static void main(String[] args) throws Exception {
        java.nio.file.Path directory = java.nio.file.Files.createTempDirectory("whatsapp-message-test");
        java.nio.file.Path accounts = directory.resolve("accounts.properties");
        System.setProperty("whatsapp.accounts", accounts.toString());
        ChatServer server = new ChatServer(0, 0);
        Thread thread = new Thread(server::start);
        thread.setDaemon(true);
        thread.start();
        try {
            long deadline = System.currentTimeMillis() + 5000;
            while (server.getPort() <= 0 && thread.isAlive() && System.currentTimeMillis() < deadline)
                Thread.sleep(20);
            if (server.getPort() <= 0) throw new AssertionError("Server did not start");
            try (Peer alice = new Peer(server.getPort()); Peer bob = new Peer(server.getPort())) {
                alice.login("Alice");
                bob.login("Bob");
                JsonObject message = new JsonObject();
                message.addProperty("to", "Bob");
                message.addProperty("content", "hi");
                message.addProperty("clientMessageId", "test-1");
                alice.send(PacketType.TEXT_MESSAGE, message);
                JsonObject received = bob.await(PacketType.TEXT_MESSAGE);
                JsonObject result = alice.await(PacketType.MESSAGE_RESULT);
                if (!"hi".equals(received.get("content").getAsString())
                        || !"Alice".equals(received.get("from").getAsString())
                        || !result.get("sent").getAsBoolean()
                        || !"test-1".equals(result.get("clientMessageId").getAsString()))
                    throw new AssertionError("Delivery or confirmation failed");
                message.addProperty("to", "Missing");
                message.addProperty("clientMessageId", "test-2");
                alice.send(PacketType.TEXT_MESSAGE, message);
                if (alice.await(PacketType.MESSAGE_RESULT).get("sent").getAsBoolean())
                    throw new AssertionError("Offline recipient should fail");
            }
            System.out.println("Message flow smoke test passed.");
        } finally {
            server.stop();
            thread.join(2000);
            java.nio.file.Files.deleteIfExists(accounts);
            java.nio.file.Files.deleteIfExists(directory);
        }
    }

    private static final class Peer implements AutoCloseable {
        private final Socket socket;
        private final DataInputStream input;
        private final DataOutputStream output;
        Peer(int port) throws Exception {
            socket = new Socket("localhost", port);
            socket.setSoTimeout(5000);
            input = new DataInputStream(socket.getInputStream());
            output = new DataOutputStream(socket.getOutputStream());
        }
        void login(String name) throws Exception {
            JsonObject body = new JsonObject();
            body.addProperty("username", name);
            body.addProperty("password", "test-password-123");
            body.addProperty("register", true);
            send(PacketType.LOGIN, body);
            await(PacketType.USER_LIST);
        }
        void send(PacketType type, JsonObject body) throws Exception {
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            output.writeUTF(type.name());
            output.writeInt(bytes.length);
            output.write(bytes);
            output.flush();
        }
        JsonObject await(PacketType expected) throws Exception {
            for (int i = 0; i < 100; i++) {
                PacketType type = PacketType.valueOf(input.readUTF());
                byte[] bytes = new byte[input.readInt()];
                input.readFully(bytes);
                if (type == expected)
                    return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
                if (type == PacketType.ERROR) throw new AssertionError(new String(bytes, StandardCharsets.UTF_8));
            }
            throw new AssertionError("Missing " + expected);
        }
        public void close() throws Exception { socket.close(); }
    }
}
