
package services;

import modele.GroupConversation;
import modele.User;

import java.util.ArrayList;
import java.util.List;

public class GroupService {

    private List<GroupConversation> groups;

    public GroupService() {
        groups = new ArrayList<>();
    }

    // Create a new group
    public GroupConversation createGroup(int id, String name, User creator) {
        GroupConversation group = new GroupConversation(id, name, creator);
        groups.add(group);
        return group;
    }

    // Add a member to a group
    public boolean addMember(GroupConversation group, User requester, User newMember) {
        if (group == null || requester == null || newMember == null) {
            return false;
        }

        if (!group.isAdmin(requester)) {
            return false;
        }

        if (group.isMember(newMember)) {
            return false;
        }

        group.addMember(newMember);
        return true;
    }

    // Remove a member from a group
    public boolean removeMember(GroupConversation group, User requester, User member) {
        if (group == null || requester == null || member == null) {
            return false;
        }

        if (!group.isAdmin(requester)) {
            return false;
        }

        if (!group.isMember(member)) {
            return false;
        }

        group.removeMember(member);
        return true;
    }

    // Promote a member to admin
    public boolean promoteToAdmin(GroupConversation group, User requester, User member) {
        if (group == null || requester == null || member == null) {
            return false;
        }

        if (!group.isAdmin(requester) || !group.isMember(member)) {
            return false;
        }

        group.addAdmin(member);
        return true;
    }

    // Get all groups
    public List<GroupConversation> getGroups() {
        return new ArrayList<>(groups);
    }

    // Find a group by ID
    public GroupConversation findGroupById(int id) {
        for (GroupConversation group : groups) {
            if (group.getId() == id) {
                return group;
            }
        }

        return null;
    }
}