
package modele;

import java.util.Objects;

public class User {

    private int id;
    private String username;
    private boolean online;

    public User(int id, String username) {
        this.id = id;
        this.username = username;
        this.online = false;
    }

    public String getUsername() {
        return username;
    }

    public boolean isOnline() {
        return online;
    }

    public void setOnline(boolean online) {
        this.online = online;
    }
    public int getId() {

        return id;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof User)) return false;

        User user = (User) obj;
        return id == user.id;
    }

    @Override
    public int hashCode() {

        return Objects.hash(id);
    }
}
