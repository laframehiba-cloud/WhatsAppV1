package reseau;

import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import com.google.gson.JsonParser;
import java.util.Set;
import java.util.HashSet;

public final class ThreeLoginSmokeTest {
    public static void main(String[] args) throws Exception {
        var dir = Files.createTempDirectory("whatsapp-three-login");
        var accounts = dir.resolve("accounts.properties");
        System.setProperty("whatsapp.accounts", accounts.toString());
        ChatServer server = new ChatServer(0, 0);
        Thread thread = new Thread(server::start);
        thread.setDaemon(true);
        thread.start();
        List<ChatClient> clients = new ArrayList<>();
        try {
            long deadline = System.currentTimeMillis() + 5000;
            while (server.getPort() <= 0 && thread.isAlive() && System.currentTimeMillis() < deadline)
                Thread.sleep(20);
            if (server.getPort() <= 0) throw new AssertionError("Server did not start");
            for (int i = 0; i < 3; i++) {
                ChatClient client = new ChatClient(server.getPort());
                clients.add(client);
                var reply = authenticate(client, "User" + i, "password-123", true);
                if (reply.getType() != PacketType.LOGIN_OK)
                    throw new AssertionError("Registration failed: " + payload(reply));
            }
            if (server.getClientManager().getClientCount() != 3)
                throw new AssertionError("Expected three connected users");
            ChatClient wrong = new ChatClient(server.getPort());
            clients.add(wrong);
            if (authenticate(wrong, "User0", "wrong-password", false).getType() != PacketType.ERROR)
                throw new AssertionError("Wrong password accepted");
            List<BlockingQueue<Packet>> updates = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                BlockingQueue<Packet> queue = new LinkedBlockingQueue<>();
                updates.add(queue);
                clients.get(i).addPacketListener(packet -> {
                    if (packet.getType() == PacketType.USER_LIST) queue.offer(packet);
                });
                clients.get(i).requestOnlineUsers();
            }
            for (var queue : updates) awaitUsers(queue, Set.of("User0", "User1", "User2"));
            clients.get(2).disconnect();
            awaitUsers(updates.get(0), Set.of("User0", "User1"));
            awaitUsers(updates.get(1), Set.of("User0", "User1"));
            System.out.println("Three-account login test passed.");
        } finally {
            clients.forEach(ChatClient::disconnect);
            server.stop();
            thread.join(2000);
            Files.deleteIfExists(accounts);
            Files.deleteIfExists(dir);
        }
    }

    private static void awaitUsers(BlockingQueue<Packet> queue, Set<String> expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Packet packet = queue.poll(1, TimeUnit.SECONDS);
            if (packet == null) continue;
            var array = JsonParser.parseString(payload(packet)).getAsJsonObject().getAsJsonArray("users");
            Set<String> actual = new HashSet<>();
            array.forEach(user -> actual.add(user.getAsString()));
            if (actual.equals(expected)) return;
        }
        throw new AssertionError("Online users did not update to " + expected);
    }

    private static String payload(Packet packet) {
        return new String(packet.getPayload(), StandardCharsets.UTF_8);
    }

    private static Packet authenticate(ChatClient client, String name, String password, boolean register)
            throws Exception {
        client.connect();
        CompletableFuture<Packet> result = new CompletableFuture<>();
        client.startListening(packet -> {
            if (packet.getType() == PacketType.LOGIN_OK || packet.getType() == PacketType.ERROR)
                result.complete(packet);
        });
        client.login(name, password, register);
        return result.get(30, TimeUnit.SECONDS);
    }
}
