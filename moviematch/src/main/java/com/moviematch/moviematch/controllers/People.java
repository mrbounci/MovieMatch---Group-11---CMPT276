package com.moviematch.moviematch.controllers;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.moviematch.moviematch.models.users;
import com.moviematch.moviematch.models.usersrepository;
import com.moviematch.moviematch.moviemodels.GENRE;
import com.moviematch.moviematch.moviemodels.SessionMember;
import com.moviematch.moviematch.moviemodels.SessionMemberRepository;
import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.sessionmodels.SessionRepository;

/**
 * Small helpers for templates, used as ${@people.name(id)} so pages can show
 * names and link to profiles without every controller adding them to the model.
 */
@Component("people")
public class People {

    private final usersrepository users;
    private final SessionRepository sessions;
    private final SessionMemberRepository members;

    public People(usersrepository users, SessionRepository sessions, SessionMemberRepository members) {
        this.users = users;
        this.sessions = sessions;
        this.members = members;
    }

    // display name for a user id, e.g. on a review
    public String name(Number userId) {
        if (userId == null) {
            return "Unknown";
        }
        return users.findById(userId.intValue())
                .map(People::label)
                .orElse("Deleted user");
    }

    // everyone in a session: the host first, then members in the order they joined
    public List<users> inSession(long sessionId) {
        List<users> people = new ArrayList<>();
        SessionInformation session = sessions.findById(sessionId).orElse(null);
        if (session == null) {
            return people;
        }
        if (session.getHostId() != null) {
            users.findById(session.getHostId()).ifPresent(people::add);
        }
        for (SessionMember member : members.findMembersBySessionIdOrderByUidAsc(sessionId)) {
            if (session.isHostedBy(member.getUserId().intValue())) {
                continue;
            }
            users.findById(member.getUserId().intValue()).ifPresent(people::add);
        }
        return people;
    }

    public static String label(users user) {
        if (user.getDisplayname() != null && !user.getDisplayname().isBlank()) {
            return user.getDisplayname();
        }
        return user.getUsername();
    }

    public static String genreLabel(GENRE genre) {
        if (genre == null) {
            return "";
        }
        return genre == GENRE.SciFi ? "Sci-Fi" : genre.name();
    }
}
