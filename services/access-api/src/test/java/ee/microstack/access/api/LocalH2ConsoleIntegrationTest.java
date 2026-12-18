package ee.microstack.access.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"security.jwt.secret=test-only-jwt-signing-secret-at-least-32-bytes"})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class LocalH2ConsoleIntegrationTest {
    @Autowired private MockMvc mockMvc;

    @Test
    void allowsH2ConsoleOnlyForLocalProfile() throws Exception {
        // MockMvc cannot dispatch to H2's separate servlet, so 404 means security allowed the path.
        mockMvc.perform(get("/h2-console/"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"));
    }
}
