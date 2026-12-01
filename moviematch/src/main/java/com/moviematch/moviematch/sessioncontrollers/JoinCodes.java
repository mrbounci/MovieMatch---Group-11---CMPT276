package com.moviematch.moviematch.sessioncontrollers;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.sessionmodels.SessionRepository;

/**
 * Join codes: a short code the host shares so people can join a session
 * themselves, instead of the host inviting each username.
 */
@Component
public class JoinCodes {

    // no 0/O or 1/I/L, so codes are easy to read out loud
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 6;

    private final SessionRepository sessions;
    private final SecureRandom random = new SecureRandom();

    public JoinCodes(SessionRepository sessions) {
        this.sessions = sessions;
    }

    // The session's code, making one first if it doesn't have one yet.
    public String codeFor(SessionInformation session) {
        if (session.getJoinCode() == null || session.getJoinCode().isBlank()) {
            return newCode(session);
        }
        return session.getJoinCode();
    }

    // Replaces the code (the old one stops working).
    public String newCode(SessionInformation session) {
        String code;
        do {
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < LENGTH; i++) {
                builder.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
            }
            code = builder.toString();
        } while (sessions.findByJoinCode(code).isPresent());
        session.setJoinCode(code);
        sessions.save(session);
        return code;
    }

    // Finds the session for a code the user typed (any case, spaces and dashes ignored).
    public Optional<SessionInformation> find(String typed) {
        if (typed == null) {
            return Optional.empty();
        }
        String code = typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (code.length() != LENGTH) {
            return Optional.empty();
        }
        return sessions.findByJoinCode(code);
    }
}
