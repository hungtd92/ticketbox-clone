package vn.ticketbox.platform.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.lettuce.core.RedisCommandTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class ProblemDetailsAdviceTest {
    private final MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new FailingController())
                    .setControllerAdvice(
                            new ProblemDetailsAdvice(
                                    new io.micrometer.core.instrument.simple.SimpleMeterRegistry()))
                    .build();

    @Test
    void mapsBusinessErrorToProblemDetail() throws Exception {
        mvc.perform(get("/fail").param("required", "value"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.instance").value("/fail"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("example_conflict"))
                .andExpect(
                        jsonPath("$.detail").value("The request conflicts with existing state."));
    }

    @Test
    void preservesSpringMvcStatusAndAddsStableCode() throws Exception {
        mvc.perform(get("/fail"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("http_400"));
    }

    @Test
    void mapsRedisConnectionAndCommandTimeoutsToRetryableProblems() throws Exception {
        for (String kind : new String[] {"connection", "translated", "wrapped"}) {
            mvc.perform(get("/redis-failure").param("kind", kind))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(
                            content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(header().string(HttpHeaders.RETRY_AFTER, "5"))
                    .andExpect(jsonPath("$.instance").value("/redis-failure"))
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.code").value("service_unavailable"))
                    .andExpect(jsonPath("$.retryAfterSeconds").value(5));
        }
    }

    @RestController
    static class FailingController {
        @GetMapping("/redis-failure")
        void redisFailure(@RequestParam("kind") String kind) {
            throw switch (kind) {
                case "connection" -> new RedisConnectionFailureException("Redis is offline");
                case "translated" -> new QueryTimeoutException("Redis timed out");
                default ->
                        new IllegalStateException(
                                new RedisCommandTimeoutException("Redis timed out"));
            };
        }

        @GetMapping("/fail")
        void fail(@RequestParam("required") String required) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "example_conflict",
                    "The request conflicts with existing state.") {};
        }
    }
}
