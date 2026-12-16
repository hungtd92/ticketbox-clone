package vn.ticketbox;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HealthControllerTest {

    private final HealthEndpoint actuator = mock(HealthEndpoint.class);
    private final MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new HealthController(actuator)).build();

    @Test
    void returnsEmpty200WhenActuatorIsUp() throws Exception {
        var version = System.getenv().getOrDefault("APP_VERSION", "dev");
        when(actuator.health()).thenReturn(Health.up().build());

        mvc.perform(get("/healthz"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-App-Version", version))
                .andExpect(content().string(""));
    }

    @Test
    void returnsProblemWhenActuatorIsDown() throws Exception {
        when(actuator.health()).thenReturn(Health.down().build());

        mvc.perform(get("/healthz"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.code").value("backend_unavailable"));
    }
}
