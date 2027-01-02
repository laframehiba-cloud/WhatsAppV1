package reseau;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Run with a Java 21+ classpath containing the project classes and Gson. */
public final class ChatServerSmokeTest {
    public static void main(String[] args) throws Exception {
        var directory = Files.createTempDirectory("whatsapp-server-smoke");
        var accounts = directory.resolve("accounts.properties");
        System.setProperty("whatsapp.accounts", accounts.toString());
        ChatServer server = new ChatServer(0, 0);
        Thread serverThread = new Thread(server::start, "SmokeTest-Server");
        serverThread.setDaemon(true);
        serverThread.start();
        try {
            long deadline = System.currentTimeMillis() + 5000;
            while (server.getPort() <= 0 && serverThread.isAlive()
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            if (server.getPort() <= 0) throw new AssertionError("Server did not start");
            try (Peer alice = new Peer(server.getPort());
                 Peer bob = new Peer(server.getPort());
                 Peer duplicate = new Peer(server.getPort())) {
                alice.login("Alice", true);
                bob.login("Bob", true);
                duplicate.login("Alice", false);
                duplicate.await(PacketType.ERROR);

                alice.send(PacketType.GROUP_CREATE, "name", "Test group");
                String groupId = alice.await(PacketType.GROUP_CREATED).get("groupId").getAsString();
                alice.send(PacketType.GROUP_ADD_MEMBER, "groupId", groupId, "username", "Bob");
                bob.await(PacketType.GROUP_LIST);
                alice.send(PacketType.GROUP_MESSAGE, "groupId", groupId, "content", "Hello");
                JsonObject message = bob.await(PacketType.GROUP_MESSAGE);
                if (!"Hello".equals(message.get("content").getAsString())) {
                    throw new AssertionError("Incorrect group message");
                }
                bob.send(PacketType.GROUP_HISTORY_REQUEST, "groupId", groupId);
                if (bob.await(PacketType.GROUP_HISTORY).getAsJsonArray("messages").size() != 1) {
                    throw new AssertionError("Missing group history");
                }

                alice.send(PacketType.CALL_REQUEST, "to", "Bob", "mediaType", "AUDIO");
                String callId = alice.await(PacketType.CALL_RINGING).get("callId").getAsString();
                bob.await(PacketType.CALL_REQUEST);
                bob.send(PacketType.CALL_ACCEPT, "callId", callId);
                alice.await(PacketType.CALL_STARTED);
                bob.await(PacketType.CALL_STARTED);
                bob.send(PacketType.CALL_END, "callId", callId);
                alice.await(PacketType.CALL_ENDED);
                bob.await(PacketType.CALL_ENDED);

                alice.send(PacketType.MEETING_START, "groupId", groupId, "mediaType", "AUDIO");
                String meetingId = alice.await(PacketType.MEETING_STARTED).get("meetingId").getAsString();
                bob.await(PacketType.MEETING_INVITE);
                bob.send(PacketType.MEETING_ACCEPT, "meetingId", meetingId);
                bob.await(PacketType.MEETING_JOINED);
                alice.send(PacketType.MEETING_END, "meetingId", meetingId);
                bob.await(PacketType.MEETING_ENDED);
            }
            System.out.println("Chat server smoke test passed.");
        } finally {
            server.stop();
            serverThread.join(2000);
            Files.deleteIfExists(accounts);
            Files.deleteIfExists(directory);
        }
    }

    private static final class Peer implements AutoCloseable {
        private final Socket socket;
        private final DataInputStream input;
        private final DataOutputStream output;

        Peer(int port) throws IOException {
            socket = new Socket("localhost", port);
            socket.setSoTimeout(5000);
            input = new DataInputStream(socket.getInputStream());
            output = new DataOutputStream(socket.getOutputStream());
        }

        void login(String username, boolean register) throws IOException {
            JsonObject body = new JsonObject();
            body.addProperty("username", username);
            body.addProperty("password", "smoke-test-password");
            body.addProperty("register", register);
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            output.writeUTF(PacketType.LOGIN.name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();
            if (register) await(PacketType.LOGIN_OK);
        }

        void send(PacketType type, String... fields) throws IOException {
            JsonObject body = new JsonObject();
            for (int i = 0; i < fields.length; i += 2) body.addProperty(fields[i], fields[i + 1]);
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            output.writeUTF(type.name());
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();
        }

        JsonObject await(PacketType expected) throws IOException {
            for (int i = 0; i < 100; i++) {
                PacketType type = PacketType.valueOf(input.readUTF());
                int length = input.readInt();
                if (length < 0 || length > 10_000_000) throw new IOException("Invalid packet size");
                byte[] payload = new byte[length];
                input.readFully(payload);
                JsonObject body = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                if (type == expected) return body;
                if (type == PacketType.ERROR) throw new AssertionError("Server error: " + body);
            }
            throw new AssertionError("Did not receive " + expected);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
