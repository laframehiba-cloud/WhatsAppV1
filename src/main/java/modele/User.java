
package modele;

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
}
