package medias;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import reseau.ChatClient;
import reseau.ChatServer;
import reseau.GroupRegistry;
import reseau.MediaRelay;
import reseau.MeetingRegistry;
import reseau.Packet;
import reseau.PacketType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Headless smoke checks for preview callbacks, video routing, and capture start/stop lifecycle. */
public final class VideoCallbackFlowSmokeTest {
    private static final int WAIT_SECONDS = 8;
    private static final byte[] FRAME = new byte[] {(byte) 0xff, (byte) 0xd8, 1, 2, 3, (byte) 0xff, (byte) 0xd9};

    public static void main(String[] args) throws Exception {
        testCallVideoCallbacksAndCaptureLifecycle();
        testThreeParticipantMeetingVideoRouting();
        testConfiguredHost();
        System.out.println("Video callback and routing smoke tests passed.");
    }

    private static void testCallVideoCallbacksAndCaptureLifecycle() throws Exception {
        Path accountDirectory = Files.createTempDirectory("whatsapp-call-video");
        System.setProperty("whatsapp.accounts", accountDirectory.resolve("accounts.properties").toString());
        RunningServer running = startServer();
        ChatClient alice = new ChatClient("127.0.0.1", running.server().getPort());
        ChatClient bob = new ChatClient("127.0.0.1", running.server().getPort());
        CallMediaSession aliceMedia = null;
        CallMediaSession bobMedia = null;
        try {
            BlockingQueue<Packet> alicePackets = authenticate(alice, "VideoAlice");
            BlockingQueue<Packet> bobPackets = authenticate(bob, "VideoBob");

            alice.startCall("VideoBob", "VIDEO");
            String callId = readString(await(alicePackets, PacketType.CALL_RINGING), "callId");
            await(bobPackets, PacketType.CALL_REQUEST);
            bob.acceptCall(callId);
            await(alicePackets, PacketType.CALL_STARTED);
            await(bobPackets, PacketType.CALL_STARTED);

            CountDownLatch localFirstFrame = new CountDownLatch(1);
            CountDownLatch localRestartFrame = new CountDownLatch(1);
            CountDownLatch remoteFrame = new CountDownLatch(1);
            AtomicInteger localFrames = new AtomicInteger();
            AtomicReference<Exception> error = new AtomicReference<>();
            FakeVideoCapture aliceCamera = new FakeVideoCapture();
            aliceMedia = new CallMediaSession(alice, callId, "VideoAlice", "VIDEO",
                    new CallMediaSession.Listener() {
                        @Override public void onLocalVideo(byte[] jpegFrame) {
                            if (jpegFrame.length == 0) return;
                            if (localFrames.incrementAndGet() == 1) localFirstFrame.countDown();
                            else localRestartFrame.countDown();
                        }
                        @Override public void onError(Exception exception) { error.compareAndSet(null, exception); }
                    }, aliceCamera);
            bobMedia = new CallMediaSession(bob, callId, "VideoBob", "VIDEO",
                    new CallMediaSession.Listener() {
                        @Override public void onVideo(String from, byte[] jpegFrame) {
                            if ("VideoAlice".equals(from) && sameFrame(jpegFrame)) remoteFrame.countDown();
                        }
                    }, new FakeVideoCapture());
            aliceMedia.start();
            bobMedia.start();

            aliceMedia.startVideo();
            await(localFirstFrame, "call local preview");
            await(remoteFrame, "call remote onVideo");
            aliceMedia.stopVideo();
            assertCaptureStopped(aliceMedia.isVideoCapturing(), aliceCamera, "call stopVideo");

            aliceMedia.startVideo();
            await(localRestartFrame, "call camera restart preview");
            aliceMedia.stopVideo();
            assertCaptureStopped(aliceMedia.isVideoCapturing(), aliceCamera, "call camera restart stop");
            if (aliceCamera.startCount.get() != 2 || aliceCamera.stopCount.get() != 2) {
                throw new AssertionError("Call camera was not opened and released once per on/off cycle.");
            }
            if (error.get() != null) throw new AssertionError("Call media callback failed", error.get());
            alice.endCall(callId);
        } finally {
            if (aliceMedia != null) aliceMedia.close();
            if (bobMedia != null) bobMedia.close();
            alice.disconnect();
            bob.disconnect();
            stopServer(running);
            deleteTree(accountDirectory);
        }
    }

