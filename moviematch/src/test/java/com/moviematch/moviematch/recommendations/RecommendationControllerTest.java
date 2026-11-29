package com.moviematch.moviematch.recommendations;

import com.moviematch.moviematch.tmdb.TmdbMovie;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RecommendationControllerTest {
    @Test
    void loggedOutUserCannotAccessRecommendations() {
        RecommendationService service =
                mock(RecommendationService.class);
        RecommendationController controller =
                new RecommendationController(service);
        MockHttpServletRequest request =
                new MockHttpServletRequest();
        ResponseEntity<List<TmdbMovie>> response =
                controller.getRecommendations(request);
        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(service);
    }
    @Test
    void loggedOutUserCannotAccessExplainedRecommendations() {
        RecommendationService service =
                mock(RecommendationService.class);
        RecommendationController controller =
                new RecommendationController(service);
        MockHttpServletRequest request =
                new MockHttpServletRequest();
        ResponseEntity<List<RecommendationDetail>> response =
                controller.getExplainedRecommendations(request);
        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(service);
    }
}
