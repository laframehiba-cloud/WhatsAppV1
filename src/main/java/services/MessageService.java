
package services;

import modele.Message;
import modele.Conversation;

import java.util.List;

public class MessageService {

    public boolean sendMessage(Message message, Conversation conversation) {

        if (message == null || conversation == null) {
            return false;
        }

        conversation.addMessage(message);
        return true;
    }

    public List<Message> getHistory(Conversation conversation) {

        if (conversation == null) {
            return List.of();
        }

        return conversation.getMessages();
    }
}