    private static void testThreeParticipantMeetingVideoRouting() throws Exception {
        GroupRegistry groups = new GroupRegistry();
        GroupRegistry.GroupSnapshot group = groups.createGroup("MeetingAlice", "Video room");
        groups.addMember(group.groupId(), "MeetingAlice", "MeetingBob");
        groups.addMember(group.groupId(), "MeetingAlice", "MeetingCarol");
        MeetingRegistry meetings = new MeetingRegistry();
        MeetingRegistry.MeetingStart started = meetings.start(group.groupId(), "MeetingAlice",
                "VIDEO", groups.getMembers(group.groupId()));
        MeetingRegistry.JoinResult bobJoin = meetings.accept(started.meeting().meetingId(), "MeetingBob");
        MeetingRegistry.JoinResult carolJoin = meetings.accept(started.meeting().meetingId(), "MeetingCarol");

        MediaRelay relay = new MediaRelay(meetings, 0);
        relay.start();
        ChatClient configuredClient = new ChatClient("127.0.0.1", 5000);
        CountDownLatch aliceLocal = new CountDownLatch(1);
        CountDownLatch bobGetsAlice = new CountDownLatch(1);
        CountDownLatch carolGetsAlice = new CountDownLatch(1);
        CountDownLatch aliceGetsBob = new CountDownLatch(1);
        CountDownLatch carolGetsBob = new CountDownLatch(1);
        FakeVideoCapture aliceCamera = new FakeVideoCapture();
        FakeVideoCapture bobCamera = new FakeVideoCapture();
        MeetingMediaSession alice = new MeetingMediaSession(configuredClient, relay.getPort(),
                started.meeting().meetingId(), "MeetingAlice", started.token(),
                new MeetingMediaSession.Listener() {
                    @Override public void onAudio(String from, byte[] data) { }
                    @Override public void onLocalVideo(byte[] jpegFrame) { if (sameFrame(jpegFrame)) aliceLocal.countDown(); }
                    @Override public void onVideo(String from, byte[] jpegFrame) {
                        if ("MeetingBob".equals(from) && sameFrame(jpegFrame)) aliceGetsBob.countDown();
                    }
                }, aliceCamera);
        MeetingMediaSession bob = new MeetingMediaSession(configuredClient, relay.getPort(),
                started.meeting().meetingId(), "MeetingBob", bobJoin.token(),
                new MeetingMediaSession.Listener() {
                    @Override public void onAudio(String from, byte[] data) { }
                    @Override public void onVideo(String from, byte[] jpegFrame) {
                        if ("MeetingAlice".equals(from) && sameFrame(jpegFrame)) bobGetsAlice.countDown();
                    }
                }, bobCamera);
        MeetingMediaSession carol = new MeetingMediaSession(configuredClient, relay.getPort(),
                started.meeting().meetingId(), "MeetingCarol", carolJoin.token(),
                new MeetingMediaSession.Listener() {
                    @Override public void onAudio(String from, byte[] data) { }
                    @Override public void onVideo(String from, byte[] jpegFrame) {
                        if ("MeetingAlice".equals(from) && sameFrame(jpegFrame)) carolGetsAlice.countDown();
                        if ("MeetingBob".equals(from) && sameFrame(jpegFrame)) carolGetsBob.countDown();
                    }
                });
        try {
            alice.connect();
            bob.connect();
            carol.connect();
            awaitEndpoints(meetings, started.meeting().meetingId());
            alice.startVideo();
            await(aliceLocal, "meeting local preview");
            await(bobGetsAlice, "meeting Alice frame at Bob");
            await(carolGetsAlice, "meeting Alice frame at Carol");
            alice.stopVideo();
            assertCaptureStopped(alice.isVideoCapturing(), aliceCamera, "meeting Alice stopVideo");

            bob.startVideo();
            await(aliceGetsBob, "meeting Bob frame at Alice");
            await(carolGetsBob, "meeting Bob frame at Carol");
            bob.stopVideo();
            assertCaptureStopped(bob.isVideoCapturing(), bobCamera, "meeting Bob stopVideo");
        } finally {
            alice.close();
            bob.close();
            carol.close();
            relay.close();
        }
    }

