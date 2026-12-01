package com.moviematch.moviematch.recommendations;

import com.moviematch.moviematch.moviemodels.GENRE;
import com.moviematch.moviematch.moviemodels.MovieInformation;
import com.moviematch.moviematch.moviemodels.MovieRepository;
import com.moviematch.moviematch.reviews.MovieReview;
import com.moviematch.moviematch.reviews.MovieReviewRepository;
import com.moviematch.moviematch.tmdb.TmdbClient;
import com.moviematch.moviematch.tmdb.TmdbMovie;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RecommendationService {
    private static final int MAX_SEED_MOVIES = 6;
    private static final int MAX_RESULTS = 8;
    private final MovieReviewRepository reviewRepository;
    private final TmdbClient tmdbClient;
    // used to count the rating a user gives a movie when they suggest it,
    // and to save TMDB ids we look up for typed-in movies. Null in unit tests.
    private final MovieRepository movieRepository;

    public RecommendationService(
            MovieReviewRepository reviewRepository,
            TmdbClient tmdbClient) {
        this(reviewRepository, tmdbClient, null);
    }

    @Autowired
    public RecommendationService(
            MovieReviewRepository reviewRepository,
            TmdbClient tmdbClient,
            MovieRepository movieRepository) {
        this.reviewRepository = reviewRepository;
        this.tmdbClient = tmdbClient;
        this.movieRepository = movieRepository;
    }
    public List<TmdbMovie> recommendForUser(Integer userId) {
        return recommendDetailedForUser(userId).stream()
                .map(RecommendationDetail::movie)
                .toList();
    }
    public List<RecommendationDetail> recommendDetailedForUser(Integer userId) {
        return recommendDetailedForUser(userId, MAX_RESULTS);
    }

    // Same as above but returns up to `limit` picks (the home page asks for more
    // so the row can be expanded).
    public List<RecommendationDetail> recommendDetailedForUser(Integer userId, int limit) {
        if (userId == null || !tmdbClient.isConfigured()) {
            return List.of();
        }
        List<MovieReview> allReviews = ratingsForUser(userId);
        for (MovieReview review : allReviews) {
            if (review.getRating() != null && review.getRating() >= 8) {
                findMissingTmdbId(review.getMovie());
            }
        }
        Map<Long, MovieReview> uniqueReviews = new LinkedHashMap<>();
        Map<Long, MovieReview> sourceReviews = new LinkedHashMap<>();
        List<MovieReview> manualReviews = new ArrayList<>();
        for (MovieReview review : allReviews) {
            if (review.getMovie() == null || review.getRating() == null) {
                continue;
            }
            Long tmdbId = review.getMovie().getTmdbMovieId();
            if (tmdbId == null || tmdbId <= 0) {
                manualReviews.add(review);
            } else {
                uniqueReviews.putIfAbsent(tmdbId, review);
            }
        }
        Set<Long> alreadyReviewed = new HashSet<>(uniqueReviews.keySet());
        Map<GENRE, Integer> genrePreferences =
                new EnumMap<>(GENRE.class);

        List<MovieReview> preferenceReviews =
                new ArrayList<>(uniqueReviews.values());
        preferenceReviews.addAll(manualReviews);
        for (MovieReview review : preferenceReviews) {
            GENRE genre = review.getMovie().getMovieGenre();

            if (genre != null) {
                int preference = review.getRating() - 5;
                genrePreferences.merge(genre, preference, Integer::sum);
            }
        }
        List<MovieReview> likedReviews = new ArrayList<>();

        for (MovieReview review : uniqueReviews.values()) {
            if (review.getRating() >= 8) {
                likedReviews.add(review);
            }
        }
        likedReviews.sort((a, b) -> {
            int ratingOrder =
                    Integer.compare(b.getRating(), a.getRating());

            if (ratingOrder != 0) {
                return ratingOrder;
            }

            return Long.compare(b.getUid(), a.getUid());
        });
        Map<Long, ScoredMovie> candidates = new LinkedHashMap<>();
        int seedCount = 0;
        for (MovieReview likedReview : likedReviews) {
            if (seedCount >= MAX_SEED_MOVIES) {
                break;
            }
            seedCount++;
            long tmdbId =
                    likedReview.getMovie().getTmdbMovieId();
            sourceReviews.put(tmdbId, likedReview);
            try {
                List<TmdbMovie> recommendations =
                        tmdbClient.recommendations(tmdbId);
                if (recommendations == null) {
                    continue;
                }
                for (int i = 0; i < recommendations.size(); i++) {
                    TmdbMovie movie = recommendations.get(i);
                    if (movie == null || movie.getId() <= 0) {
                        continue;
                    }
                    if (alreadyReviewed.contains(movie.getId())) {
                        continue;
                    }
                    int points =
                            likedReview.getRating() * 3
                            + Math.max(1, 10 - i);
                    ScoredMovie candidate = candidates.computeIfAbsent(
                            movie.getId(),
                            id -> new ScoredMovie(movie)
                    );
                    candidate.points += points;
                    candidate.sourceMovieIds.add(tmdbId);
                }
            } catch (RuntimeException exception) {
            }
        }
        if (candidates.size() < limit) {
            try {
                List<TmdbMovie> popularMovies = tmdbClient.popular();
                if (popularMovies != null) {
                    for (TmdbMovie movie : popularMovies) {
                        if (movie != null
                                && movie.getId() > 0
                                && !alreadyReviewed.contains(movie.getId())) {

                            candidates.putIfAbsent(
                                    movie.getId(),
                                    new ScoredMovie(movie)
                            );
                        }
                    }
                }
            } catch (RuntimeException exception) {
            }
        }
        List<ScoredMovie> ranked = new ArrayList<>(candidates.values());
        ranked.sort((a, b) ->
                Integer.compare(
                        finalScore(b, genrePreferences),
                        finalScore(a, genrePreferences)
                )
        );
        List<ScoredMovie> selected = new ArrayList<>();
        Set<Long> selectedIds = new HashSet<>();
        int sourceCount = Math.min(
                likedReviews.size(),
                MAX_SEED_MOVIES
        );
        if (sourceCount > 0) {
            int quota = Math.max(1, limit / sourceCount);
            for (int round = 0; round < quota; round++) {
                for (int i = 0; i < sourceCount; i++) {
                    long sourceId = likedReviews.get(i)
                            .getMovie().getTmdbMovieId();

                    for (ScoredMovie candidate : ranked) {
                        if (candidate.sourceMovieIds.contains(sourceId)
                                && selectedIds.add(candidate.movie.getId())) {
                            selected.add(candidate);
                            break;
                        }
                    }
                }
            }
        }
        for (ScoredMovie candidate : ranked) {
            if (selected.size() >= limit) {
                break;
            }

            if (selectedIds.add(candidate.movie.getId())) {
                selected.add(candidate);
            }
        }
        return selected.stream()
                .limit(limit)
                .map(candidate -> new RecommendationDetail(
                        candidate.movie,
                        reasonFor(candidate, sourceReviews)
                ))
                .toList();
        }
    // The user's reviews, plus the rating they gave each movie they suggested.
    // A suggestion counts like a review unless they also reviewed that movie.
    // The suggestion ratings are not saved as reviews; they only exist here.
    public List<MovieReview> ratingsForUser(Integer userId) {
        List<MovieReview> ratings = new ArrayList<>(
                reviewRepository.findByAuthorUserIdOrderByUidDesc(userId));
        if (movieRepository == null) {
            return ratings;
        }
        Set<Long> reviewedMovies = new HashSet<>();
        for (MovieReview review : ratings) {
            if (review.getMovie() != null) {
                reviewedMovies.add(review.getMovie().getUid());
            }
        }
        for (MovieInformation movie : movieRepository.findByAddedByUserId(userId)) {
            int rating = movie.getMovieRating();
            if (rating < 1 || rating > 10 || reviewedMovies.contains(movie.getUid())) {
                continue;
            }
            MovieReview fromSuggestion = new MovieReview();
            fromSuggestion.setUid(-movie.getUid()); // negative so it never matches a real review
            fromSuggestion.setMovie(movie);
            fromSuggestion.setAuthorUserId(userId);
            fromSuggestion.setRating(rating);
            ratings.add(fromSuggestion);
        }
        return ratings;
    }

    // Movies typed in by hand have no TMDB id, so TMDB can't recommend anything
    // for them. Look the title up once and save the id on the movie.
    private void findMissingTmdbId(MovieInformation movie) {
        if (movie == null || movie.getTmdbMovieId() != null
                || movie.getMovieTitle() == null || movie.getMovieTitle().isBlank()) {
            return;
        }
        try {
            List<TmdbMovie> results = tmdbClient.search(movie.getMovieTitle().trim());
            if (results == null || results.isEmpty()) {
                return;
            }
            TmdbMovie best = results.get(0);
            for (TmdbMovie result : results) {
                boolean sameTitle = result.getTitle().equalsIgnoreCase(movie.getMovieTitle().trim());
                boolean sameYear = movie.getMovieYear() == null || movie.getMovieYear().isBlank()
                        || movie.getMovieYear().equals(result.getYear());
                if (sameTitle && sameYear) {
                    best = result;
                    break;
                }
            }
            movie.setTmdbMovieId(best.getId());
            if (movieRepository != null) {
                movieRepository.save(movie);
            }
        } catch (RuntimeException exception) {
            // TMDB down: skip this movie for now
        }
    }

    private String reasonFor(
            ScoredMovie candidate,
            Map<Long, MovieReview> sourceReviews) {
        List<String> sources = new ArrayList<>();
        for (Map.Entry<Long, MovieReview> entry
                : sourceReviews.entrySet()) {
            if (!candidate.sourceMovieIds.contains(entry.getKey())) {
                continue;
            }
            MovieReview review = entry.getValue();
            if (review.getMovie() == null) {
                continue;
            }
            String title = review.getMovie().getMovieTitle();
            if (title == null || title.isBlank()) {
                continue;
            }
            sources.add(title + " (" + review.getRating() + "/10)");
            if (sources.size() == 2) {
                break;
            }
        }
        if (sources.isEmpty()) {
            return "Popular on TMDB";
        }
        return "Because you rated " + String.join(" and ", sources);
    }
    private int finalScore(
            ScoredMovie candidate,
            Map<GENRE, Integer> genrePreferences) {
        GENRE genre = candidate.movie.getGenre();
        if (genre == null) {
            return candidate.points;
        }
        int preference = genrePreferences.getOrDefault(genre, 0);
        int genreBonus = Math.max(-12, Math.min(12, preference * 2));
        return candidate.points + genreBonus;
    }
    private static class ScoredMovie {
        private final TmdbMovie movie;
        private int points;
        private final Set<Long> sourceMovieIds = new HashSet<>();
        private ScoredMovie(TmdbMovie movie) {
            this.movie = movie;
            this.points = 0;
        }
    }
}