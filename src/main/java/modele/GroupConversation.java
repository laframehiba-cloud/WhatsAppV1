
package modele;

import java.util.ArrayList;
import java.util.List;

public class GroupConversation extends Conversation {

    private String name;
    private String description;
    private User createdBy;
    private List<User> members;
    private List<User> admins;

    public GroupConversation(int id, String name, User createdBy) {
        super(id);

        this.name = name;
        this.description = "";
        this.createdBy = createdBy;

        this.members = new ArrayList<>();
        this.admins = new ArrayList<>();

        // The creator is automatically a member and an admin
        this.members.add(createdBy);
        this.admins.add(createdBy);
    }

    public void addMember(User user) {
        if (user != null && !members.contains(user)) {
            members.add(user);
        }
    }

    public void removeMember(User user) {
        if (user != null && !user.equals(createdBy)) {
            members.remove(user);
            admins.remove(user);
        }
    }

    public boolean isMember(User user) {
        return members.contains(user);
    }

    public boolean isAdmin(User user) {
        return admins.contains(user);
    }
    public void addAdmin(User user) {
        if (user != null && members.contains(user) && !admins.contains(user)) {
            admins.add(user);
        }
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public List<User> getMembers() {
        return members;
    }

    public List<User> getAdmins() {
        return admins;
    }
}
