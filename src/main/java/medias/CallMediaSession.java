package medias;

import reseau.CallMediaPacket;
import reseau.ChatClient;
import reseau.Packet;
import reseau.PacketType;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Connects the existing capture/playback classes to a one-to-one ChatClient call. */
public final class CallMediaSession implements AutoCloseable {
    private final ChatClient client;
    private final String callId;
    private final String username;
    private final String mediaType;
    private final Listener listener;
    private final AudioCapture audioCapture = new AudioCapture();
    private final AudioPlayer audioPlayer = new AudioPlayer();
    private final VideoCapture videoCapture;
    private final AtomicBoolean audioRunning = new AtomicBoolean();
    private final AtomicBoolean videoRunning = new AtomicBoolean();
    private final AtomicBoolean playbackRunning = new AtomicBoolean();
    private final BlockingQueue<byte[]> playbackQueue = new ArrayBlockingQueue<>(50);
    private final Consumer<Packet> packetListener = this::handlePacket;
    private Thread audioThread;
    private Thread videoThread;
    private Thread playbackThread;

    public CallMediaSession(ChatClient client, String callId, String username,
                            String mediaType, Listener listener) {
        this(client, callId, username, mediaType, listener, new VideoCapture());
    }

    CallMediaSession(ChatClient client, String callId, String username,
                     String mediaType, Listener listener, VideoCapture videoCapture) {
        this.client = Objects.requireNonNull(client);
        this.callId = Objects.requireNonNull(callId);
        this.username = Objects.requireNonNull(username);
        this.mediaType = Objects.requireNonNull(mediaType).toUpperCase();
        this.listener = Objects.requireNonNull(listener);
        this.videoCapture = Objects.requireNonNull(videoCapture);
        if (!this.mediaType.equals("AUDIO") && !this.mediaType.equals("VIDEO")) {
            throw new IllegalArgumentException("Type d'appel invalide.");
        }
    }

    /** Registers receive handling; ChatClient starts its shared receive thread if needed. */
    public void start() {
        if (!client.isConnected()) throw new IllegalStateException("ChatClient non connecté.");
        client.addPacketListener(packetListener);
        if (playbackRunning.compareAndSet(false, true)) {
            playbackThread = new Thread(this::playAudioLoop, "Call-AudioPlayback-" + callId);
            playbackThread.setDaemon(true);
            playbackThread.start();
        }
    }

    public synchronized void startAudio() {
        if (!audioRunning.compareAndSet(false, true)) return;
        try {
            audioCapture.startCapture();
            audioThread = new Thread(this::captureAudioLoop, "Call-AudioCapture-" + callId);
            audioThread.setDaemon(true);
            audioThread.start();
        } catch (RuntimeException e) {
            audioRunning.set(false);
            listener.onError(e);
            throw e;
        }
    }

    public synchronized void stopAudio() {
        audioRunning.set(false);
        audioCapture.stopCapture();
        joinWorker(audioThread);
        audioThread = null;
    }

    public synchronized void startVideo() {
        if (!mediaType.equals("VIDEO")) throw new IllegalStateException("Cet appel est audio uniquement.");
        if (!videoRunning.compareAndSet(false, true)) return;
        try {
            videoCapture.startCapture();
            videoThread = new Thread(this::captureVideoLoop, "Call-VideoCapture-" + callId);
            videoThread.setDaemon(true);
            videoThread.start();
        } catch (RuntimeException e) {
            videoRunning.set(false);
            listener.onError(e);
            throw e;
        }
    }

    public synchronized void stopVideo() {
        videoRunning.set(false);
        joinWorker(videoThread);
        videoCapture.stopCapture();
        videoThread = null;
    }

    public boolean isVideoCapturing() {
        return videoCapture.isCapturing();
    }

    private void captureAudioLoop() {
        while (audioRunning.get()) {
            byte[] audio = audioCapture.captureAudio();
            if (audio.length == 0) continue;
            try {
                client.sendCallAudio(callId, username, audio);
            } catch (RuntimeException e) {
                if (audioRunning.get()) listener.onError(e);
                break;
            }
        }
        audioRunning.set(false);
    }

    private void captureVideoLoop() {
        while (videoRunning.get()) {
            byte[] frame = videoCapture.captureFrame();
            if (frame.length == 0) {
                if (!pauseVideoLoop()) break;
                continue;
            }
            try {
                listener.onLocalVideo(frame.clone());
            } catch (RuntimeException e) {
                listener.onError(e);
            }
            try {
                client.sendCallVideo(callId, username, frame);
            } catch (RuntimeException e) {
                if (videoRunning.get()) listener.onError(e);
                break;
            }
            if (!pauseVideoLoop()) break;
        }
        videoRunning.set(false);
    }

    private static boolean pauseVideoLoop() {
        try {
            Thread.sleep(33);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void handlePacket(Packet packet) {
        if (packet.getType() != PacketType.AUDIO_DATA && packet.getType() != PacketType.VIDEO_DATA) return;
        try {
            CallMediaPacket media = CallMediaPacket.decode(packet.getPayload());
            if (!media.callId().equals(callId) || media.from().equals(username)) return;
            if (packet.getType() == PacketType.AUDIO_DATA) {
                byte[] audio = media.data();
                if (!playbackQueue.offer(audio)) {
                    playbackQueue.poll();
                    playbackQueue.offer(audio);
                }
                listener.onAudio(media.from(), audio);
            } else if (mediaType.equals("VIDEO")) {
                listener.onVideo(media.from(), media.data());
            }
        } catch (Exception e) {
            listener.onError(e);
        }
    }

    private void playAudioLoop() {
        while (playbackRunning.get() || !playbackQueue.isEmpty()) {
            try {
                byte[] audio = playbackQueue.take();
                audioPlayer.play(audio);
            } catch (InterruptedException e) {
                if (!playbackRunning.get()) break;
            } catch (RuntimeException e) {
                listener.onError(e);
                playbackQueue.clear();
                playbackRunning.set(false);
                break;
            }
        }
    }

    private static void joinWorker(Thread worker) {
        if (worker == null || worker == Thread.currentThread()) return;
        worker.interrupt();
        try {
            worker.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public synchronized void close() {
        stopAudio();
        stopVideo();
        client.removePacketListener(packetListener);
        playbackRunning.set(false);
        playbackQueue.clear();
        if (playbackThread != null) playbackThread.interrupt();
        audioPlayer.stop();
        joinWorker(playbackThread);
        playbackThread = null;
    }

    public interface Listener {
        default void onAudio(String from, byte[] audio) { }
        /** Local camera callback on the capture thread; dispatch JavaFX updates with Platform.runLater. */
        default void onLocalVideo(byte[] jpegFrame) { }
        /** Runs on ChatClient's receiver thread; JavaFX callers should dispatch through Platform.runLater. */
        default void onVideo(String from, byte[] jpegFrame) { }
        default void onError(Exception error) { }
    }
}
