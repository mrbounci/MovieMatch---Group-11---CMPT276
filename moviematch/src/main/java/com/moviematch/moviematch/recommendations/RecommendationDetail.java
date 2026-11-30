package com.moviematch.moviematch.recommendations;

import com.moviematch.moviematch.tmdb.TmdbMovie;

public record RecommendationDetail(
        TmdbMovie movie,
        String reason
) {
}