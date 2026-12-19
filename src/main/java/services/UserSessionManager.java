package services;

import modele.User;

import java.util.ArrayList;
import java.util.List;

public class UserSessionManager {

    private List<User> connectedUsers;

    public UserSessionManager() {
        connectedUsers = new ArrayList<>();
    }

    public void connectUser(User user) {
        if (!connectedUsers.contains(user)) {
            connectedUsers.add(user);
            user.setOnline(true);
        }
    }

    public void disconnectUser(User user) {
        if (connectedUsers.remove(user)) {
            user.setOnline(false);
        }
    }

    public List<User> getConnectedUsers() {
        return new ArrayList<>(connectedUsers);
    }
}