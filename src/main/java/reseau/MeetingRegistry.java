package reseau;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-owned state for active group meetings and their UDP participants. */
public final class MeetingRegistry {

    private final Map<String, MeetingState> meetings = new LinkedHashMap<>();

    public synchronized MeetingStart start(
            String groupId, String host, String mediaType, List<String> groupMembers) {
        requireText(groupId, "Identifiant de groupe invalide.");
        requireText(host, "Hôte de réunion invalide.");
        String normalizedMediaType = mediaType == null ? "VIDEO" : mediaType.trim().toUpperCase();
        if (!normalizedMediaType.equals("AUDIO") && !normalizedMediaType.equals("VIDEO")) {
            throw new IllegalArgumentException("Type de réunion invalide.");
        }

        MeetingState meeting = new MeetingState(
                UUID.randomUUID().toString(), groupId, host, normalizedMediaType);
        meeting.invited.addAll(groupMembers);
        meeting.invited.remove(host);
        String hostToken = createToken();
        meeting.participants.put(host, new Participant(hostToken));
        meetings.put(meeting.id, meeting);
        return new MeetingStart(snapshot(meeting, false), hostToken);
    }

    public synchronized JoinResult accept(String meetingId, String username) {
        MeetingState meeting = requireMeeting(meetingId);
        if (!meeting.invited.remove(username) && !meeting.participants.containsKey(username)) {
            throw new IllegalArgumentException("Aucune invitation active pour cet utilisateur.");
        }

        Participant participant = meeting.participants.get(username);
        if (participant == null) {
            participant = new Participant(createToken());
            meeting.participants.put(username, participant);
        }
        return new JoinResult(snapshot(meeting, false), participant.token);
    }

    public synchronized String reject(String meetingId, String username) {
        MeetingState meeting = requireMeeting(meetingId);
        if (!meeting.invited.remove(username)) {
            throw new IllegalArgumentException("Aucune invitation active pour cet utilisateur.");
        }
        return meeting.host;
    }

    public synchronized MeetingSnapshot getMeeting(String meetingId) {
        return snapshot(requireMeeting(meetingId), false);
    }

    public synchronized MeetingChange leave(String meetingId, String username) {
        MeetingState meeting = requireMeeting(meetingId);
        if (!meeting.participants.containsKey(username)) {
            throw new IllegalArgumentException("Vous ne participez pas à cette réunion.");
        }
        if (meeting.host.equals(username)) {
            meetings.remove(meetingId);
            return new MeetingChange(snapshot(meeting, true), true);
        }
        meeting.participants.remove(username);
        return new MeetingChange(snapshot(meeting, false), false);
    }

    public synchronized MeetingSnapshot end(String meetingId, String username) {
        MeetingState meeting = requireMeeting(meetingId);
        if (!meeting.host.equals(username)) {
            throw new IllegalArgumentException("Seul l'hôte peut terminer la réunion.");
        }
        meetings.remove(meetingId);
        return snapshot(meeting, true);
    }

    /** Removes a disconnected user's meetings and returns the changed snapshots. */
    public synchronized List<MeetingChange> removeUser(String username) {
        List<MeetingChange> changes = new ArrayList<>();
        for (MeetingState meeting : new ArrayList<>(meetings.values())) {
            if (meeting.host.equals(username)) {
                meetings.remove(meeting.id);
                changes.add(new MeetingChange(snapshot(meeting, true), true));
            } else {
                boolean wasParticipant = meeting.participants.remove(username) != null;
                boolean wasInvited = meeting.invited.remove(username);
                if (wasParticipant || wasInvited) {
                    changes.add(new MeetingChange(snapshot(meeting, false), false));
                }
            }
        }
        return List.copyOf(changes);
    }

    /** Revokes a group member's invitations and active participation in that group's meetings. */
    public synchronized List<MeetingChange> removeUserFromGroup(String groupId, String username) {
        List<MeetingChange> changes = new ArrayList<>();
        for (MeetingState meeting : new ArrayList<>(meetings.values())) {
            if (!meeting.groupId.equals(groupId)) continue;
            if (meeting.host.equals(username)) {
                meetings.remove(meeting.id);
                changes.add(new MeetingChange(snapshot(meeting, true), true));
            } else {
                boolean wasParticipant = meeting.participants.remove(username) != null;
                boolean wasInvited = meeting.invited.remove(username);
                if (wasParticipant || wasInvited) {
                    changes.add(new MeetingChange(snapshot(meeting, false), false));
                }
            }
        }
        return List.copyOf(changes);
    }

    public synchronized boolean authenticateAndBind(
            String meetingId, String username, String token, InetSocketAddress endpoint) {
        MeetingState meeting = meetings.get(meetingId);
        if (meeting == null) {
            return false;
        }
        Participant participant = meeting.participants.get(username);
        if (participant == null || !participant.token.equals(token)) {
            return false;
        }
        participant.endpoint = endpoint;
        return true;
    }

    public synchronized List<InetSocketAddress> getOtherEndpoints(
            String meetingId, String sender) {
        MeetingState meeting = meetings.get(meetingId);
        if (meeting == null || !meeting.participants.containsKey(sender)) {
            return List.of();
        }
        List<InetSocketAddress> endpoints = new ArrayList<>();
        for (Map.Entry<String, Participant> entry : meeting.participants.entrySet()) {
            if (!entry.getKey().equals(sender) && entry.getValue().endpoint != null) {
                endpoints.add(entry.getValue().endpoint);
            }
        }
        return List.copyOf(endpoints);
    }

    private MeetingState requireMeeting(String meetingId) {
        MeetingState meeting = meetings.get(meetingId);
        if (meeting == null) {
            throw new IllegalArgumentException("Réunion introuvable ou terminée.");
        }
        return meeting;
    }

    private static String createToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static MeetingSnapshot snapshot(MeetingState meeting, boolean ended) {
        return new MeetingSnapshot(meeting.id, meeting.groupId, meeting.host,
                meeting.mediaType, List.copyOf(meeting.participants.keySet()),
                List.copyOf(meeting.invited), ended);
    }

    private static final class MeetingState {
        private final String id;
        private final String groupId;
        private final String host;
        private final String mediaType;
        private final Set<String> invited = new LinkedHashSet<>();
        private final Map<String, Participant> participants = new LinkedHashMap<>();

        private MeetingState(String id, String groupId, String host, String mediaType) {
            this.id = id;
            this.groupId = groupId;
            this.host = host;
            this.mediaType = mediaType;
        }
    }

    private static final class Participant {
        private final String token;
        private InetSocketAddress endpoint;

        private Participant(String token) {
            this.token = token;
        }
    }

    public record MeetingSnapshot(String meetingId, String groupId, String host,
            String mediaType, List<String> participants, List<String> invited,
            boolean ended) { }

    public record MeetingStart(MeetingSnapshot meeting, String token) { }

    public record JoinResult(MeetingSnapshot meeting, String token) { }

    public record MeetingChange(MeetingSnapshot meeting, boolean ended) { }
}
