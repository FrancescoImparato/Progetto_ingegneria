package it.unina.sidequest;

import it.unina.sidequest.model.Mission;
import it.unina.sidequest.model.MissionCategory;
import it.unina.sidequest.model.MissionType;
import it.unina.sidequest.model.Role;
import it.unina.sidequest.model.User;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.security.JwtService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Import(TestcontainersConfiguration.class)
class ParticipationAccessIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MissionRepository missionRepository;

    @Autowired
    private JwtService jwtService;

    private Mission publishedBy(User author) {
        Mission mission = new Mission("Itinerario", "Esplora la piazza", MissionCategory.CULTURE,
                MissionType.ORDINARY, null, 100, null, null, null, null, author);
        mission.addObjective("Prima tappa", "Raggiungi la piazza", 1, false);
        mission.publish();
        return missionRepository.saveAndFlush(mission);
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

        Mission mission = publishedBy(SyntheticUsers.create(userRepository, Role.USER));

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

        User player = SyntheticUsers.create(userRepository, Role.USER);

        Mission mission = publishedBy(SyntheticUsers.create(userRepository, Role.USER));

        String token = jwtService.generateToken(player);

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

        User player = SyntheticUsers.create(userRepository, Role.USER);

        Mission mission = publishedBy(player);

        String token = jwtService.generateToken(player);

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

        User admin = SyntheticUsers.create(userRepository, Role.ADMIN);

        Mission mission = publishedBy(SyntheticUsers.create(userRepository, Role.USER));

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