    private static void testConfiguredHost() {
        String previous = System.getProperty("whatsapp.server.host");
        try {
            System.setProperty("whatsapp.server.host", "192.0.2.44");
            ChatClient client = new ChatClient();
            if (!"192.0.2.44".equals(client.getServerAddress()) || client.getServerPort() != 5000) {
                throw new AssertionError("ChatClient did not apply the configured remote host and default port.");
            }
        } finally {
            if (previous == null) System.clearProperty("whatsapp.server.host");
            else System.setProperty("whatsapp.server.host", previous);
        }
    }

    private static RunningServer startServer() throws Exception {
        ChatServer server = new ChatServer(0, 0);
        Thread thread = new Thread(server::start, "VideoCallback-Smoke-Server");
        thread.setDaemon(true);
        thread.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (server.getPort() == 0 && thread.isAlive() && System.nanoTime() < deadline) Thread.sleep(20);
        if (server.getPort() == 0) throw new AssertionError("Smoke test server did not start");
        return new RunningServer(server, thread);
    }

    private static void stopServer(RunningServer running) throws InterruptedException {
        running.server().stop();
        running.thread().join(2000);
    }

    private static BlockingQueue<Packet> authenticate(ChatClient client, String username) throws Exception {
        BlockingQueue<Packet> packets = new LinkedBlockingQueue<>();
        client.connect();
        client.startListening(packets::offer);
        client.login(username, "camera-test-password", true);
        await(packets, PacketType.LOGIN_OK);
        return packets;
    }

    private static Packet await(BlockingQueue<Packet> packets, PacketType type) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (System.nanoTime() < deadline) {
            Packet packet = packets.poll(250, TimeUnit.MILLISECONDS);
            if (packet == null) continue;
            if (packet.getType() == type) return packet;
            if (packet.getType() == PacketType.ERROR) {
                throw new AssertionError("Server error: " + new String(packet.getPayload(), StandardCharsets.UTF_8));
            }
        }
        throw new AssertionError("Timed out waiting for " + type);
    }

    private static void await(CountDownLatch latch, String name) throws Exception {
        if (!latch.await(WAIT_SECONDS, TimeUnit.SECONDS)) throw new AssertionError("Timed out waiting for " + name);
    }

    private static String readString(Packet packet, String field) {
        JsonObject json = JsonParser.parseString(new String(packet.getPayload(), StandardCharsets.UTF_8))
                .getAsJsonObject();
        return json.get(field).getAsString();
    }

    private static boolean sameFrame(byte[] candidate) {
        return java.util.Arrays.equals(FRAME, candidate);
    }

    private static void awaitEndpoints(MeetingRegistry meetings, String meetingId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (meetings.getOtherEndpoints(meetingId, "MeetingAlice").size() == 2) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Meeting UDP endpoints did not bind");
    }

    private static void assertCaptureStopped(boolean capturing, FakeVideoCapture camera, String phase) {
        if (capturing || camera.capturing || camera.stopCount.get() == 0) {
            throw new AssertionError("Video source was not released after " + phase);
        }
    }

    private static void deleteTree(Path directory) throws Exception {
        if (!Files.exists(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private record RunningServer(ChatServer server, Thread thread) { }

    private static final class FakeVideoCapture extends VideoCapture {
        private volatile boolean capturing;
        private final AtomicInteger startCount = new AtomicInteger();
        private final AtomicInteger stopCount = new AtomicInteger();

        @Override public synchronized void startCapture() {
            capturing = true;
            startCount.incrementAndGet();
        }

        @Override public synchronized byte[] captureFrame() {
            if (!capturing) return new byte[0];
            try { Thread.sleep(8); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return FRAME.clone();
        }

        @Override public synchronized void stopCapture() {
            if (capturing) stopCount.incrementAndGet();
            capturing = false;
        }

        @Override public synchronized boolean isCapturing() {
            return capturing;
        }
    }
}
