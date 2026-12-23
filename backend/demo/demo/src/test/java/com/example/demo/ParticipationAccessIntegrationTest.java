package com.example.demo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "spring.datasource.url=jdbc:h2:mem:participation_test",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
class ParticipationAccessIntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    @DisplayName("TC-01 - Accesso anonimo alle partecipazioni")
    void anonymousUserCannotAccessParticipations()
            throws Exception {

        try (HttpClient client = HttpClient.newHttpClient()) {

            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                    "http://localhost:" + port
                    + "/api/missions/1/participations"
                ))
                .GET()
                .build();

            HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
            );

            assertEquals(
                401,
                response.statusCode(),
                "Un utente anonimo deve ricevere HTTP 401"
            );
        }
    }
}