package reseau;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Server-owned state for one-to-one calls and their participants. */
public final class CallRegistry {
    private final Map<String, CallState> calls = new LinkedHashMap<>();

    public synchronized CallSnapshot start(String caller, String receiver, String mediaType) {
        requireText(caller, "Appelant invalide.");
        requireText(receiver, "Destinataire invalide.");
        if (caller.equals(receiver)) throw new IllegalArgumentException("Impossible de s'appeler soi-même.");
        String normalizedType = mediaType == null ? "AUDIO" : mediaType.trim().toUpperCase();
        if (!normalizedType.equals("AUDIO") && !normalizedType.equals("VIDEO")) {
            throw new IllegalArgumentException("Type d'appel invalide.");
        }
        if (getCallForUser(caller) != null || getCallForUser(receiver) != null) {
            throw new IllegalArgumentException("Un participant est déjà en appel.");
        }
        CallState state = new CallState(UUID.randomUUID().toString(), caller, receiver, normalizedType);
        calls.put(state.callId, state);
        return snapshot(state);
    }

    public synchronized CallSnapshot accept(String callId, String username) {
        CallState call = requireCall(callId);
        if (!call.receiver.equals(username) || !call.status.equals("PENDING")) {
            throw new IllegalArgumentException("Cet appel ne peut pas être accepté.");
        }
        call.status = "ACTIVE";
        return snapshot(call);
    }

    public synchronized CallSnapshot reject(String callId, String username) {
        CallState call = requireCall(callId);
        if (!call.receiver.equals(username) || !call.status.equals("PENDING")) {
            throw new IllegalArgumentException("Cet appel ne peut pas être refusé.");
        }
        call.status = "REJECTED";
        calls.remove(callId);
        return snapshot(call);
    }

    public synchronized CallSnapshot end(String callId, String username) {
        CallState call = requireCall(callId);
        requireParticipant(call, username);
        call.status = "ENDED";
        calls.remove(callId);
        return snapshot(call);
    }

    public synchronized CallSnapshot getActiveCallForUser(String username) {
        CallState call = getCallForUser(username);
        return call != null && call.status.equals("ACTIVE") ? snapshot(call) : null;
    }

    public synchronized String getOtherParticipant(String callId, String username) {
        CallState call = requireCall(callId);
        requireParticipant(call, username);
        if (!call.status.equals("ACTIVE")) throw new IllegalArgumentException("L'appel n'est pas actif.");
        return call.caller.equals(username) ? call.receiver : call.caller;
    }

    public synchronized CallSnapshot getCall(String callId) {
        return snapshot(requireCall(callId));
    }

    public synchronized CallSnapshot removeForUser(String username) {
        CallState call = getCallForUser(username);
        if (call == null) return null;
        call.status = "ENDED";
        calls.remove(call.callId);
        return snapshot(call);
    }

    private CallState getCallForUser(String username) {
        for (CallState call : calls.values()) {
            if (call.caller.equals(username) || call.receiver.equals(username)) return call;
        }
        return null;
    }

    private CallState requireCall(String callId) {
        CallState call = calls.get(callId);
        if (call == null) throw new IllegalArgumentException("Appel introuvable ou terminé.");
        return call;
    }

    private static void requireParticipant(CallState call, String username) {
        if (!call.caller.equals(username) && !call.receiver.equals(username)) {
            throw new IllegalArgumentException("Vous ne participez pas à cet appel.");
        }
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
    }

    private static CallSnapshot snapshot(CallState call) {
        return new CallSnapshot(call.callId, call.caller, call.receiver, call.mediaType, call.status);
    }

    private static final class CallState {
        private final String callId;
        private final String caller;
        private final String receiver;
        private final String mediaType;
        private String status = "PENDING";
        private CallState(String callId, String caller, String receiver, String mediaType) {
            this.callId = callId;
            this.caller = caller;
            this.receiver = receiver;
            this.mediaType = mediaType;
        }
    }

    public record CallSnapshot(String callId, String caller, String receiver,
                               String mediaType, String status) { }
}
