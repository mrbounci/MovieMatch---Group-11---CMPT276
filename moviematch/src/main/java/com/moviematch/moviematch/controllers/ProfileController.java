package com.moviematch.moviematch.controllers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import com.moviematch.moviematch.models.users;
import com.moviematch.moviematch.models.usersrepository;
import com.moviematch.moviematch.moviecontrollers.movieController;
import com.moviematch.moviematch.moviemodels.GENRE;
import com.moviematch.moviematch.moviemodels.MovieInformation;
import com.moviematch.moviematch.moviemodels.MovieRepository;
import com.moviematch.moviematch.moviemodels.MovieVoteRepository;
import com.moviematch.moviematch.moviemodels.SessionMember;
import com.moviematch.moviematch.moviemodels.SessionMemberRepository;
import com.moviematch.moviematch.moviemodels.Vote;
import com.moviematch.moviematch.recommendations.RecommendationService;
import com.moviematch.moviematch.reviews.MovieReview;
import com.moviematch.moviematch.reviews.MovieReviewRepository;
import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.sessionmodels.SessionRepository;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Profile pages: /profile (you) and /profile/{id} (someone else).
 * On someone else's profile you only see sessions, movies and reviews
 * from sessions you are in too (admins see everything).
 */
@Controller
public class ProfileController {

    private static final int RECENT = 5;
    private static final int MAX_SUGGESTED = 20;

    private final usersrepository usersRepo;
    private final SessionRepository sessionRepo;
    private final SessionMemberRepository memberRepo;
    private final MovieRepository movieRepo;
    private final MovieVoteRepository voteRepo;
    private final MovieReviewRepository reviewRepo;
    private final RecommendationService recommendations;
    private final movieController movieController;

    public ProfileController(usersrepository usersRepo, SessionRepository sessionRepo,
                             SessionMemberRepository memberRepo, MovieRepository movieRepo,
                             MovieVoteRepository voteRepo, MovieReviewRepository reviewRepo,
                             RecommendationService recommendations, movieController movieController) {
        this.usersRepo = usersRepo;
        this.sessionRepo = sessionRepo;
        this.memberRepo = memberRepo;
        this.movieRepo = movieRepo;
        this.voteRepo = voteRepo;
        this.reviewRepo = reviewRepo;
        this.recommendations = recommendations;
        this.movieController = movieController;
    }

    // one session on a profile, with the winner's title if it has ended
    public record ProfileSession(SessionInformation session, boolean hosting, String winner) {}

    // one vote on your own profile
    public record ProfileVote(MovieInformation movie, SessionInformation session) {}

    @GetMapping("/profile")
    public String myProfile(HttpServletRequest request) {
        Integer me = CurrentUserAdvice.currentUserId(request);
        if (me == null) {
            return "redirect:/login";
        }
        return "redirect:/profile/" + me;
    }

