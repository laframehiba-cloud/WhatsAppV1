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

`CallMediaSession.Listener.onLocalVideo(jpegFrame)` receives the local camera preview. The capture loop reads each frame once, gives a copy to the local-preview callback, then sends the captured frame through the call transport. `MeetingMediaSession.Listener.onLocalVideo(jpegFrame)` has the same behavior for meetings. Local callbacks run on the camera-capture thread; remote `onVideo(from, jpegFrame)` callbacks run on their network receiver thread. JavaFX listeners must use `Platform.runLater` for both.

Both session types release their `VideoCapture` when `stopVideo()` or `close()` runs. An active call's media type is fixed when the call is created: camera can be toggled during a VIDEO call, but an AUDIO call cannot be upgraded to VIDEO without ending it and starting a new VIDEO call.

## Group meetings

1. Start with `startMeeting(groupId, "AUDIO")` or `startMeeting(groupId, "VIDEO")`.
2. The host receives `MEETING_STARTED`; other group members receive `MEETING_INVITE`. Accept or reject by `meetingId`.
3. The host and each accepted member receive a participant-specific `token` and `udpPort` in `MEETING_STARTED` or `MEETING_JOINED`.
4. Create `MeetingMediaSession(serverAddress, udpPort, meetingId, username, token, listener)` and call `connect()`. Then start audio and/or video capture.
5. On leave, call `leaveMeeting(meetingId)` (or `endMeeting` as host) and close the local session.

The meeting listener supplies `from` with every incoming JPEG frame. The UI can map each sender to its own `VideoPlayer` to show multiple participants. Its callbacks run off the JavaFX thread; use `Platform.runLater` when updating controls directly.

For clients configured with `-Dwhatsapp.server.host=...`, the overload `new MeetingMediaSession(chatClient, udpPort, meetingId, username, token, listener)` resolves the UDP relay address from `chatClient.getServerAddress()`. This avoids accidentally sending meeting media to loopback on a second computer.

## Network checks performed

- Compiled all `src/main/java` sources with Java 21 and the locally cached Gson, OpenCV, and JavaFX jars.
- Ran local TCP tests for private text, file transfer, group creation/member addition/group message, and call signaling plus audio packet relay.
- Ran a three-client meeting test through TCP invitation/acceptance and UDP video relay.
- Checked separate group histories, meeting endpoint isolation, invalid meeting token rejection, and removal revoking meeting participation.
- Physical microphone and camera capture/playback still needs a run on a machine with working devices. Maven was not installed in the current environment, so the Maven lifecycle was not run.

The server uses TCP `5000` and UDP `5001` by default. The configurable `ChatServer(tcpPort, mediaPort)` constructor supports isolated local tests. Group, meeting, and call state is in memory and is cleared on server restart.

## Testing from two computers on a LAN

1. Start exactly one `ChatServer` on the host computer. `ServerSocket` and `DatagramSocket` bind to all local interfaces, so the server can accept LAN traffic.
2. On the host, run `ipconfig` and note its IPv4 address on the same private network as the other computer (for example, `192.168.1.25`). Do not use `localhost` on the remote client.
3. In IntelliJ, open **Run > Edit Configurations** for each JavaFX client and set VM options to `-Dwhatsapp.server.host=192.168.1.25 -Dwhatsapp.server.port=5000`, replacing the address with the host's IPv4 address. The same values can be set with `WHATSAPP_SERVER_HOST` and `WHATSAPP_SERVER_PORT` environment variables. With no override, the client uses `localhost:5000` for single-computer tests.
4. Allow inbound TCP port `5000` through Windows Firewall on the host. For group meeting media, also allow inbound UDP port `5001`. Limit rules to the Private profile on a trusted LAN. Example PowerShell commands in an elevated terminal:

   ```powershell
   New-NetFirewallRule -DisplayName "WhatsAppV1 Chat TCP 5000" -Direction Inbound -Protocol TCP -LocalPort 5000 -Action Allow -Profile Private
   New-NetFirewallRule -DisplayName "WhatsAppV1 Meeting UDP 5001" -Direction Inbound -Protocol UDP -LocalPort 5001 -Action Allow -Profile Private
   ```

5. From the remote computer, check TCP reachability with `Test-NetConnection 192.168.1.25 -Port 5000`. Both clients should then connect to the same server using different usernames.

Only one server can own TCP `5000` (and UDP `5001`) at a time. If startup reports an occupied port, inspect the owning process before stopping it.
