package services;

import modele.Message;
import modele.Conversation;

import java.util.List;

public class MessageService {

    public void sendMessage(Message message, Conversation conversation) {
        conversation.addMessage(message);
    }

    public List<Message> getHistory(Conversation conversation) {
        return conversation.getMessages();
    }
}