    @GetMapping("/profile/{id}")
    public String profile(@PathVariable int id, HttpServletRequest request, Model model) {
        Integer me = CurrentUserAdvice.currentUserId(request);
        if (me == null) {
            return "redirect:/login";
        }
        users person = usersRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        boolean isMe = me == id;

        // which sessions the viewer can see (cached so each is checked once)
        Map<Long, Boolean> canSee = new HashMap<>();

        // sessions: hosted ones, then ones they joined
        Map<Long, ProfileSession> sessions = new LinkedHashMap<>();
        int hosting = 0;
        for (SessionInformation session : sessionRepo.findAll()) {
            if (session.isHostedBy(id)) {
                hosting++;
                sessions.put(session.getUid(), new ProfileSession(session, true, winnerOf(session)));
            }
        }
        for (SessionMember member : memberRepo.findMembersByUserId((long) id)) {
            if (!sessions.containsKey(member.getSessionId())) {
                sessionRepo.findById(member.getSessionId()).ifPresent(session ->
                        sessions.put(session.getUid(), new ProfileSession(session, false, winnerOf(session))));
            }
        }
        int sessionCount = sessions.size();
        List<ProfileSession> visibleSessions = new ArrayList<>();
        for (ProfileSession entry : sessions.values()) {
            if (visible(entry.session(), request, canSee)) {
                visibleSessions.add(entry);
            }
        }
        // open sessions first, newest first
        visibleSessions.sort((a, b) -> {
            if (a.session().getSessionEnded() != b.session().getSessionEnded()) {
                return a.session().getSessionEnded() ? 1 : -1;
            }
            return Long.compare(b.session().getUid(), a.session().getUid());
        });

        // movies they suggested (newest first)
        List<MovieInformation> allSuggested = new ArrayList<>(movieRepo.findByAddedByUserId(id));
        allSuggested.sort((a, b) -> Long.compare(b.getUid(), a.getUid()));
        List<MovieInformation> suggested = new ArrayList<>();
        for (MovieInformation movie : allSuggested) {
            if (suggested.size() < MAX_SUGGESTED && visible(movie.getSession(), request, canSee)) {
                suggested.add(movie);
            }
        }

        // reviews (newest first)
        List<MovieReview> allReviews = reviewRepo.findByAuthorUserIdOrderByUidDesc(id);
        List<MovieReview> reviews = new ArrayList<>();
        for (MovieReview review : allReviews) {
            if (reviews.size() < RECENT && review.getMovie() != null
                    && visible(review.getMovie().getSession(), request, canSee)) {
                reviews.add(review);
            }
        }

        // votes: only on your own profile, since votes are private
        List<Vote> allVotes = voteRepo.findByUserIdOrderByUidDesc((long) id);
        List<ProfileVote> votes = new ArrayList<>();
        if (isMe) {
            for (Vote vote : allVotes) {
                if (votes.size() == RECENT) {
                    break;
                }
                MovieInformation movie = movieRepo.findById(vote.getMovieId()).orElse(null);
                SessionInformation session = sessionRepo.findById(vote.getSessionId()).orElse(null);
                if (movie != null && session != null) {
                    votes.add(new ProfileVote(movie, session));
                }
            }
        }

        // ratings: reviews plus ratings given when suggesting a movie
        int ratingTotal = 0;
        int ratingCount = 0;
        Map<GENRE, Integer> liked = new HashMap<>();
        for (MovieReview rating : recommendations.ratingsForUser(id)) {
            if (rating.getRating() == null) {
                continue;
            }
            ratingTotal += rating.getRating();
            ratingCount++;
            if (rating.getRating() >= 7 && rating.getMovie() != null && rating.getMovie().getMovieGenre() != null) {
                liked.merge(rating.getMovie().getMovieGenre(), 1, Integer::sum);
            }
        }
        List<String> favouriteGenres = liked.entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .limit(3)
                .map(entry -> People.genreLabel(entry.getKey()))
                .toList();

        model.addAttribute("person", person);
        model.addAttribute("personName", People.label(person));
        model.addAttribute("isMe", isMe);
        model.addAttribute("sessionCount", sessionCount);
        model.addAttribute("hostingCount", hosting);
        model.addAttribute("suggestedCount", allSuggested.size());
        model.addAttribute("reviewCount", allReviews.size());
        model.addAttribute("voteCount", allVotes.size());
        model.addAttribute("averageRating", ratingCount == 0 ? null
                : String.format("%.1f", (double) ratingTotal / ratingCount));
        model.addAttribute("favouriteGenres", favouriteGenres);
        model.addAttribute("sessions", visibleSessions);
        model.addAttribute("suggested", suggested);
        model.addAttribute("reviews", reviews);
        model.addAttribute("votes", votes);
        return "profile";
    }

    private boolean visible(SessionInformation session, HttpServletRequest request, Map<Long, Boolean> canSee) {
        if (session == null) {
            return false;
        }
        return canSee.computeIfAbsent(session.getUid(),
                sessionId -> movieController.isInvited(sessionId, request));
    }

    private String winnerOf(SessionInformation session) {
        if (!session.getSessionEnded() || session.getWinningMovie() == null) {
            return null;
        }
        return movieRepo.findById(session.getWinningMovie()).map(MovieInformation::getMovieTitle).orElse(null);
    }
}
