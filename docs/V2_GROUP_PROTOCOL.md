# V2 group and meeting network contract (Hiba increment)

This document describes the Hiba-side group and meeting network implementation. TCP uses the existing packet frame:

```text
writeUTF(packet type) + writeInt(payload byte length) + payload bytes
```

JSON payloads use UTF-8. The server takes the sender identity from the authenticated connection; clients must not send a trusted `from` value.

## Packet types and payloads

| Type | Direction | Payload |
|---|---|---|
| `GROUP_CREATE` | client -> server | `{"name":"Study group"}` |
| `GROUP_CREATED` | server -> creator | `{"groupId":"uuid","name":"Study group","owner":"hiba","members":["hiba"]}` |
| `GROUP_LIST_REQUEST` | client -> server | empty payload |
| `GROUP_LIST` | server -> client | `{"groups":[groupSnapshot,...]}`; sent after login and on request |
| `GROUP_ADD_MEMBER` | client -> server | `{"groupId":"uuid","username":"manar"}` |
| `GROUP_REMOVE_MEMBER` | client -> server | `{"groupId":"uuid","username":"manar"}` |
| `GROUP_MEMBER_UPDATED` | server -> current members | a `groupSnapshot` |
| `GROUP_MESSAGE` | client -> server and server -> group | request: `{"groupId":"uuid","content":"Hello"}`; event: `{"messageId":"uuid","groupId":"uuid","from":"hiba","content":"Hello","timestamp":"ISO-8601"}` |
| `GROUP_HISTORY_REQUEST` | client -> server | `{"groupId":"uuid","offset":0,"limit":50}` |
| `GROUP_HISTORY` | server -> requester | `{"groupId":"uuid","offset":0,"limit":50,"messages":[groupMessage,...]}` |
| `ERROR` | server -> client | existing format: `{"message":"reason"}` |

`groupSnapshot` has `groupId`, `name`, `owner`, and `members`. `groupMessage` has `messageId`, `groupId`, `from`, `content`, and `timestamp`.

## One-to-one calls (V1 network path)

| Type | Direction | Payload |
|---|---|---|
| `CALL_REQUEST` | caller -> server | `{"to":"manar","mediaType":"AUDIO"}` (`VIDEO` also accepted) |
| `CALL_REQUEST` | server -> callee | call snapshot with `callId`, `caller`, `receiver`, `mediaType`, `status` |
| `CALL_RINGING` | server -> caller | same call snapshot, status `PENDING` |
| `CALL_ACCEPT` / `CALL_REJECT` / `CALL_END` | client -> server | `{"callId":"uuid"}` |
| `CALL_STARTED` / `CALL_REJECTED` / `CALL_ENDED` | server -> both participants | updated call snapshot |
| `AUDIO_DATA` / `VIDEO_DATA` | client -> server -> other participant | binary `CallMediaPacket`: length-prefixed call ID, authenticated sender, data length, media bytes |

Only the invited receiver can accept or reject. Only participants in an active call can send media; video is rejected for audio-only calls. `medias.CallMediaSession` connects the existing Java Sound/OpenCV capture and playback classes to this relay. Its video callback runs on the shared ChatClient receive thread; JavaFX callers should use `Platform.runLater`.

## Meetings

Meetings are signaled over the authenticated TCP connection. The server only starts a meeting for a group member and invites the group's current members. An invitee must still be a group member when accepting or rejecting.

| Type | Direction | Payload |
|---|---|---|
| `MEETING_START` | client -> server | `{"groupId":"uuid","mediaType":"AUDIO"}` (`VIDEO` also accepted) |
| `MEETING_STARTED` | server -> host | meeting snapshot plus `token` and `udpPort` |
| `MEETING_INVITE` | server -> group members | meeting snapshot (`meetingId`, `groupId`, `host`, `mediaType`, `participants`, `invited`) |
| `MEETING_ACCEPT` / `MEETING_REJECT` | client -> server | `{"meetingId":"uuid"}` |
| `MEETING_JOINED` | server -> accepted participant | meeting snapshot plus that participant's `token` and `udpPort` |
| `MEETING_REJECTED` | server -> host | `{"meetingId":"uuid","username":"invitee"}` |
| `MEETING_PARTICIPANTS` | server -> participants | updated meeting snapshot |
| `MEETING_LEAVE` / `MEETING_END` | client -> server | `{"meetingId":"uuid"}`; only the host can end the meeting |
| `MEETING_ENDED` | server -> participants | final meeting snapshot with `ended:true` |

`MEETING_STARTED` and `MEETING_JOINED` return the credentials required by `medias.MeetingMediaClient`. The host is automatically a participant. A member can accept once; participants can leave, and host disconnect ends the meeting.

## UDP media relay

The server listens on UDP port `5001`. It relays datagrams only to other participants in the same active meeting. A participant first sends a `HELLO` datagram to bind their current UDP endpoint; the relay validates the meeting ID, username, and per-participant token before binding or forwarding.

Each datagram contains magic/version, kind (`HELLO`, `AUDIO`, or `VIDEO`), UTF meeting ID, username and token, a frame sequence, fragment index/count, then up to 1200 bytes total. The provided `MeetingMediaClient` splits frames into 900-byte payload fragments and reassembles complete frames. `MeetingMediaSession` connects the existing capture and audio playback classes; its listener provides JPEG frames to the UI. Callbacks run on its receiver thread, so JavaFX callers should marshal UI updates with `Platform.runLater`. Packet loss can drop a frame; this UDP increment has no retransmission or encryption. Use `close()` when leaving or ending a meeting.

## Initial rules and limits

- The server creates a UUID for each group. The group creator is the owner and the first member.
- Only the owner can add or remove members. The owner cannot be removed. A new member must currently be connected so the server can identify the account; offline invitations need a user directory and are not part of this increment.
- Only members can send messages or request history. The server replaces any client-supplied sender identity with the authenticated username.
- A group can contain at most 100 members. Names can contain at most 100 characters; text messages at most 10,000 characters. History requests accept a `limit` from 1 to 100 and use a zero-based `offset`.
- Group data and message history currently live in server memory. They are cleared when the server stops. Durable history is a follow-up integration task.
- Meeting state and UDP endpoint bindings also live in memory and are cleared when the server stops. The relay uses fixed port `5001` and is not encrypted; deploy only on a trusted network until transport security is added.
- One-to-one call state is also in memory. One participant can be in only one pending or active call at a time. TCP carries one-to-one media; UDP carries group-meeting media.
- Both server and client need the new `PacketType` values. An old client may fail when it receives an enum value it does not know.

`ChatClient` exposes login, group operations, call signaling/media sends, and meeting signaling. Responses arrive through `startListening(Consumer<Packet>)`; `addPacketListener` lets media sessions observe packets without replacing the UI's listener.
