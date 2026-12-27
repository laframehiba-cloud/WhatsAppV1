package medias;

import reseau.MediaDatagram;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/** UDP media sender/receiver for credentials returned by the meeting TCP flow. */
public final class MeetingMediaClient implements AutoCloseable {
    private static final int MAX_FRAGMENT_DATA = 900;
    private static final int MAX_PENDING_ASSEMBLIES = 32;
    private static final int MAX_FRAME_SIZE = 2 * 1024 * 1024;
    private static final long ASSEMBLY_TTL_NANOS = 5_000_000_000L;

    private final InetSocketAddress server;
    private final String meetingId;
    private final String username;
    private final String token;
    private final Listener listener;
    private final AtomicLong sequence = new AtomicLong();
    private final Map<FrameKey, Assembly> assemblies = new HashMap<>();
    private volatile boolean running;
    private DatagramSocket socket;
    private Thread receiver;

    public MeetingMediaClient(InetAddress serverAddress, int udpPort, String meetingId,
                              String username, String token, Listener listener) {
        this.server = new InetSocketAddress(Objects.requireNonNull(serverAddress), udpPort);
        this.meetingId = Objects.requireNonNull(meetingId);
        this.username = Objects.requireNonNull(username);
        this.token = Objects.requireNonNull(token);
        this.listener = Objects.requireNonNull(listener);
    }

    public synchronized void start() throws SocketException {
        if (running) return;
        socket = new DatagramSocket();
        running = true;
        receiver = new Thread(this::receiveLoop, "Meeting-MediaClient-" + username);
        receiver.setDaemon(true);
        receiver.start();
        sendDatagram(new MediaDatagram(meetingId, username, token,
                MediaDatagram.MediaKind.HELLO, 0, 0, 1, new byte[0]));
    }

    public void sendAudio(byte[] data) throws IOException {
        send(MediaDatagram.MediaKind.AUDIO, data);
    }

    public void sendVideo(byte[] data) throws IOException {
        send(MediaDatagram.MediaKind.VIDEO, data);
    }

    private void send(MediaDatagram.MediaKind kind, byte[] data) throws IOException {
        Objects.requireNonNull(data);
        if (!running) throw new IllegalStateException("Le client média n'est pas démarré.");
        if (data.length == 0) throw new IllegalArgumentException("Une trame média ne peut pas être vide.");
        int count = Math.max(1, (data.length + MAX_FRAGMENT_DATA - 1) / MAX_FRAGMENT_DATA);
        if (count > 4096) throw new IllegalArgumentException("La trame média est trop volumineuse.");
        long frameSequence = sequence.incrementAndGet();
        for (int index = 0; index < count; index++) {
            int from = index * MAX_FRAGMENT_DATA;
            int to = Math.min(data.length, from + MAX_FRAGMENT_DATA);
            sendDatagram(new MediaDatagram(meetingId, username, token, kind,
                    frameSequence, index, count, Arrays.copyOfRange(data, from, to)));
        }
    }

    private void sendDatagram(MediaDatagram datagram) throws SocketException {
        if (socket == null || socket.isClosed()) throw new SocketException("Socket média fermé.");
        byte[] bytes = datagram.encode();
        try {
            socket.send(new DatagramPacket(bytes, bytes.length, server));
        } catch (IOException e) {
            throw new SocketException(e.getMessage());
        }
    }

    private void receiveLoop() {
        while (running) {
            byte[] buffer = new byte[MediaDatagram.MAX_DATAGRAM_SIZE + 1];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                MediaDatagram datagram = MediaDatagram.decode(packet.getData(), packet.getLength());
                if (!datagram.meetingId().equals(meetingId)
                        || datagram.username().equals(username)
                        || datagram.kind() == MediaDatagram.MediaKind.HELLO) continue;
                acceptFragment(datagram);
            } catch (IOException e) {
                if (running) listener.onError(e);
            }
        }
    }

    private synchronized void acceptFragment(MediaDatagram datagram) {
        long now = System.nanoTime();
        Iterator<Assembly> iterator = assemblies.values().iterator();
        while (iterator.hasNext()) {
            if (now - iterator.next().createdAt > ASSEMBLY_TTL_NANOS) iterator.remove();
        }
        FrameKey key = new FrameKey(datagram.username(), datagram.kind(), datagram.sequence());
        if (!assemblies.containsKey(key) && assemblies.size() >= MAX_PENDING_ASSEMBLIES) {
            FrameKey oldestKey = null;
            long oldestCreatedAt = Long.MAX_VALUE;
            for (Map.Entry<FrameKey, Assembly> entry : assemblies.entrySet()) {
                if (entry.getValue().createdAt < oldestCreatedAt) {
                    oldestCreatedAt = entry.getValue().createdAt;
                    oldestKey = entry.getKey();
                }
            }
            if (oldestKey != null) assemblies.remove(oldestKey);
        }
        Assembly assembly = assemblies.computeIfAbsent(key,
                ignored -> new Assembly(datagram.fragmentCount(), now));
        if (assembly.parts.length != datagram.fragmentCount()) {
            assemblies.remove(key);
            return;
        }
        int index = datagram.fragmentIndex();
        if (assembly.parts[index] == null) {
            assembly.parts[index] = datagram.data();
            assembly.received++;
            assembly.bytes += assembly.parts[index].length;
            if (assembly.bytes > MAX_FRAME_SIZE) {
                assemblies.remove(key);
                return;
            }
        }
        if (assembly.received == assembly.parts.length) {
            byte[] frame = new byte[assembly.bytes];
            int offset = 0;
            for (byte[] part : assembly.parts) {
                System.arraycopy(part, 0, frame, offset, part.length);
                offset += part.length;
            }
            assemblies.remove(key);
            if (datagram.kind() == MediaDatagram.MediaKind.AUDIO) {
                listener.onAudio(datagram.username(), frame);
            } else {
                listener.onVideo(datagram.username(), frame);
            }
        }
    }

    @Override
    public synchronized void close() {
        running = false;
        if (socket != null) socket.close();
        socket = null;
        assemblies.clear();
    }

    public interface Listener {
        void onAudio(String from, byte[] data);
        void onVideo(String from, byte[] data);
        default void onError(IOException error) { }
    }

    private record FrameKey(String username, MediaDatagram.MediaKind kind, long sequence) { }

    private static final class Assembly {
        private final byte[][] parts;
        private final long createdAt;
        private int received;
        private int bytes;
        private Assembly(int count, long createdAt) {
            parts = new byte[count][];
            this.createdAt = createdAt;
        }
    }
}
