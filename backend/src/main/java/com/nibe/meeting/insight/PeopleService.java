package com.nibe.meeting.insight;

import com.nibe.meeting.insight.MeetingSource.Person;
import com.nibe.meeting.meeting.Meeting;
import com.nibe.meeting.meeting.ParticipantRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** The people a task can be given to. */
@Component
class PeopleService {

    private final ParticipantRepository participants;

    PeopleService(ParticipantRepository participants) {
        this.participants = participants;
    }

    List<Person> of(Meeting meeting) {
        List<Person> people = new ArrayList<>();
        participants.findByMeetingIdOrderByCreatedAt(meeting.getId())
                .forEach(p -> people.add(new Person(p.getDisplayName(), p.getId())));
        String owner = meeting.getOwner().getDisplayName();
        if (people.stream().noneMatch(p -> p.name().equalsIgnoreCase(owner))) {
            people.add(new Person(owner, null));
        }
        return people;
    }
}
