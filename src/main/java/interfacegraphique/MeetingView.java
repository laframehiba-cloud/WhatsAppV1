package interfacegraphique;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;
import medias.MeetingMediaSession;
import medias.VideoPlayer;
import reseau.ChatClient;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Meeting lobby and live participant stage. All public UI methods run on the FX thread. */
public final class MeetingView extends BorderPane {
    private final ChatClient client;
    private final String username;
    private final String meetingId;
    private final String host;
    private final String mediaType;
    private final Runnable returnToChat;
    private final ExecutorService mediaExecutor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Meeting-Media-Control");
        thread.setDaemon(true);
        return thread;
    });
    private final TilePane tiles = new TilePane(12, 12);
    private final Label status = new Label();
    private final Label timer = new Label("00:00");
    private final HBox actions = new HBox(10);
    private final Map<String, ParticipantTile> participants = new LinkedHashMap<>();
    private final Button micButton = new Button();
    private final Button cameraButton = new Button();
    private volatile MeetingMediaSession media;
    private volatile boolean closed;
    private boolean live;
    private boolean joining;
    private boolean micOn;
    private boolean cameraOn;
    private boolean changingDevice;
    private Timeline clock;
    private PauseTransition joinTimeout;
    private long startedAt;

    public MeetingView(ChatClient client, String username, String meetingId, String groupName,
                       String host, String mediaType, List<String> members, Runnable returnToChat) {
        this.client = client;
        this.username = username;
        this.meetingId = meetingId;
        this.host = host;
        this.mediaType = mediaType;
        this.returnToChat = returnToChat;
        setStyle("-fx-background-color: #1c2340; -fx-font-family: 'Segoe UI';");
        Label title = new Label(groupName);
        title.setStyle("-fx-text-fill: white; -fx-font-size: 23px; -fx-font-weight: bold;");
        status.setStyle("-fx-text-fill: #c3c9e0; -fx-font-size: 13px;");
        timer.setStyle("-fx-text-fill: white; -fx-font-size: 15px; -fx-font-weight: bold;");
        timer.setVisible(false);
        timer.managedProperty().bind(timer.visibleProperty());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(12, new VBox(3, title, status), spacer, timer);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(18, 24, 18, 24));
        setTop(header);

        tiles.setAlignment(Pos.CENTER);
        tiles.setPadding(new Insets(20));
        tiles.setPrefTileWidth(230);
        tiles.setPrefTileHeight(165);
        ScrollPane scroll = new ScrollPane(tiles);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setStyle("-fx-background: #1c2340; -fx-background-color: #1c2340; -fx-border-color: transparent;");
        setCenter(scroll);
        actions.setAlignment(Pos.CENTER);
        actions.setPadding(new Insets(18, 16, 22, 16));
        setBottom(actions);
        updateParticipants(members);
        showLobby();
    }

    public String meetingId() { return meetingId; }
    public boolean isJoining() { return joining; }

    private void showLobby() {
        live = false;
        status.setText("Meeting ready to join · " + ("VIDEO".equals(mediaType) ? "Video" : "Audio"));
        Button join = pill("Join meeting", "#23875a");
        Button decline = pill("Not now", "#46506c");
        join.setOnAction(event -> {
            joining = true;
            join.setDisable(true);
            decline.setDisable(true);
            status.setText("Joining meeting...");
            joinTimeout = new PauseTransition(Duration.seconds(20));
            joinTimeout.setOnFinished(e -> joinFailed("The server did not confirm the request."));
            joinTimeout.play();
            mediaExecutor.execute(() -> {
                try { client.acceptMeeting(meetingId); }
                catch (RuntimeException e) { Platform.runLater(() -> {
                    joinFailed(e.getMessage());
                }); }
            });
        });
        decline.setOnAction(event -> closeMeeting("reject"));
        actions.getChildren().setAll(join, decline);
    }

    public void joinFailed(String message) {
        if (!joining || closed) return;
        if (joinTimeout != null) joinTimeout.stop();
        joining = false;
        showLobby();
        status.setText("Could not join: " + message);
    }

    /** Called after the server provides the participant's UDP credentials. */
    public void activate(String token, int udpPort, List<String> names) {
        if (closed || live || token == null) return;
        if (joinTimeout != null) joinTimeout.stop();
        live = true;
        joining = false;
        updateParticipants(names);
        status.setText("Connecting media...");
        timer.setVisible(true);
        startedAt = System.nanoTime();
        clock = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            long seconds = (System.nanoTime() - startedAt) / 1_000_000_000L;
            timer.setText(String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
            participants.values().forEach(ParticipantTile::expireFrame);
        }));
        clock.setCycleCount(Timeline.INDEFINITE);
        clock.play();
        micButton.setOnAction(event -> toggleDevice(false));
        cameraButton.setOnAction(event -> toggleDevice(true));
        Button leave = pill(username.equals(host) ? "End meeting" : "Leave meeting", "#c5394a");
        leave.setOnAction(event -> closeMeeting(username.equals(host) ? "end" : "leave"));
        actions.getChildren().setAll(micButton);
        if ("VIDEO".equals(mediaType)) actions.getChildren().add(cameraButton);
        actions.getChildren().add(leave);
        updateControls();
        micButton.setDisable(true);
        cameraButton.setDisable(true);
        mediaExecutor.execute(() -> {
            try {
                MeetingMediaSession session = new MeetingMediaSession(client, udpPort,
                        meetingId, username, token, new MeetingMediaSession.Listener() {
                    @Override public void onLocalVideo(byte[] jpeg) {
                        Platform.runLater(() -> {
                            ParticipantTile self = participants.get(username);
                            if (!closed && cameraOn && self != null) self.showFrame(jpeg);
                        });
                    }
                    @Override public void onVideo(String from, byte[] jpeg) {
                        Platform.runLater(() -> {
                            ParticipantTile tile = participants.get(from);
                            if (!closed && tile != null) tile.showFrame(jpeg);
                        });
                    }
                    @Override public void onError(Exception error) {
                        Platform.runLater(() -> { if (!closed) status.setText("Media error: " + error.getMessage()); });
                    }
                });
                media = session;
                session.connect();
                boolean audio = false;
                boolean video = false;
                String problem = null;
                try { session.startAudio(); audio = true; }
                catch (RuntimeException e) { problem = "Microphone unavailable: " + e.getMessage(); }
                if ("VIDEO".equals(mediaType)) {
                    try { session.startVideo(); video = true; }
                    catch (RuntimeException e) { problem = "Camera unavailable: " + e.getMessage(); }
                }
                boolean audioStarted = audio, videoStarted = video;
                String warning = problem;
                Platform.runLater(() -> {
                    if (closed) return;
                    micOn = audioStarted;
                    cameraOn = videoStarted;
                    updateControls();
                    status.setText(warning == null ? "Meeting live" : warning);
                });
            } catch (Exception e) {
                if (media != null) { media.close(); media = null; }
                Platform.runLater(() -> {
                    if (!closed) {
                        updateControls();
                        status.setText("Could not connect meeting media: " + e.getMessage());
                    }
                });
            }
        });
    }

    public void updateParticipants(List<String> names) {
        if (closed) return;
        LinkedHashSet<String> current = new LinkedHashSet<>(names);
        participants.keySet().removeIf(name -> !current.contains(name));
        for (String name : current) participants.computeIfAbsent(name, ParticipantTile::new);
        tiles.getChildren().setAll(participants.values());
    }

    private void toggleDevice(boolean camera) {
        if (!live || closed || changingDevice || media == null) return;
        changingDevice = true;
        updateControls();
        boolean enable = camera ? !cameraOn : !micOn;
        mediaExecutor.execute(() -> {
            try {
                MeetingMediaSession session = media;
                if (session == null) throw new IllegalStateException("Media is unavailable.");
                if (camera) { if (enable) session.startVideo(); else session.stopVideo(); }
                else { if (enable) session.startAudio(); else session.stopAudio(); }
                Platform.runLater(() -> {
                    if (camera) cameraOn = enable; else micOn = enable;
                    changingDevice = false;
                    updateControls();
                });
            } catch (RuntimeException e) {
                Platform.runLater(() -> {
                    changingDevice = false;
                    updateControls();
                    status.setText((camera ? "Camera" : "Microphone") + " error: " + e.getMessage());
                });
            }
        });
    }

    private void updateControls() {
        micButton.setText(micOn ? "Mute mic" : "Unmute mic");
        cameraButton.setText(cameraOn ? "Turn camera off" : "Turn camera on");
        styleControl(micButton, micOn ? "#ffffff" : "#f4b942", "#1c2340");
        styleControl(cameraButton, cameraOn ? "#ffffff" : "#f4b942", "#1c2340");
        micButton.setDisable(closed || changingDevice || media == null);
        cameraButton.setDisable(closed || changingDevice || media == null);
        ParticipantTile self = participants.get(username);
        if (self != null) {
            if (!cameraOn) self.clearFrame();
            self.setLocalStatus(micOn, cameraOn);
        }
    }

    public void ended() { closeMeeting(null); }

    public void notice(String message) {
        if (!closed) status.setText(message);
    }

    public void closeForWindow() {
        closeMeeting(live ? (username.equals(host) ? "end" : "leave") : "reject");
    }

    private void closeMeeting(String action) {
        if (closed) return;
        closed = true;
        if (joinTimeout != null) joinTimeout.stop();
        if (clock != null) clock.stop();
        mediaExecutor.execute(() -> {
            try {
                if ("reject".equals(action)) client.rejectMeeting(meetingId);
                else if ("leave".equals(action)) client.leaveMeeting(meetingId);
                else if ("end".equals(action)) client.endMeeting(meetingId);
            } catch (RuntimeException ignored) {
                // Local media must still be released if the connection is gone.
            } finally {
                if (media != null) { media.close(); media = null; }
            }
        });
        mediaExecutor.shutdown();
        returnToChat.run();
    }

    private static Button pill(String text, String color) {
        Button button = new Button(text);
        styleControl(button, color, "white");
        return button;
    }

    private static void styleControl(Button button, String color, String text) {
        button.setStyle("-fx-background-color: " + color + "; -fx-text-fill: " + text
                + "; -fx-background-radius: 24; -fx-padding: 10 18; -fx-font-weight: bold; -fx-cursor: hand;");
    }

    private final class ParticipantTile extends StackPane {
        private final VideoPlayer player = new VideoPlayer();
        private final Label detail = new Label();
        private long lastFrameAt;

        ParticipantTile(String name) {
            setPrefSize(230, 165);
            setStyle("-fx-background-color: #2c355c; -fx-background-radius: 12;");
            String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            Label letter = new Label(initial);
            letter.setStyle("-fx-text-fill: white; -fx-font-size: 25px; -fx-font-weight: bold;");
            StackPane avatar = new StackPane(new Circle(32, Color.web("#3f55d4")), letter);
            var image = player.getImageView();
            image.setFitWidth(218);
            image.setFitHeight(120);
            avatar.visibleProperty().bind(image.imageProperty().isNull());
            Label label = new Label(name + (name.equals(username) ? " (you)" : "") + (name.equals(host) ? " · Host" : ""));
            label.setStyle("-fx-text-fill: white; -fx-font-weight: bold;");
            detail.setStyle("-fx-text-fill: #c3c9e0; -fx-font-size: 11px;");
            detail.setText("Camera off");
            VBox caption = new VBox(2, label, detail);
            caption.setAlignment(Pos.CENTER);
            caption.setPadding(new Insets(5));
            StackPane.setAlignment(caption, Pos.BOTTOM_CENTER);
            StackPane.setAlignment(image, Pos.TOP_CENTER);
            StackPane.setAlignment(avatar, Pos.TOP_CENTER);
            StackPane.setMargin(avatar, new Insets(12, 0, 0, 0));
            getChildren().addAll(avatar, image, caption);
        }

        void showFrame(byte[] jpeg) {
            lastFrameAt = System.nanoTime();
            VideoFrameDisplay.show(player.getImageView(), jpeg);
            if (this != participants.get(username)) detail.setText("Video");
        }
        void expireFrame() {
            if (lastFrameAt != 0 && System.nanoTime() - lastFrameAt > 4_000_000_000L) {
                clearFrame();
                if (this == participants.get(username)) setLocalStatus(micOn, cameraOn);
                else detail.setText("Camera off");
            }
        }
        void clearFrame() {
            lastFrameAt = 0;
            player.getImageView().setImage(null);
        }
        void setLocalStatus(boolean mic, boolean camera) {
            detail.setText((mic ? "Mic on" : "Muted") + " · " + (camera ? "Camera on" : "Camera off"));
        }
    }
}
