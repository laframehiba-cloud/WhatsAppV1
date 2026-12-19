
package modele;

import java.time.LocalDateTime;

public class Call {

    private int id;
    private CallType type;
    private CallStatus status;
    private LocalDateTime startedAt;

    private User caller;
    private User receiver;

    public Call(int id, CallType type, User caller, User receiver) {
        this.id = id;
        this.type = type;
        this.caller = caller;
        this.receiver = receiver;
        this.status = CallStatus.PENDING;
        this.startedAt = null;
    }

    public void accept() {
        if (status == CallStatus.PENDING) {
            status = CallStatus.ACCEPTED;
            startedAt = LocalDateTime.now();
        }
    }

    public void reject() {
        if (status == CallStatus.PENDING) {
            status = CallStatus.REJECTED;
        }
    }

    public void end() {
        if (status == CallStatus.ACCEPTED) {
            status = CallStatus.ENDED;
        }
    }
}
