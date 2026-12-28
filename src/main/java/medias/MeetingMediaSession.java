package medias;

import reseau.ChatClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Connects the existing microphone/camera classes to a meeting's UDP transport. */
public final class MeetingMediaSession implements AutoCloseable {
    private final MeetingMediaClient transport;
    private final AudioCapture audioCapture = new AudioCapture();
    private final AudioPlayer audioPlayer = new AudioPlayer();
    private final VideoCapture videoCapture;
    private final Listener listener;
    private final AtomicBoolean audioRunning = new AtomicBoolean();
    private final AtomicBoolean videoRunning = new AtomicBoolean();
    private final AtomicBoolean playbackRunning = new AtomicBoolean();
    private final BlockingQueue<AudioFrame> playbackQueue = new ArrayBlockingQueue<>(50);
    private Thread audioThread;
    private Thread videoThread;
    private Thread playbackThread;

    /** Uses the same configured server host as the ChatClient TCP connection. */
    public MeetingMediaSession(ChatClient client, int udpPort, String meetingId,
                               String username, String token, Listener listener) {
        this(client, udpPort, meetingId, username, token, listener, new VideoCapture());
    }

    MeetingMediaSession(ChatClient client, int udpPort, String meetingId,
                        String username, String token, Listener listener, VideoCapture videoCapture) {
        this(resolveServerAddress(client), udpPort, meetingId, username, token, listener, videoCapture);
    }

    public MeetingMediaSession(InetAddress serverAddress, int udpPort, String meetingId,
                               String username, String token, Listener listener) {
        this(serverAddress, udpPort, meetingId, username, token, listener, new VideoCapture());
    }

    MeetingMediaSession(InetAddress serverAddress, int udpPort, String meetingId,
                        String username, String token, Listener listener, VideoCapture videoCapture) {
        this.listener = Objects.requireNonNull(listener);
        this.videoCapture = Objects.requireNonNull(videoCapture);
        this.transport = new MeetingMediaClient(serverAddress, udpPort, meetingId,
                username, token, new MeetingMediaClient.Listener() {
                    @Override
                    public void onAudio(String from, byte[] data) {
                        AudioFrame frame = new AudioFrame(from, data);
                        if (!playbackQueue.offer(frame)) {
                            playbackQueue.poll();
                            playbackQueue.offer(frame);
                        }
                        MeetingMediaSession.this.listener.onAudio(from, data);
                    }

                    @Override
                    public void onVideo(String from, byte[] data) {
                        MeetingMediaSession.this.listener.onVideo(from, data);
                    }

                    @Override
                    public void onError(IOException error) {
                        MeetingMediaSession.this.listener.onError(error);
                    }
                });
    }

    /** Starts the UDP endpoint; call after receiving MEETING_STARTED or MEETING_JOINED. */
    public void connect() throws IOException {
        transport.start();
        if (playbackRunning.compareAndSet(false, true)) {
            playbackThread = new Thread(this::playAudioLoop, "Meeting-AudioPlayback");
            playbackThread.setDaemon(true);
            playbackThread.start();
        }
    }

    public synchronized void startAudio() {
        if (!audioRunning.compareAndSet(false, true)) return;
        try {
            audioCapture.startCapture();
            audioThread = new Thread(this::captureAudioLoop, "Meeting-AudioCapture");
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
        if (!videoRunning.compareAndSet(false, true)) return;
        try {
            videoCapture.startCapture();
            videoThread = new Thread(this::captureVideoLoop, "Meeting-VideoCapture");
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
            byte[] data = audioCapture.captureAudio();
            if (data.length == 0) continue;
            try {
                transport.sendAudio(data);
            } catch (IOException | RuntimeException e) {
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
                transport.sendVideo(frame);
            } catch (IOException | RuntimeException e) {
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

    private void playAudioLoop() {
        while (playbackRunning.get() || !playbackQueue.isEmpty()) {
            try {
                AudioFrame frame = playbackQueue.take();
                audioPlayer.play(frame.data());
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
        transport.close();
        playbackRunning.set(false);
        playbackQueue.clear();
        if (playbackThread != null) playbackThread.interrupt();
        audioPlayer.stop();
        joinWorker(playbackThread);
        playbackThread = null;
    }

    public interface Listener {
        default void onAudio(String from, byte[] data) { }
        /** Local camera callback on the capture thread; dispatch JavaFX updates with Platform.runLater. */
        default void onLocalVideo(byte[] jpegFrame) { }
        /** Runs on the UDP receiver thread; JavaFX callers should dispatch through Platform.runLater. */
        default void onVideo(String from, byte[] jpegFrame) { }
        default void onError(Exception error) { }
    }

    private static InetAddress resolveServerAddress(ChatClient client) {
        Objects.requireNonNull(client, "ChatClient obligatoire.");
        try {
            return InetAddress.getByName(client.getServerAddress());
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Adresse du serveur média invalide.", e);
        }
    }

    private record AudioFrame(String from, byte[] data) { }
}
