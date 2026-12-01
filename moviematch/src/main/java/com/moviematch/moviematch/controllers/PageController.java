package com.moviematch.moviematch.controllers;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.moviematch.moviematch.moviemodels.MovieInformation;
import com.moviematch.moviematch.moviemodels.MovieRepository;
import com.moviematch.moviematch.sessionmodels.SessionInformation;
import com.moviematch.moviematch.sessionmodels.SessionRepository;
import com.moviematch.moviematch.recommendations.RecommendationDetail;
import com.moviematch.moviematch.recommendations.RecommendationService;
import com.moviematch.moviematch.reviews.MovieReview;
import com.moviematch.moviematch.tmdb.TmdbClient;
import com.moviematch.moviematch.tmdb.TmdbMovie;
import com.moviematch.moviematch.moviecontrollers.movieController;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Pages owned by the UI: login page, home page, user dashboard, host dashboard.
 * (POST /login and POST /logout are handled by auth/LoginController.)
 */
@Controller
public class PageController {

    private final SessionRepository sessionRepo;
    private final MovieRepository movieRepo;
    private final RecommendationService recommendations;
    private final TmdbClient tmdb;

    public PageController(SessionRepository sessionRepo, MovieRepository movieRepo,
                          RecommendationService recommendations, TmdbClient tmdb) {
        this.sessionRepo = sessionRepo;
        this.movieRepo = movieRepo;
        this.recommendations = recommendations;
        this.tmdb = tmdb;
    }

    @GetMapping("/")
    public String root() {
        return "redirect:/home";
    }

    // Home page: a short guide to the site, the user's own numbers,
    // and a row of movie picks from RecommendationService.
    @GetMapping("/home")
    public String home(HttpServletRequest request, Model model) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return "redirect:/login";
        }

        int sessionCount = 0;
        int hostingCount = 0;
        for (SessionInformation session : sessionRepo.findAll()) {
            if (movieController.isInvited(session.getUid(), request)) {
                sessionCount++;
            }
            if (session.isHostedBy(userId)) {
                hostingCount++;
            }
        }

        // "Picked for you": only picks that came from the user's own 8+ reviews.
        // RecommendationService pads its list with popular movies; those are left
        // out here because the page has its own "Popular right now" row.
        List<RecommendationDetail> picks = new ArrayList<>();
        try {
            for (RecommendationDetail pick : recommendations.recommendDetailedForUser(userId)) {
                if (!"Popular on TMDB".equals(pick.reason())) {
                    picks.add(pick);
                }
            }
        } catch (Exception e) {
            System.out.println("Recommendations failed: " + e.getMessage());
        }

        // "Popular right now": always shown (empty if TMDB is not set up or is down).
        List<TmdbMovie> popular = new ArrayList<>();
        try {
            if (tmdb.isConfigured()) {
                popular = tmdb.popular();
            }
        } catch (Exception e) {
            System.out.println("TMDB popular failed: " + e.getMessage());
        }

        model.addAttribute("picks", picks);
        model.addAttribute("popular", popular);
        model.addAttribute("picksHint", picks.isEmpty() ? picksHint(userId) : null);

        model.addAttribute("sessionCount", sessionCount);
        model.addAttribute("hostingCount", hostingCount);
        return "home";
    }

    // Tells the user why "Picked for you" is empty, so they know what to do next.
    private String picksHint(Integer userId) {
        int highRatings = 0;
        try {
            for (MovieReview rating : recommendations.ratingsForUser(userId)) {
                if (rating.getRating() != null && rating.getRating() >= 8) {
                    highRatings++;
                }
            }
        } catch (Exception e) {
            return "We couldn't load your picks right now. Try again in a minute.";
        }
        if (highRatings == 0) {
            return "Rate a movie 8/10 or higher, when you suggest it or in a review, "
                    + "and we'll suggest similar ones here.";
        }
        return "We couldn't find movies similar to the ones you rated 8+ yet. "
                + "Try rating another movie you liked.";
    }

    // The login form. It POSTs to /login, which LoginController handles.
    // LoginController redirects back here with ?error or ?logout.
    @GetMapping("/login")
    public String loginPage(HttpServletRequest request) {
        if (CurrentUserAdvice.currentUserId(request) != null) {
            return "redirect:/home";
        }
        return "auth/login";
    }

    // USER view: every voting session the user can join.
    @Autowired 
    private movieController movieController;

    @GetMapping("/dashboard")
    public String userDashboard(HttpServletRequest request, Model model) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return "redirect:/login";
        }

        List<SessionCard> allSessions = new ArrayList<>();
        int hostingCount = 0;
        for (SessionInformation session : sessionRepo.findAll()) {
            SessionCard card = buildCard(session, userId);
            if (card.isHostedByMe() || movieController.isInvited(session.getUid(), request)) {
                allSessions.add(card);
                if (card.isHostedByMe()) {
                    hostingCount++;
                }
            }
        }

        model.addAttribute("sessions", allSessions);
        model.addAttribute("hostingCount", hostingCount);
        return "dashboard/user";
    }

    // HOST view: only the sessions this user created, with host controls.
    @GetMapping("/host")
    public String hostDashboard(HttpServletRequest request, Model model) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return "redirect:/login";
        }

        List<SessionCard> hostedSessions = new ArrayList<>();
        int totalMovies = 0;
        for (SessionInformation session : sessionRepo.findAll()) {
            if (session.isHostedBy(userId)) {
                SessionCard card = buildCard(session, userId);
                hostedSessions.add(card);
                totalMovies += card.getMovieCount();
            }
        }

        model.addAttribute("sessions", hostedSessions);
        model.addAttribute("totalMovies", totalMovies);
        return "dashboard/host";
    }

    private SessionCard buildCard(SessionInformation session, Integer userId) {
        List<MovieInformation> movies =
                movieRepo.findBySessionOrderByMovieVoteCountDescUidAsc(session);

        String leadingMovie = null;
        int leadingVotes = 0;
        if (!movies.isEmpty() && movies.get(0).getMovieVoteCount() > 0) {
            leadingMovie = movies.get(0).getMovieTitle();
            leadingVotes = movies.get(0).getMovieVoteCount();
        }

        return new SessionCard(session, movies.size(), leadingMovie, leadingVotes,
                session.isHostedBy(userId), movies);
    }
}
