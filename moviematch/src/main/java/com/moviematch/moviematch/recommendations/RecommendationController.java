package com.moviematch.moviematch.recommendations;

import com.moviematch.moviematch.controllers.CurrentUserAdvice;
import com.moviematch.moviematch.tmdb.TmdbMovie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
public class RecommendationController {
    private final RecommendationService recommendationService;
    public RecommendationController(
            RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }
    @GetMapping("/api/recommendations")
    public ResponseEntity<List<TmdbMovie>> getRecommendations(
            HttpServletRequest request) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        List<TmdbMovie> movies =
                recommendationService.recommendForUser(userId);
        return ResponseEntity.ok(movies);
    }
    @GetMapping("/api/recommendations/explained")
    public ResponseEntity<List<RecommendationDetail>>
            getExplainedRecommendations(HttpServletRequest request) {
        Integer userId = CurrentUserAdvice.currentUserId(request);
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(
                recommendationService.recommendDetailedForUser(userId)
        );
    }
}