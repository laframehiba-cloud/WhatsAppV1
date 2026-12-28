
package services;

import modele.CallType;
import modele.GroupConversation;
import modele.Meeting;
import modele.User;

import java.util.ArrayList;
import java.util.List;

public class MeetingService {

    private List<Meeting> meetings;

    public MeetingService() {
        meetings = new ArrayList<>();
    }

    // Create a meeting
    public Meeting createMeeting(int id, GroupConversation group,
                                 User creator, CallType type) {

        if (group == null || creator == null || type == null) {
            return null;
        }

        if (!group.isMember(creator)) {
            return null;
        }

        Meeting meeting = new Meeting(id, group, creator, type);
        meetings.add(meeting);

        return meeting;
    }

    // Add a participant
    public boolean addParticipant(Meeting meeting, User user) {
        if (meeting == null || user == null) {
            return false;
        }

        if (!meeting.getGroup().isMember(user)) {
            return false;
        }

        meeting.addParticipant(user);
        return true;
    }

    // Start a meeting
    public void startMeeting(Meeting meeting) {
        if (meeting != null) {
            meeting.start();
        }
    }

    // End a meeting
    public void endMeeting(Meeting meeting) {
        if (meeting != null) {
            meeting.end();
        }
    }

    // Get all meetings
    public List<Meeting> getMeetings() {
        return new ArrayList<>(meetings);
    }

    // Find meeting by ID
    public Meeting findMeetingById(int id) {
        for (Meeting meeting : meetings) {
            if (meeting.getId() == id) {
                return meeting;
            }
        }

        return null;
    }
}
