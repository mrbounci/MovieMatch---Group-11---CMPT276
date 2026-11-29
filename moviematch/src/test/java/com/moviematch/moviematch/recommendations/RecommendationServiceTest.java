package com.moviematch.moviematch.recommendations;

import com.moviematch.moviematch.moviemodels.GENRE;
import com.moviematch.moviematch.moviemodels.MovieInformation;
import com.moviematch.moviematch.reviews.MovieReview;
import com.moviematch.moviematch.reviews.MovieReviewRepository;
import com.moviematch.moviematch.tmdb.TmdbClient;
import com.moviematch.moviematch.tmdb.TmdbMovie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecommendationServiceTest {
    @Mock
    private MovieReviewRepository reviewRepository;
    @Mock
    private TmdbClient tmdbClient;
    private RecommendationService service;
    private static final int USER_ID = 1;

    @BeforeEach
    void setUp() {
        service = new RecommendationService(
                reviewRepository, tmdbClient);
    }
    @Test
    void nullUserReturnsEmptyList() {
        List<TmdbMovie> result =
                service.recommendForUser(null);
        assertThat(result).isEmpty();
        verifyNoInteractions(reviewRepository, tmdbClient);
    }
    @Test
    void missingTmdbTokenReturnsEmptyList() {
        when(tmdbClient.isConfigured()).thenReturn(false);
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result).isEmpty();
        verifyNoInteractions(reviewRepository);
    }
    @Test
    void newUserGetsPopularMovies() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of());
        when(tmdbClient.popular()).thenReturn(List.of(
                movie(201, "Popular One", 18),
                movie(202, "Popular Two", 28)
        ));
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result)
                .extracting(TmdbMovie::getId)
                .containsExactly(201L, 202L);
        verify(tmdbClient, never())
                .recommendations(anyLong());
    }
    @Test
    void onlyHighlyRatedMoviesAreUsedAsSeeds() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        MovieReview liked =
                review(1, 101, 10, GENRE.Drama);
        MovieReview disliked =
                review(2, 102, 2, GENRE.Horror);
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(disliked, liked));
        when(tmdbClient.recommendations(101L))
                .thenReturn(List.of(
                        movie(201, "Drama Suggestion", 18)
                ));
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result)
                .extracting(TmdbMovie::getId)
                .contains(201L);
        verify(tmdbClient).recommendations(101L);
        verify(tmdbClient, never()).recommendations(102L);
    }
    @Test
    void removesReviewedMoviesAndDuplicates() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        MovieReview liked =
                review(1, 101, 10, GENRE.Drama);
        MovieReview alreadyReviewed =
                review(2, 200, 5, GENRE.Drama);
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(
                        alreadyReviewed, liked
                ));
        when(tmdbClient.recommendations(101L))
                .thenReturn(List.of(
                        movie(200, "Already Reviewed", 18),
                        movie(201, "Movie A", 18),
                        movie(201, "Movie A Duplicate", 18),
                        movie(202, "Movie B", 18)
                ));
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result)
                .extracting(TmdbMovie::getId)
                .containsExactly(201L, 202L);
    }
    @Test
    void balancesMultipleLikedMovies() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        MovieReview hunt =
                review(1, 101, 10, GENRE.Drama);
        MovieReview interstellar =
                review(2, 102, 8, GENRE.SciFi);
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(interstellar, hunt));
        List<TmdbMovie> dramaMovies = new ArrayList<>();
        List<TmdbMovie> sciFiMovies = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            dramaMovies.add(
                    movie(201 + i, "Drama " + i, 18));
            sciFiMovies.add(
                    movie(301 + i, "SciFi " + i, 878));
        }
        when(tmdbClient.recommendations(101L))
                .thenReturn(dramaMovies);
        when(tmdbClient.recommendations(102L))
                .thenReturn(sciFiMovies);
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result).hasSize(8);
        long dramaCount = result.stream()
                .filter(m -> m.getId() >= 201
                        && m.getId() <= 206)
                .count();
        long sciFiCount = result.stream()
                .filter(m -> m.getId() >= 301
                        && m.getId() <= 306)
                .count();
        assertThat(dramaCount).isEqualTo(4);
        assertThat(sciFiCount).isEqualTo(4);
    }
    @Test
    void negativeGenrePreferenceLowersRanking() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        MovieReview likedDrama =
                review(1, 101, 10, GENRE.Drama);
        MovieReview dislikedHorror =
                review(2, 102, 2, GENRE.Horror);
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(
                        dislikedHorror, likedDrama
                ));
        when(tmdbClient.recommendations(101L))
                .thenReturn(List.of(
                        movie(201, "Horror Candidate", 27),
                        movie(202, "Drama Candidate", 18)
                ));
        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);
        assertThat(result)
                .extracting(TmdbMovie::getId)
                .containsExactly(202L, 201L);
    }
    @Test
    void tmdbFailureFallsBackToPopularMovies() {
        when(tmdbClient.isConfigured()).thenReturn(true);

        MovieReview liked =
                review(1, 101, 10, GENRE.Drama);

        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(liked));

        when(tmdbClient.recommendations(101L))
                .thenThrow(
                        new ResourceAccessException("TMDB offline")
                );

        when(tmdbClient.popular())
                .thenReturn(List.of(
                        movie(301, "Fallback Movie", 18)
                ));

        List<TmdbMovie> result =
                service.recommendForUser(USER_ID);

        assertThat(result)
                .extracting(TmdbMovie::getId)
                .containsExactly(301L);
    }
    @Test
    void explainsWhyMovieWasRecommended() {
        when(tmdbClient.isConfigured()).thenReturn(true);
        MovieReview hunt = review(1, 101, 10, GENRE.Drama);
        hunt.getMovie().setMovieTitle("The Hunt");
        when(reviewRepository
                .findByAuthorUserIdOrderByUidDesc(USER_ID))
                .thenReturn(List.of(hunt));
        when(tmdbClient.recommendations(101L))
                .thenReturn(List.of(
                        movie(201, "Terribly Happy", 18)
                ));
        List<RecommendationDetail> result =
                service.recommendDetailedForUser(USER_ID);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).movie().getTitle())
                .isEqualTo("Terribly Happy");
        assertThat(result.get(0).reason())
                .contains("The Hunt", "10/10");
        }
    private MovieReview review(
            long reviewId,
            long tmdbId,
            int rating,
            GENRE genre) {
        MovieInformation movie = new MovieInformation();
        movie.setTmdbMovieId(tmdbId);
        movie.setMovieGenre(genre);
        MovieReview review = new MovieReview();
        review.setUid(reviewId);
        review.setAuthorUserId(USER_ID);
        review.setRating(rating);
        review.setReviewText("Test review");
        review.setMovie(movie);
        return review;
    }
    private TmdbMovie movie(
            long id,
            String title,
            int tmdbGenreId) {
        Map<String, Object> json = new HashMap<>();
        json.put("id", id);
        json.put("title", title);
        json.put("genre_ids", List.of(tmdbGenreId));
        return TmdbMovie.fromJson(json);
    }
}
