# Hiba network and media integration

This note describes the network APIs that the UI can call without depending on Manar's model or JavaFX packages.

## One-to-one calls

1. Connect and authenticate using `ChatClient.connect()` and `ChatClient.login(username)`.
2. Call `startCall(recipient, "AUDIO")` or `startCall(recipient, "VIDEO")`.
3. The caller receives `CALL_RINGING`; the callee receives `CALL_REQUEST`. Read `callId`, `caller`, `receiver`, and `mediaType` from the JSON payload.
4. The callee calls `acceptCall(callId)` or `rejectCall(callId)`. Both users receive `CALL_STARTED` or `CALL_REJECTED`.
5. After `CALL_STARTED`, create a `CallMediaSession` for that `callId`, call `start()`, then `startAudio()` and, for video calls, `startVideo()`.
6. On hangup, call `endCall(callId)` and close the local `CallMediaSession`.

`CallMediaSession.Listener.onVideo(from, jpegFrame)` receives a JPEG frame. A UI can keep one existing `VideoPlayer` per sender and call `display(jpegFrame)`. `VideoPlayer.display` already schedules image changes on the JavaFX thread. Audio uses the existing 16 kHz mono PCM `AudioCapture` and `AudioPlayer` classes.

## Group meetings

1. Start with `startMeeting(groupId, "AUDIO")` or `startMeeting(groupId, "VIDEO")`.
2. The host receives `MEETING_STARTED`; other group members receive `MEETING_INVITE`. Accept or reject by `meetingId`.
3. The host and each accepted member receive a participant-specific `token` and `udpPort` in `MEETING_STARTED` or `MEETING_JOINED`.
4. Create `MeetingMediaSession(serverAddress, udpPort, meetingId, username, token, listener)` and call `connect()`. Then start audio and/or video capture.
5. On leave, call `leaveMeeting(meetingId)` (or `endMeeting` as host) and close the local session.

The meeting listener supplies `from` with every incoming JPEG frame. The UI can map each sender to its own `VideoPlayer` to show multiple participants. Its callbacks run off the JavaFX thread; use `Platform.runLater` when updating controls directly.

## Network checks performed

- Compiled all `src/main/java` sources with Java 21 and the locally cached Gson, OpenCV, and JavaFX jars.
- Ran local TCP tests for private text, file transfer, group creation/member addition/group message, and call signaling plus audio packet relay.
- Ran a three-client meeting test through TCP invitation/acceptance and UDP video relay.
- Checked separate group histories, meeting endpoint isolation, invalid meeting token rejection, and removal revoking meeting participation.
- Physical microphone and camera capture/playback still needs a run on a machine with working devices. Maven was not installed in the current environment, so the Maven lifecycle was not run.

The server uses TCP `5000` and UDP `5001` by default. The configurable `ChatServer(tcpPort, mediaPort)` constructor supports isolated local tests. Group, meeting, and call state is in memory and is cleared on server restart.
