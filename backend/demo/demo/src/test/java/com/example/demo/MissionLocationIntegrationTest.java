package com.example.demo;

import com.example.demo.model.Mission;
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
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "spring.datasource.url=jdbc:h2:mem:mission_location_test",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
class MissionLocationIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository users;

    @Autowired
    private MissionRepository missions;

    @Autowired
    private JwtService jwt;

    @Test
    @DisplayName("TC-05 - Coordinate valide")
    void validCoordinates() throws Exception {
        checkLocation(40.85, 14.26, true);
    }

    @Test
    @DisplayName("TC-06 - Posizione assente")
    void noLocation() throws Exception {
        checkLocation(null, null, true);
    }

    @Test
    @DisplayName("TC-07 - Solo latitudine")
    void latitudeOnly() throws Exception {
        checkLocation(40.85, null, false);
    }

    @Test
    @DisplayName("TC-08 - Solo longitudine")
    void longitudeOnly() throws Exception {
        checkLocation(null, 14.26, false);
    }

    @Test
    @DisplayName("TC-09 - Latitudine sopra 90")
    void latitudeTooHigh() throws Exception {
        checkLocation(90.01, 14.26, false);
    }

    @Test
    @DisplayName("TC-10 - Latitudine sotto -90")
    void latitudeTooLow() throws Exception {
        checkLocation(-90.01, 14.26, false);
    }

    @Test
    @DisplayName("TC-11 - Longitudine sopra 180")
    void longitudeTooHigh() throws Exception {
        checkLocation(40.85, 180.01, false);
    }

    @Test
    @DisplayName("TC-12 - Longitudine sotto -180")
    void longitudeTooLow() throws Exception {
        checkLocation(40.85, -180.01, false);
    }

    @Test
    @DisplayName("R02 - Estremi inclusi e coordinate zero")
    void boundariesAndZero() throws Exception {
        checkLocation(-90.0, -180.0, true);
        checkLocation(90.0, 180.0, true);
        checkLocation(0.0, 0.0, true);
    }

    private void checkLocation(Double lat, Double lon, boolean valid) throws Exception {
        String token = jwt.generateToken(users.findByEmail("mario@sidequest.it").orElseThrow());
        String title = "R02-" + UUID.randomUUID();
        try (HttpClient client = HttpClient.newHttpClient()) {
            send(client, token, null, title, lat, lon, valid ? 201 : 400);
            if (valid) {
                assertLocation(byTitle(title).orElseThrow(), lat, lon);
            } else {
                assertTrue(byTitle(title).isEmpty(), "POST rifiutata ma missione salvata");
            }

            // Una bozza distinta permette di verificare anche la rimozione della posizione.
            String draft = "Bozza-" + title;
            send(client, token, null, draft, 45.0, 9.0, 201);
            Mission original = byTitle(draft).orElseThrow();
            assertLocation(original, 45.0, 9.0);
            Long id = original.getId();
            send(client, token, id, draft, lat, lon, valid ? 200 : 400);
            Mission saved = missions.findById(id).orElseThrow();
            if (valid) {
                assertLocation(saved, lat, lon);
            } else {
                assertLocation(saved, 45.0, 9.0);
            }
        }
    }

    private Optional<Mission> byTitle(String title) {
        return missions.findAll().stream()
            .filter(m -> title.equals(m.getTitle()))
            .findFirst();
    }

    private void assertLocation(Mission mission, Double lat, Double lon) {
        assertEquals(lat, mission.getLatitude(), "Latitudine salvata");
        assertEquals(lon, mission.getLongitude(), "Longitudine salvata");
    }

    private void send(HttpClient client, String token, Long id, String title,
                      Double lat, Double lon, int expected) throws Exception {
        String body = """
            {
                "title": "%s",
                "description": "Verifica delle coordinate geografiche",
                "category": "EXPLORATION",
                "type": "ORDINARY",
                "points": 100,
                "latitude": %s,
                "longitude": %s,
                "publishImmediately": false,
                "objectives": [
                    {"title": "Visita la piazza", "description": "Raggiungi il centro",
                     "requiresProof": false}
                ]
            }
            """.formatted(title, lat, lon);
        String url = "http://localhost:" + port + "/api/missions" + (id == null ? "" : "/" + id);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .method(id == null ? "POST" : "PUT", HttpRequest.BodyPublishers.ofString(body))
            .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(),
            () -> request.method() + " " + url + " (" + lat + ", " + lon + ") " + response.body());
    }
}
