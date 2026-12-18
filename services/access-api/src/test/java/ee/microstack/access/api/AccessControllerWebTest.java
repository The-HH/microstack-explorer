package ee.microstack.access.api;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ee.microstack.access.application.AccessService;
import ee.microstack.access.model.AccessUser;
import ee.microstack.access.model.UserRole;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@WebMvcTest(AccessController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(AccessControllerWebTest.WebConfig.class)
class AccessControllerWebTest {
    @Autowired private MockMvc mockMvc;

    @MockitoBean private AccessService accessService;

    @BeforeEach
    void authenticateAsTestUser() {
        var jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject("user-1").build();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(jwt));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void regularUserCannotReadAnotherUsersProfile() throws Exception {
        when(accessService.requireUser("user-1"))
                .thenReturn(new AccessUser("user-1", UserRole.USER));

        mockMvc.perform(get("/api/users/user-2")).andExpect(status().isForbidden());
    }

    @Test
    void currentUserFeaturesRequiresAnExistingUserBeforeReturningGlobalFlags() throws Exception {
        when(accessService.requireUser("user-1"))
                .thenReturn(new AccessUser("user-1", UserRole.USER));
        when(accessService.allowedFeatures()).thenReturn(List.of("courses"));

        mockMvc.perform(get("/api/users/me/features"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0]").value("courses"));

        verify(accessService).requireUser("user-1");
        verify(accessService).allowedFeatures();
    }

    @Test
    void currentUserFeaturesRejectsJwtForMissingUser() throws Exception {
        when(accessService.requireUser("user-1"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        mockMvc.perform(get("/api/users/me/features")).andExpect(status().isNotFound());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class WebConfig implements WebMvcConfigurer {
        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            resolvers.add(new AuthenticationPrincipalArgumentResolver());
        }
    }
}
