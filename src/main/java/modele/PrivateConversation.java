
package modele;

public class PrivateConversation extends Conversation {

    private User user1;
    private User user2;

    public PrivateConversation(int id, User user1, User user2) {
        super(id);
        this.user1 = user1;
        this.user2 = user2;
    }
    public User getUser1() {
        return user1;
    }

    public User getUser2() {
        return user2;
    }
}
