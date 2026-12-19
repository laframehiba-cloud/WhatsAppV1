
package modele;

import java.time.LocalDateTime;

public abstract class Message {

    private int id;
    private String content;
    private LocalDateTime timestamp;
    private User sender;

    public Message(int id, String content, User sender) {
        this.id = id;
        this.content = content;
        this.sender = sender;
        this.timestamp = LocalDateTime.now();
    }

    public String getContent() {
        return content;
    }

    public User getSender() {
        return sender;
    }
}
