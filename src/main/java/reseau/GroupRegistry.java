package reseau;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server-owned, in-memory state for groups and their message history. */
public final class GroupRegistry {

    private static final int MAX_GROUP_MEMBERS = 100;

    private final List<GroupState> groups = new ArrayList<>();

    public synchronized GroupSnapshot createGroup(String owner, String name) {
        requireText(owner, "Le créateur est invalide.");
        requireText(name, "Le nom du groupe est invalide.");

        if (name.length() > 100) {
            throw new IllegalArgumentException("Le nom du groupe est trop long.");
        }

        GroupState group = new GroupState(UUID.randomUUID().toString(), name, owner);
        group.members.add(owner);
        groups.add(group);
        return snapshot(group);
    }

    public synchronized List<GroupSnapshot> getGroupsFor(String username) {
        List<GroupSnapshot> result = new ArrayList<>();
        for (GroupState group : groups) {
            if (group.members.contains(username)) {
                result.add(snapshot(group));
            }
        }
        return List.copyOf(result);
    }

    public synchronized GroupSnapshot addMember(
            String groupId, String actor, String username) {
        GroupState group = requireGroup(groupId);
        requireOwner(group, actor);
        requireText(username, "Le membre est invalide.");

        if (group.members.contains(username)) {
            throw new IllegalArgumentException("Cet utilisateur est déjà membre.");
        }
        if (group.members.size() >= MAX_GROUP_MEMBERS) {
            throw new IllegalArgumentException("Le groupe a atteint sa limite de membres.");
        }

        group.members.add(username);
        return snapshot(group);
    }

    public synchronized GroupSnapshot removeMember(
            String groupId, String actor, String username) {
        GroupState group = requireGroup(groupId);
        requireOwner(group, actor);
        requireText(username, "Le membre est invalide.");

        if (group.owner.equals(username)) {
            throw new IllegalArgumentException("Le propriétaire ne peut pas être retiré.");
        }
        if (!group.members.remove(username)) {
            throw new IllegalArgumentException("Cet utilisateur n'est pas membre du groupe.");
        }
        return snapshot(group);
    }

    public synchronized List<String> getMembers(String groupId) {
        return List.copyOf(requireGroup(groupId).members);
    }

    public synchronized GroupSnapshot getGroupForMember(String groupId, String username) {
        GroupState group = requireGroup(groupId);
        requireMember(group, username);
        return snapshot(group);
    }

    public synchronized GroupMessage appendMessage(
            String groupId, String sender, String content) {
        GroupState group = requireGroup(groupId);
        requireMember(group, sender);
        requireText(content, "Le message est vide.");

        if (content.length() > 10_000) {
            throw new IllegalArgumentException("Le message est trop long.");
        }

        GroupMessage message = new GroupMessage(
                UUID.randomUUID().toString(), group.id, sender, content, Instant.now().toString());
        group.messages.add(message);
        return message;
    }

    public synchronized List<GroupMessage> getHistory(
            String groupId, String requester, int offset, int limit) {
        GroupState group = requireGroup(groupId);
        requireMember(group, requester);
        if (offset < 0 || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Pagination d'historique invalide.");
        }

        if (offset >= group.messages.size()) {
            return List.of();
        }

        int end = Math.min(group.messages.size(), offset + limit);
        return List.copyOf(group.messages.subList(offset, end));
    }

    private GroupState requireGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("Identifiant de groupe invalide.");
        }
        for (GroupState group : groups) {
            if (group.id.equals(groupId)) {
                return group;
            }
        }
        throw new IllegalArgumentException("Groupe introuvable.");
    }

    private static void requireOwner(GroupState group, String actor) {
        if (!group.owner.equals(actor)) {
            throw new IllegalArgumentException("Seul le propriétaire peut gérer les membres.");
        }
    }

    private static void requireMember(GroupState group, String username) {
        if (username == null || !group.members.contains(username)) {
            throw new IllegalArgumentException("Vous n'êtes pas membre de ce groupe.");
        }
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static GroupSnapshot snapshot(GroupState group) {
        return new GroupSnapshot(group.id, group.name, group.owner, List.copyOf(group.members));
    }

    private static final class GroupState {
        private final String id;
        private final String name;
        private final String owner;
        private final Set<String> members = new LinkedHashSet<>();
        private final List<GroupMessage> messages = new ArrayList<>();

        private GroupState(String id, String name, String owner) {
            this.id = id;
            this.name = name;
            this.owner = owner;
        }
    }

    public record GroupSnapshot(String groupId, String name, String owner, List<String> members) { }

    public record GroupMessage(
            String messageId, String groupId, String from, String content, String timestamp) { }
}
