
package interfacegraphique;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.Priority;
import javafx.scene.shape.SVGPath;
import javafx.scene.control.ContentDisplay;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.stage.Stage;
import medias.CallMediaSession;
import medias.VideoPlayer;
import reseau.ChatClient;
import reseau.Packet;
import reseau.PacketType;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class CallView extends VBox {

    private final ChatClient client;
    private final String username;
    private final String contactName;
    private final String mediaType;
    private final boolean incomingCall;
    private final Runnable returnToChat;
    private final ExecutorService callExecutor;

    private final Consumer<Packet> packetListener = this::handlePacket;
    private final VideoPlayer remoteVideo = new VideoPlayer();

    private final Label statusLabel = new Label();
    private final Label durationLabel = new Label("00:00");
    private Timeline callTimer;
    private long callStartedAt;
    private final Button acceptButton = new Button("Accept call");
    private final Button rejectButton = new Button("Decline");
    private final Button microphoneButton = new Button("Mute microphone");
    private final Button cameraButton = new Button("Start camera");
    private final Button endButton = new Button("End call");

    private volatile String callId;
    private volatile boolean callActive;
    private volatile boolean callEnded;
    private volatile boolean disposed;
    private volatile boolean audioEnabled;
    private volatile boolean videoEnabled;
    private volatile boolean cancelWhenCallIdArrives;
    private volatile boolean returnWhenCallEnds;
    private volatile CallMediaSession mediaSession;

    // Compatibility constructor.
    public CallView(String contactName) {
        this(null, null, contactName, "AUDIO", null, null);
    }

    // Compatibility constructor with a return action.
    public CallView(String contactName, Runnable returnToChat) {
        this(null, null, contactName, "AUDIO", null, returnToChat);
    }

    // Constructor used by the current ChatView.
    public CallView(String contactName, ChatClient client) {
        this(
                client,
                client == null ? null : client.getUsername(),
                contactName,
                "AUDIO",
                null,
                null
        );
    }

    // Main constructor for outgoing and incoming calls.
    public CallView(
            ChatClient client,
            String username,
            String contactName,
            String mediaType,
            String incomingCallId,
            Runnable returnToChat
    ) {
        this.client = client;
        this.username = username;
        this.contactName = contactName == null ? "Unknown user" : contactName;
        this.mediaType = "VIDEO".equalsIgnoreCase(mediaType) ? "VIDEO" : "AUDIO";
        this.incomingCall = incomingCallId != null;
        this.callId = incomingCallId;
        this.returnToChat = returnToChat;

        this.callExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "WhatsApp-Call-Control");
            thread.setDaemon(true);
            return thread;
        });

        buildLayout();
        configureInitialState(incomingCallId != null);

        if (client != null) {
            client.addPacketListener(packetListener);

            if (incomingCallId == null) {
                startOutgoingCall();
            }
        }
    }

    private void buildLayout() {
        getStyleClass().add("call-screen");
        getStylesheets().add(getClass().getResource("/css/call.css").toExternalForm());
        boolean video = "VIDEO".equals(mediaType);

        Button backButton = new Button("Back to chat");
        backButton.getStyleClass().add("call-back");
        backButton.setOnAction(event -> finishAndReturn());
        Label type = new Label(video ? "Video call" : "Audio call");
        type.getStyleClass().add("call-type");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        durationLabel.getStyleClass().add("call-duration");
        durationLabel.setVisible(false);
        durationLabel.managedProperty().bind(durationLabel.visibleProperty());
        HBox header = new HBox(12, backButton);
        if (video) {
            Label headerName = new Label(contactName);
            headerName.getStyleClass().add("call-header-name");
            Label headerStatus = new Label();
            headerStatus.textProperty().bind(statusLabel.textProperty());
            headerStatus.getStyleClass().add("call-status");
            header.getChildren().add(new VBox(2, headerName, headerStatus));
        }
        header.getChildren().addAll(spacer, type, durationLabel);
        header.getStyleClass().add("call-header");
        header.setAlignment(Pos.CENTER_LEFT);

        Label name = new Label(contactName);
        name.getStyleClass().add("call-name");
        statusLabel.getStyleClass().add("call-status");
        statusLabel.setWrapText(true);
        statusLabel.setAlignment(Pos.CENTER);
        statusLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        String cleanName = contactName.trim();
        String initials = cleanName.isEmpty() ? "?" : cleanName.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        Label initial = new Label(initials);
        initial.getStyleClass().add("call-initial");
        StackPane avatar = new StackPane(initial);
        avatar.getStyleClass().add("call-avatar");
        avatar.setMinSize(112, 112);
        avatar.setPrefSize(112, 112);
        avatar.setMaxSize(112, 112);
        VBox identity = new VBox(10, avatar, name, statusLabel);
        identity.setAlignment(Pos.CENTER);
        identity.getStyleClass().add("call-identity");

        StackPane canvas = new StackPane();
        canvas.getStyleClass().add("call-canvas");
        if (video) {
            javafx.scene.image.ImageView image = remoteVideo.getImageView();
            image.fitWidthProperty().bind(javafx.beans.binding.Bindings.max(1, canvas.widthProperty().subtract(24)));
            image.fitHeightProperty().bind(javafx.beans.binding.Bindings.max(1, canvas.heightProperty().subtract(24)));
            identity.visibleProperty().bind(image.imageProperty().isNull());
            canvas.getChildren().addAll(image, identity);
        } else {
            canvas.getChildren().add(identity);
        }
        VBox.setVgrow(canvas, Priority.ALWAYS);

        acceptButton.getStyleClass().add("call-accept");
        rejectButton.getStyleClass().add("call-decline");
        microphoneButton.getStyleClass().add("call-control");
        cameraButton.getStyleClass().addAll("call-control", "control-off");
        endButton.getStyleClass().addAll("call-control", "call-end");
        setIcon(microphoneButton, "M12 14a3 3 0 0 0 3-3V5a3 3 0 0 0-6 0v6a3 3 0 0 0 3 3z M5 10v1a7 7 0 0 0 6 6.92V21h2v-3.08A7 7 0 0 0 19 11v-1h-2v1a5 5 0 0 1-10 0v-1z");
        setIcon(cameraButton, "M3 6h13v12H3z M17 10l5-4v12l-5-4z");
        setIcon(endButton, "M2 15c0-3.9 4.5-7 10-7s10 3.1 10 7v2h-6v-4c-2.6-1-5.4-1-8 0v4H2z");
        acceptButton.setOnAction(event -> acceptCall());
        rejectButton.setOnAction(event -> rejectCall());
        microphoneButton.setOnAction(event -> toggleMicrophone());
        cameraButton.setOnAction(event -> toggleCamera());
        endButton.setOnAction(event -> endCall());

        HBox incomingActions = new HBox(12, rejectButton, acceptButton);
        incomingActions.setAlignment(Pos.CENTER);
        incomingActions.visibleProperty().bind(acceptButton.visibleProperty());
        incomingActions.managedProperty().bind(incomingActions.visibleProperty());
        HBox controls = new HBox(22, controlItem(microphoneButton), controlItem(cameraButton), controlItem(endButton));
        controls.setAlignment(Pos.CENTER);
        VBox footer = new VBox(12, incomingActions, controls);
        footer.setAlignment(Pos.CENTER);
        footer.getStyleClass().add("call-footer");
        getChildren().setAll(header, canvas, footer);
        setPrefSize(760, 600);
    }

    private static void setIcon(Button button, String path) {
        SVGPath icon = new SVGPath();
        icon.setContent(path);
        icon.getStyleClass().add("control-icon");
        button.setGraphic(icon);
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
    }

    private static void setControlOff(Button button, boolean off) {
        button.getStyleClass().remove("control-off");
        if (off) button.getStyleClass().add("control-off");
    }

    private static VBox controlItem(Button button) {
        Label caption = new Label();
        caption.textProperty().bind(button.textProperty());
        caption.getStyleClass().add("control-caption");
        VBox item = new VBox(6, button, caption);
        item.setAlignment(Pos.CENTER);
        item.visibleProperty().bind(button.visibleProperty());
        item.managedProperty().bind(item.visibleProperty());
        return item;
    }

    private void startTimer() {
        if (callTimer != null) return;
        callStartedAt = System.nanoTime();
        durationLabel.setVisible(true);
        callTimer = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            long seconds = (System.nanoTime() - callStartedAt) / 1_000_000_000L;
            durationLabel.setText(String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
        }));
        callTimer.setCycleCount(Timeline.INDEFINITE);
        callTimer.play();
    }

    private void stopTimer() {
        if (callTimer != null) {
            callTimer.stop();
            callTimer = null;
        }
        durationLabel.setVisible(false);
    }

    private void configureInitialState(boolean incoming) {
        microphoneButton.setVisible(false);
        cameraButton.setVisible(false);
        endButton.setVisible(!incoming);

        if (client == null) {
            statusLabel.setText("No server session is available.");

            acceptButton.setVisible(false);
            acceptButton.setManaged(false);

            rejectButton.setVisible(false);
            rejectButton.setManaged(false);

            microphoneButton.setDisable(true);
            cameraButton.setDisable(true);
            endButton.setDisable(true);
            endButton.setVisible(false);

            return;
        }

        if (incoming) {
            statusLabel.setText(
                    "Incoming " + mediaType.toLowerCase()
                            + " call from " + contactName
            );

            microphoneButton.setDisable(true);
            cameraButton.setDisable(true);
            endButton.setDisable(true);

        } else {
            statusLabel.setText("Calling " + contactName + "...");

            acceptButton.setVisible(false);
            acceptButton.setManaged(false);

            rejectButton.setVisible(false);
            rejectButton.setManaged(false);

            microphoneButton.setDisable(true);
            cameraButton.setDisable(true);
            endButton.setDisable(false);
        }

        cameraButton.setDisable(true);

        if ("AUDIO".equals(mediaType)) {
            cameraButton.setVisible(false);
            cameraButton.setManaged(false);
        }
    }

    private void startOutgoingCall() {

        callExecutor.execute(() -> {
            try {
                client.startCall(contactName, mediaType);

            } catch (RuntimeException e) {
                showError("Could not start call: " + readableMessage(e));
                markCallEnded("Call could not be started.");
            }
        });
    }

    private void acceptCall() {

        if (client == null || callId == null || disposed) {
            return;
        }

        acceptButton.setDisable(true);
        rejectButton.setDisable(true);
        statusLabel.setText("Joining call...");

        callExecutor.execute(() -> {
            try {
                client.acceptCall(callId);

            } catch (RuntimeException e) {
                showError("Could not accept call: " + readableMessage(e));
                markCallEnded("Call could not be accepted.");
            }
        });
    }

    private void rejectCall() {

        if (client == null || callId == null || disposed) {
            return;
        }

        rejectButton.setDisable(true);
        acceptButton.setDisable(true);
        statusLabel.setText("Declining call...");

        callExecutor.execute(() -> {
            try {
                client.rejectCall(callId);

            } catch (RuntimeException e) {
                showError("Could not decline call: " + readableMessage(e));

            } finally {
                markCallEnded("Call declined.");
            }
        });
    }

    private void endCall() {

        String currentCallId = callId;

        if (client == null || disposed) {
            return;
        }

        if (currentCallId == null) {
            cancelWhenCallIdArrives = true;
            statusLabel.setText("Cancelling call...");
            endButton.setDisable(true);
            return;
        }

        endButton.setDisable(true);
        statusLabel.setText("Ending call...");

        callExecutor.execute(() -> {
            try {
                client.endCall(currentCallId);

            } catch (RuntimeException e) {
                showError("Could not end call: " + readableMessage(e));
            }
        });
    }

    private void toggleMicrophone() {

        CallMediaSession session = mediaSession;

        if (session == null || !callActive) {
            return;
        }

        boolean enable = !audioEnabled;
        microphoneButton.setDisable(true);

        callExecutor.execute(() -> {
            try {
                if (enable) {
                    session.startAudio();
                } else {
                    session.stopAudio();
                }

                audioEnabled = enable;

                Platform.runLater(() -> {
                    microphoneButton.setText(
                            enable ? "Mute microphone" : "Unmute microphone"
                    );
                    setControlOff(microphoneButton, !enable);
                    microphoneButton.setDisable(false);
                });

            } catch (RuntimeException e) {
                showError("Microphone error: " + readableMessage(e));

                Platform.runLater(
                        () -> microphoneButton.setDisable(false)
                );
            }
        });
    }

    private void toggleCamera() {

        CallMediaSession session = mediaSession;

        if (session == null || !callActive || !"VIDEO".equals(mediaType)) {
            return;
        }

        boolean enable = !videoEnabled;
        cameraButton.setDisable(true);

        callExecutor.execute(() -> {
            try {
                if (enable) {
                    session.startVideo();
                } else {
                    session.stopVideo();
                }

                videoEnabled = enable;

                Platform.runLater(() -> {
                    cameraButton.setText(
                            enable ? "Stop camera" : "Start camera"
                    );
                    setControlOff(cameraButton, !enable);
                    cameraButton.setDisable(false);
                });

            } catch (RuntimeException e) {
                showError("Camera error: " + readableMessage(e));

                Platform.runLater(
                        () -> cameraButton.setDisable(false)
                );
            }
        });
    }

    private void handlePacket(Packet packet) {

        PacketType type = packet.getType();

        if (type == PacketType.ERROR) {
            JsonObject error = readObject(packet);

            String message = error == null
                    ? null
                    : stringValue(error, "message");

            showError(
                    "Call error: "
                            + (message == null
                            ? "Unexpected server response."
                            : message)
            );

            if (!callActive && callId == null) {
                markCallEnded("Call could not be started.");
            }

            return;
        }

        if (type != PacketType.CALL_RINGING
                && type != PacketType.CALL_STARTED
                && type != PacketType.CALL_REJECTED
                && type != PacketType.CALL_ENDED) {
            return;
        }

        JsonObject body = readObject(packet);

        if (body == null) {
            return;
        }

        String packetCallId = stringValue(body, "callId");

        if (packetCallId == null) {
            return;
        }

        if (type == PacketType.CALL_RINGING && callId == null) {

            String receiver = stringValue(body, "receiver");

            if (!contactName.equals(receiver)) {
                return;
            }

            callId = packetCallId;

            Platform.runLater(
                    () -> statusLabel.setText("Ringing " + contactName + "...")
            );

            if (cancelWhenCallIdArrives) {
                endCall();
            }

            return;
        }

        if (!packetCallId.equals(callId)) {
            return;
        }

        if (type == PacketType.CALL_STARTED) {

            callActive = true;

            Platform.runLater(() -> {
                startTimer();
                statusLabel.setText("Connected. Starting call media...");

                acceptButton.setVisible(false);
                acceptButton.setManaged(false);

                rejectButton.setVisible(false);
                rejectButton.setManaged(false);

                microphoneButton.setDisable(false);
                microphoneButton.setVisible(true);

                if ("VIDEO".equals(mediaType)) {
                    cameraButton.setDisable(false);
                    cameraButton.setVisible(true);
                }

                endButton.setDisable(false);
                endButton.setVisible(true);
            });

            startMedia();

        } else if (type == PacketType.CALL_REJECTED) {

            markCallEnded("Call declined.");

        } else if (type == PacketType.CALL_ENDED) {

            markCallEnded("Call ended.");

            if (returnWhenCallEnds) {
                Platform.runLater(this::finishAndReturn);
            }
        }
    }

    private void startMedia() {

        callExecutor.execute(() -> {

            if (disposed || !callActive) {
                return;
            }

            CallMediaSession session = new CallMediaSession(
                    client,
                    callId,
                    username,
                    mediaType,
                    new CallMediaSession.Listener() {

                        @Override
                        public void onVideo(String from, byte[] jpegFrame) {
                            remoteVideo.display(jpegFrame);
                        }

                        @Override
                        public void onError(Exception error) {
                            showError(
                                    "Call media error: " + readableMessage(error)
                            );
                        }
                    }
            );

            mediaSession = session;

            try {
                session.start();

            } catch (RuntimeException e) {
                showError(
                        "Could not start call media: " + readableMessage(e)
                );
                return;
            }

            try {
                session.startAudio();
                audioEnabled = true;

            } catch (RuntimeException e) {
                showError(
                        "Microphone unavailable: " + readableMessage(e)
                );

                Platform.runLater(
                        () -> microphoneButton.setText("Retry microphone")
                );
            }

            String mediaStatus = audioEnabled
                    ? "Call active. Microphone on."
                    : "Call active. Microphone unavailable.";

            if ("VIDEO".equals(mediaType)) {
                mediaStatus += " Camera is off.";
            }

            String finalMediaStatus = mediaStatus;

            Platform.runLater(() -> {
                if (!disposed && callActive) {
                    statusLabel.setText(finalMediaStatus);
                }
            });
        });
    }

    private void markCallEnded(String message) {

        callActive = false;
        callEnded = true;

        closeMediaSession();

        Platform.runLater(() -> {
            stopTimer();
            statusLabel.setText(message);

            acceptButton.setDisable(true);
            rejectButton.setDisable(true);
            microphoneButton.setDisable(true);
            cameraButton.setDisable(true);
            endButton.setDisable(true);
            acceptButton.setVisible(false);
            rejectButton.setVisible(false);
            microphoneButton.setVisible(false);
            cameraButton.setVisible(false);
            endButton.setVisible(false);
        });
    }

    private void closeMediaSession() {

        CallMediaSession session = mediaSession;
        mediaSession = null;

        if (session != null) {
            session.close();
        }

        audioEnabled = false;
        videoEnabled = false;

        remoteVideo.stop();
    }

    private void finishAndReturn() {

        if (disposed) {
            return;
        }

        if (client != null && callId == null
                && !incomingCall && !callEnded) {

            cancelWhenCallIdArrives = true;
            returnWhenCallEnds = true;

            endCall();
            return;
        }

        disposed = true;
        stopTimer();

        if (client != null) {
            client.removePacketListener(packetListener);
        }

        String currentCallId = callId;

        callExecutor.execute(() -> {

            if (client != null && currentCallId != null && !callEnded) {

                try {
                    if (incomingCall && !callActive) {
                        client.rejectCall(currentCallId);
                    } else {
                        client.endCall(currentCallId);
                    }

                } catch (RuntimeException ignored) {
                    // Local media will still be closed.
                }
            }

            closeMediaSession();
            callExecutor.shutdown();

            Platform.runLater(() -> {

                if (returnToChat != null) {
                    returnToChat.run();

                } else if (client != null && getScene() != null) {

                    Stage stage = (Stage) getScene().getWindow();

                    stage.setScene(
                            new Scene(new ChatView(client), 900, 600)
                    );

                    stage.setTitle("WhatsAppV1 - Chat");
                }
            });
        });
    }

    private void showError(String message) {
        Platform.runLater(() -> statusLabel.setText(message));
    }

    private static JsonObject readObject(Packet packet) {

        try {
            return JsonParser.parseString(
                    new String(
                            packet.getPayload(),
                            StandardCharsets.UTF_8
                    )
            ).getAsJsonObject();

        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String stringValue(JsonObject object, String field) {

        if (!object.has(field)
                || !object.get(field).isJsonPrimitive()
                || !object.get(field).getAsJsonPrimitive().isString()) {
            return null;
        }

        return object.get(field).getAsString();
    }

    private static String readableMessage(Exception error) {

        return error.getMessage() == null
                ? error.getClass().getSimpleName()
                : error.getMessage();
    }
}
