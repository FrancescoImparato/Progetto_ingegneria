package com.example.demo;

import com.example.demo.model.Mission;
import com.example.demo.model.User;
import com.example.demo.repository.MissionRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MissionRepository missionRepository;

    @Autowired
    private JwtService jwtService;

    // Recupera un utente dal database di test
    private User getUser(String email) {
        return userRepository.findByEmail(email)
            .orElseThrow(() ->
                new IllegalStateException("Utente non trovato: " + email)
            );
    }

    // Recupera una missione tramite il titolo
    private Mission getMission(String title) {
        return missionRepository.findAll()
            .stream()
            .filter(m -> m.getTitle().equals(title))
            .findFirst()
            .orElseThrow(() ->
                new IllegalStateException("Missione non trovata: " + title)
            );
    }

    // Esegue la richiesta HTTP con autenticazione opzionale
    private HttpResponse<String> getParticipations(
            Long missionId, String token) throws Exception {

        try (HttpClient client = HttpClient.newHttpClient()) {

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(
                    "http://localhost:" + port
                    + "/api/missions/" + missionId
                    + "/participations"
                ))
                .GET();

            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }

            return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
            );
        }
    }

    @Test
    @DisplayName("TC-01 - Accesso anonimo alle partecipazioni")
    void anonymousUserCannotAccessParticipations()
            throws Exception {

        Mission mission = getMission("Passeggiata a Castel dell'Ovo");

        HttpResponse<String> response =
            getParticipations(mission.getId(), null);

        assertEquals(
            401,
            response.statusCode(),
            "Un utente anonimo deve ricevere HTTP 401"
        );
    }

    @Test
    @DisplayName("TC-02 - Accesso di un utente estraneo alla missione")
    void unrelatedUserCannotAccessParticipations()
            throws Exception {

        User mario = getUser("mario@sidequest.it");

        Mission mission =
            getMission("L'Enigma di Piazza Plebiscito");

        String token = jwtService.generateToken(mario);

        HttpResponse<String> response =
            getParticipations(mission.getId(), token);

        assertEquals(
            403,
            response.statusCode(),
            "Un utente estraneo deve ricevere HTTP 403"
        );
    }

    @Test
    @DisplayName("TC-03 - Accesso del creatore della missione")
    void missionAuthorCanAccessParticipations()
            throws Exception {

        User mario = getUser("mario@sidequest.it");

        Mission mission =
            getMission("Passeggiata a Castel dell'Ovo");

        String token = jwtService.generateToken(mario);

        HttpResponse<String> response =
            getParticipations(mission.getId(), token);

        assertEquals(
            200,
            response.statusCode(),
            "Il creatore deve ricevere HTTP 200"
        );
    }

    @Test
    @DisplayName("TC-04 - Accesso dell'amministratore")
    void adminCanAccessParticipations()
            throws Exception {

        User admin = getUser("admin@sidequest.it");

        Mission mission =
            getMission("Passeggiata a Castel dell'Ovo");

        String token = jwtService.generateToken(admin);

        HttpResponse<String> response =
            getParticipations(mission.getId(), token);

        assertEquals(
            200,
            response.statusCode(),
            "L'amministratore deve ricevere HTTP 200"
        );
    }
}