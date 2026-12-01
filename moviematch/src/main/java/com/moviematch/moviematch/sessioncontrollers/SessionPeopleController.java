package com.moviematch.moviematch.sessioncontrollers;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.moviematch.moviematch.controllers.CurrentUserAdvice;
import com.moviematch.moviematch.moviecontrollers.movieController;
import com.moviematch.moviematch.moviemodels.SessionMember;
import com.moviematch.moviematch.moviemodels.SessionMemberRepository;
import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.sessionmodels.SessionRepository;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Who is in a session: joining with a code, making a new code,
 * and the host removing someone. Inviting by username stays in movieController.
 */
@Controller
public class SessionPeopleController {

    private final SessionRepository sessions;
    private final SessionMemberRepository members;
    private final JoinCodes joinCodes;
    private final movieController movieController;

    public SessionPeopleController(SessionRepository sessions, SessionMemberRepository members,
                                   JoinCodes joinCodes, movieController movieController) {
        this.sessions = sessions;
        this.members = members;
        this.joinCodes = joinCodes;
        this.movieController = movieController;
    }

    // "Join with a code" form on the Sessions page
    @PostMapping("/Asessions/join")
    public String join(@RequestParam String code, HttpServletRequest request,
                       RedirectAttributes redirect) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return "redirect:/login";
        }
        Optional<SessionInformation> found = joinCodes.find(code);
        if (found.isEmpty()) {
            redirect.addFlashAttribute("joinError", "No session has the code \"" + code.trim()
                    + "\". Check it with the host and try again.");
            redirect.addFlashAttribute("joinCode", code.trim());
            return "redirect:/dashboard";
        }
        SessionInformation session = found.get();
        if (session.getSessionEnded()) {
            redirect.addFlashAttribute("joinError", "\"" + session.getSessionTitle()
                    + "\" has ended, so it can't be joined.");
            return "redirect:/dashboard";
        }
        if (!movieController.isInvited(session.getUid(), request)) {
            members.save(new SessionMember(null, session.getUid(), userId.longValue()));
            redirect.addFlashAttribute("joined", "You joined " + session.getSessionTitle() + ".");
        }
        return "redirect:/Asessions/" + session.getUid() + "/movies/main";
    }

    // host: replace the code, e.g. if it was shared with the wrong people
    @PostMapping("/Asessions/{Sid}/code/new")
    public String newCode(@PathVariable long Sid, HttpServletRequest request,
                          RedirectAttributes redirect) {
        SessionInformation session = hostOnly(Sid, request);
        joinCodes.newCode(session);
        redirect.addFlashAttribute("codeChanged", true);
        return "redirect:/Asessions/" + Sid + "/movies/invite";
    }

    // host: take someone out of the session (their vote stays counted)
    @Transactional
    @PostMapping("/Asessions/{Sid}/members/{userId}/remove")
    public String remove(@PathVariable long Sid, @PathVariable long userId,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionInformation session = hostOnly(Sid, request);
        if (session.getHostId() != null && session.getHostId().longValue() == userId) {
            redirect.addFlashAttribute("peopleError", "The host can't be removed.");
            return "redirect:/Asessions/" + Sid + "/movies/invite";
        }
        members.findBySessionIdAndUserId(Sid, userId).ifPresent(members::delete);
        redirect.addFlashAttribute("removed", true);
        return "redirect:/Asessions/" + Sid + "/movies/invite";
    }

    private SessionInformation hostOnly(long Sid, HttpServletRequest request) {
        SessionInformation session = sessions.findById(Sid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        if (!movieController.hostCanAccess(Sid, request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the host can do that.");
        }
        if (session.getSessionEnded()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This session has ended.");
        }
        return session;
    }
}
