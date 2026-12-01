package com.moviematch.moviematch.recommendations;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import com.moviematch.moviematch.reviews.MovieReview;
import com.moviematch.moviematch.tmdb.TmdbClient;
import com.moviematch.moviematch.tmdb.TmdbMovie;

/**
 * The "Picked for you" and "Popular right now" rows, shared by the home page
 * and the "Submit a movie" page (templates/fragments/movie-ideas.html).
 * Adds ${picks}, ${picksHint} and ${popular} to the model.
 */
@Component
public class MovieIdeas {

    // the rows show 8 at first, then 12 more each time you press "Show more"
    private static final int MAX_PICKS = 32;
    private static final int MAX_POPULAR = 44;

    private final RecommendationService recommendations;
    private final TmdbClient tmdb;

    public MovieIdeas(RecommendationService recommendations, TmdbClient tmdb) {
        this.recommendations = recommendations;
        this.tmdb = tmdb;
    }

    public void addTo(Model model, Integer userId) {
        // only picks that came from the user's own 8+ ratings; the service pads
        // its list with popular movies, which have their own row here
        List<RecommendationDetail> picks = new ArrayList<>();
        try {
            for (RecommendationDetail pick : recommendations.recommendDetailedForUser(userId, MAX_PICKS)) {
                if (!"Popular on TMDB".equals(pick.reason())) {
                    picks.add(pick);
                }
            }
        } catch (Exception e) {
            System.out.println("Recommendations failed: " + e.getMessage());
        }

        List<TmdbMovie> popular = new ArrayList<>();
        try {
            if (tmdb.isConfigured()) {
                popular = tmdb.popular(MAX_POPULAR);
            }
        } catch (Exception e) {
            System.out.println("TMDB popular failed: " + e.getMessage());
        }

        model.addAttribute("picks", picks);
        model.addAttribute("popular", popular);
        model.addAttribute("picksHint", picks.isEmpty() ? picksHint(userId) : null);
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
}
