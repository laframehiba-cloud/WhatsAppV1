
package modele;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public abstract class Conversation {

    private int id;
    private LocalDateTime createdAt;
    private List<Message> messages;

    public Conversation(int id) {
        this.id = id;
        this.createdAt = LocalDateTime.now();
        this.messages = new ArrayList<>();
    }

    public void addMessage(Message message) {
        messages.add(message);
    }

    public List<Message> getMessages() {
        return messages;
    }
    public int getId() {
        return id;
    }
}
