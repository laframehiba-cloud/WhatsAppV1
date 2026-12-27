package reseau;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.List;

/** UDP relay that forwards authenticated meeting media only within its meeting. */
public final class MediaRelay implements AutoCloseable {

    private final MeetingRegistry meetingRegistry;
    private final int port;
    private volatile boolean running;
    private DatagramSocket socket;
    private Thread receiverThread;

    public MediaRelay(MeetingRegistry meetingRegistry, int port) {
        if (meetingRegistry == null || port < 0 || port > 65535) {
            throw new IllegalArgumentException("Configuration du relais invalide.");
        }
        this.meetingRegistry = meetingRegistry;
        this.port = port;
    }

    public synchronized void start() throws SocketException {
        if (running) {
            return;
        }
        socket = new DatagramSocket(port);
        running = true;
        receiverThread = new Thread(this::receiveLoop, "Meeting-MediaRelay");
        receiverThread.setDaemon(true);
        receiverThread.start();
    }

    public int getPort() {
        DatagramSocket current = socket;
        return current == null ? port : current.getLocalPort();
    }

    private void receiveLoop() {
        while (running) {
            byte[] buffer = new byte[MediaDatagram.MAX_DATAGRAM_SIZE + 1];
            DatagramPacket incoming = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(incoming);
                MediaDatagram datagram = MediaDatagram.decode(
                        incoming.getData(), incoming.getLength());
                InetSocketAddress source = new InetSocketAddress(
                        incoming.getAddress(), incoming.getPort());
                if (!meetingRegistry.authenticateAndBind(datagram.meetingId(),
                        datagram.username(), datagram.token(), source)) {
                    continue;
                }
                if (datagram.kind() == MediaDatagram.MediaKind.HELLO) {
                    continue;
                }

                byte[] raw = new byte[incoming.getLength()];
                System.arraycopy(incoming.getData(), incoming.getOffset(), raw, 0, raw.length);
                List<InetSocketAddress> recipients = meetingRegistry.getOtherEndpoints(
                        datagram.meetingId(), datagram.username());
                for (InetSocketAddress recipient : recipients) {
                    socket.send(new DatagramPacket(raw, raw.length,
                            recipient.getAddress(), recipient.getPort()));
                }
            } catch (IOException e) {
                if (running) {
                    System.err.println("Erreur du relais média UDP : " + e.getMessage());
                }
            } catch (RuntimeException e) {
                if (running) {
                    System.err.println("Datagramme média rejeté : " + e.getMessage());
                }
            }
        }
    }

    @Override
    public synchronized void close() {
        running = false;
        if (socket != null) {
            socket.close();
            socket = null;
        }
    }
}
