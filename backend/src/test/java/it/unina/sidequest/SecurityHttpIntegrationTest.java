package it.unina.sidequest;

import it.unina.sidequest.model.Role;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.security.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, SecurityHttpIntegrationTest.ErrorProbe.class})
class SecurityHttpIntegrationTest {
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper mapper;

    @RestController
    static class ErrorProbe {
        @GetMapping("/api/auth/test-error")
        void fail(HttpServletResponse response) throws IOException {
            response.sendError(500, "diagnostica-riservata");
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpRequest.Builder authenticated(String path, Role role) {
        var user = SyntheticUsers.create(users, role);
        return request(path).header("Authorization", "Bearer " + jwt.generateToken(user));
    }

    private void check(HttpRequest.Builder builder, int expected) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(expected, response.statusCode());
            if (expected >= 400) {
                assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
                var json = mapper.readTree(response.body());
                assertEquals(2, json.size());
                assertTrue(json.path("timestamp").isString());
                assertTrue(json.path("error").isString());
                assertFalse(response.body().contains("diagnostica-riservata"));
                if (expected == 401) {
                    assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(""));
                }
            }
        }
    }

    @Test
    void anonymousAccessRespectsPublicAndProtectedRoutes() throws Exception {
        check(request("/api/missions"), 200);
        check(request("/api/users/me"), 401);
        check(request("/api/admin/reports"), 401);
        check(request("/error"), 401);
    }

    @Test
    void ordinaryUserCannotReadAdministrativeData() throws Exception {
        for (String endpoint : new String[]{"reports", "appeals", "audit-logs"}) {
            check(authenticated("/api/admin/" + endpoint, Role.USER), 403);
        }
    }

    @Test
    void administratorCanReadReports() throws Exception {
        check(authenticated("/api/admin/reports", Role.ADMIN), 200);
    }

    @Test
    void invalidAuthenticationAndInactiveUserAreRejected() throws Exception {
        check(request("/api/users/me").header("Authorization", "Bearer " + UUID.randomUUID()), 401);
        var user = SyntheticUsers.create(users, Role.ADMIN);
        var adminRequest = request("/api/admin/reports").header("Authorization", "Bearer " + jwt.generateToken(user));
        user.setActive(false);
        users.saveAndFlush(user);
        check(adminRequest, 401);
    }

    @Test
    void statusAndSafeBodySurviveMvcAndBusinessErrors() throws Exception {
        check(request("/api/missions/9223372036854775807"), 404);
        check(request("/api/missions?category=UNKNOWN"), 400);
        for (String json : new String[]{"{}", "{"}) {
            check(request("/api/auth/login").header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)), 400);
        }
    }

    @Test
    void internalErrorDispatchPreservesStatusWithoutDiagnostics() throws Exception {
        check(request("/api/auth/test-error"), 500);
    }
}
