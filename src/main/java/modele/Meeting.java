
package modele;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Meeting {

    private int id;
    private GroupConversation group;
    private User createdBy;
    private CallType type;
    private CallStatus status;
    private LocalDateTime startedAt;
    private List<User> participants;

    public Meeting(int id, GroupConversation group, User createdBy, CallType type) {
        this.id = id;
        this.group = group;
        this.createdBy = createdBy;
        this.type = type;
        this.status = CallStatus.PENDING;
        this.startedAt = null;
        this.participants = new ArrayList<>();

        this.participants.add(createdBy);
    }

    public void addParticipant(User user) {
        if (user != null && !participants.contains(user)) {
            participants.add(user);
        }
    }

    public void removeParticipant(User user) {
        participants.remove(user);
    }

    public void start() {
        if (status == CallStatus.PENDING) {
            status = CallStatus.ACCEPTED;
            startedAt = LocalDateTime.now();
        }
    }

    public void end() {
        if (status == CallStatus.ACCEPTED) {
            status = CallStatus.ENDED;
        }
    }

    public List<User> getParticipants() {
        return participants;
    }

    public CallStatus getStatus() {
        return status;
    }

    public CallType getType() {
        return type;
    }

    public GroupConversation getGroup() {
        return group;
    }
    public int getId() {
        return id;
    }
}
