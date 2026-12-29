package it.unina.sidequest;

import it.unina.sidequest.dto.NotificationResponse;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.ParticipationRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.security.JwtService;
import it.unina.sidequest.service.NotificationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static it.unina.sidequest.model.NotificationType.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ParticipationReliabilityIntegrationTest {
    @LocalServerPort private int port;
    @Autowired private UserRepository users;
    @Autowired private MissionRepository missions;
    @Autowired private ParticipationRepository participations;
    @Autowired private NotificationService notifications;
    @Autowired private JwtService jwt;
    @Autowired private JdbcTemplate sql;

    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private User author;
    private User player;
    private Long id;
    private String proof;
    private String task;

    @BeforeEach
    void setUp() {
        author = createUser(Role.USER);
        player = createUser(Role.USER);
    }

    private User createUser(Role role) {
        String name = UUID.randomUUID().toString().substring(0, 12);
        return users.save(new User(name + "@example.test", UUID.randomUUID().toString(), name, role));
    }

    private void start(Instant acceptedAt) {
        start(acceptedAt, false);
    }

    private void start(Instant acceptedAt, boolean secondRequiresProof) {
        Mission mission = publishedMission(secondRequiresProof);
        id = participations.saveAndFlush(new Participation(player, mission, acceptedAt)).getId();
        proof = "/objectives/" + mission.getObjectives().get(0).getId();
        task = "/objectives/" + mission.getObjectives().get(1).getId();
    }

    private Mission publishedMission(boolean secondRequiresProof) {
        Mission mission = new Mission("Enigma", "Due obiettivi", MissionCategory.ENIGMA,
                MissionType.SECRET_TIMED, 20, 100, null, null, null, null, author);
        mission.addObjective("Indizio", "Invia la soluzione", 1, true);
        mission.addObjective("Arrivo", "Raggiungi la meta", 2, secondRequiresProof);
        mission.publish();
        return missions.saveAndFlush(mission);
    }

    private HttpRequest.Builder request(User user, String path) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/" + path))
                .timeout(Duration.ofSeconds(30));
        if (user != null) {
            builder.header("Authorization", "Bearer " + jwt.generateToken(user));
        }
        return builder;
    }

    private HttpRequest command(User user, String path, String json) {
        return request(user, path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
    }

    private void post(User user, String path, String json, int expected) throws Exception {
        var req = command(user, "participations/" + id + path, json);
        assertEquals(expected, CLIENT.send(req, HttpResponse.BodyHandlers.discarding()).statusCode(), path);
    }

    // Una terza connessione trattiene la riga finché PostgreSQL vede entrambe
    // le transazioni HTTP in attesa. Nessuna ipotesi sull'ordine di arrivo.
    private List<Integer> race(String lockQuery, long key, HttpRequest first, HttpRequest second) throws Exception {
        try (var gate = sql.getDataSource().getConnection();
             var lock = gate.prepareStatement(lockQuery)) {
            gate.setAutoCommit(false);
            lock.setLong(1, key);
            try (var rows = lock.executeQuery()) {
                assertTrue(rows.next());
            }
            var one = CLIENT.sendAsync(first, HttpResponse.BodyHandlers.discarding());
            var two = CLIENT.sendAsync(second, HttpResponse.BodyHandlers.discarding());
            try {
                long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
                while (sql.queryForObject("""
                        select count(*) from pg_stat_activity
                        where datname = current_database() and wait_event_type = 'Lock'
                          and cardinality(pg_blocking_pids(pid)) > 0
                        """, Integer.class) < 2) {
                    assertTrue(System.nanoTime() < deadline, "Due transazioni concorrenti non osservate");
                }
            } finally {
                gate.rollback();
            }
            var codes = List.of(one.get().statusCode(), two.get().statusCode());
            System.out.println("PostgreSQL: due sessioni bloccate, HTTP " + first.uri().getPath() + " " + codes);
            return codes;
        }
    }

    @Test
    void concurrentAcceptanceCreatesOnlyOneAttemptAndAllowsRetryAfterAbandonment() throws Exception {
        var mission = publishedMission(false);
        var accept = command(player, "missions/" + mission.getId() + "/accept", "{}");
        var codes = race("select id from users where id = ? for update", player.getId(), accept, accept);
        assertEquals(List.of(201, 409), codes.stream().sorted().toList());
        String attempts = "select id from participations where user_id = ? and mission_id = ?";
        id = sql.queryForObject(attempts, Long.class, player.getId(), mission.getId());
        assertState(ParticipationStatus.IN_PROGRESS, 0);
        assertNotifications(player, MISSION_ACCEPTED);
        post(player, "/abandon", "{}", 200);
        assertEquals(201, CLIENT.send(accept, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertState(ParticipationStatus.ABANDONED, 0);
        assertEquals(2, sql.queryForList(attempts, Long.class, player.getId(), mission.getId()).size());
    }

    @Test
    void oppositeConcurrentReviewsPersistOnlyTheWinningDecision() throws Exception {
        start(Instant.now());
        submitProof();
        post(player, task + "/complete", "{}", 200);
        String path = "participations/" + id + proof + "/verify";
        var codes = race("select id from participations where id = ? for update", id,
                command(author, path, "{\"approved\":true,\"note\":\"Corretta\"}"),
                command(author, path, "{\"approved\":false,\"note\":\"Errata\"}"));
        assertEquals(List.of(200, 409), codes.stream().sorted().toList());
        boolean approved = codes.getFirst() == 200;
        assertState(approved ? ParticipationStatus.COMPLETED : ParticipationStatus.FAILED, 2);
        assertEquals(approved ? 100 : 0, score());
        var row = sql.queryForMap("""
                select proof_text, verification_status, verification_note, verified_at
                from objective_progress where participation_id = ? and proof_text = 'originale'
                """, id);
        assertEquals(approved ? "APPROVED" : "REJECTED", row.get("verification_status"));
        assertEquals(approved ? "Corretta" : "Errata", row.get("verification_note"));
        assertNotNull(row.get("verified_at"));
        assertNotifications(author, PROOF_SUBMITTED);
        if (approved) {
            assertNotifications(player, PROOF_VERIFIED, MISSION_COMPLETED);
        } else {
            assertNotifications(player, PROOF_VERIFIED);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"detail", "mine", "author"})
    void concurrentAndRepeatedReadsNotifyExpirationOnce(String view) throws Exception {
        start(Instant.now().minusSeconds(1260));
        long missionId = sql.queryForObject("select mission_id from participations where id = ?", Long.class, id);
        var read = switch (view) {
            case "mine" -> request(player, "participations/mine");
            case "author" -> request(author, "missions/" + missionId + "/participations");
            default -> request(player, "participations/" + id);
        };
        var get = read.GET().build();
        var codes = race("select id from participations where id = ? for update", id, get, get);
        assertEquals(List.of(200, 200), codes);
        assertState(ParticipationStatus.EXPIRED, 0);
        assertNotifications(player, MISSION_EXPIRED);
        assertEquals(200, CLIENT.send(get, HttpResponse.BodyHandlers.discarding()).statusCode());
        post(player, "/abandon", "{}", 409);
        assertNotifications(player, MISSION_EXPIRED);
        assertNotifications(author);
    }

    // Nessuna transazione sul test. La SELECT osserva il commit del servizio dopo la richiesta HTTP senza ricalcolare la scadenza.
    private void assertState(ParticipationStatus expected, int completed) {
        assertEquals(expected.name(), sql.queryForObject(
                "select status from participations where id = ?", String.class, id));
        assertEquals(completed, sql.queryForObject(
                "select count(*) from objective_progress where participation_id = ? and completed", Integer.class, id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"complete", "abandon"})
    void lateRequestPersistsExpiration(String action) throws Exception {
        start(Instant.now().minusSeconds(1260));
        String path = action.equals("complete") ? proof + "/complete" : "/abandon";
        post(player, path, "{\"proofText\":\"soluzione\"}", 409);
        assertState(ParticipationStatus.EXPIRED, 0);
        post(player, task + "/complete", "{}", 409);
        post(player, "/abandon", "{}", 409);
        assertState(ParticipationStatus.EXPIRED, 0);
        assertNotifications(author);
        assertNotifications(player, MISSION_EXPIRED);
    }

    private void submitProof() throws Exception {
        post(player, proof + "/complete", "{\"proofText\":\"originale\"}", 200);
    }

    private void verify(User user, String objective, boolean approved, String note, int expected) throws Exception {
        String body = """
                {"approved": %s, "note": "%s"}
                """.formatted(approved, note);
        post(user, objective + "/verify", body, expected);
    }

    private List<Map<String, Object>> progressSnapshot() {
        return sql.queryForList("""
                select objective_id, completed, proof_text, proof_image_url, submitted_at,
                       verification_status, verification_note, verified_at
                from objective_progress where participation_id = ? order by objective_id
                """, id);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void decisionCannotBeRepeatedOrReversed(boolean first, boolean second) throws Exception {
        start(Instant.now());
        submitProof();
        verify(author, proof, first, "Prima", 200);
        var original = progressSnapshot();
        var messages = notifications.getAllForUser(player.getEmail());
        assertEquals(1, messages.size());
        verify(author, proof, second, "Seconda", 409);
        assertEquals(original, progressSnapshot());
        assertEquals(messages, notifications.getAllForUser(player.getEmail()));
        assertTrue(notifications.getAllForUser(author.getEmail()).isEmpty());
        assertState(ParticipationStatus.IN_PROGRESS, 1);
    }

    @Test
    void automaticObjectiveCannotBeReviewed() throws Exception {
        start(Instant.now());
        post(player, task + "/complete", "{}", 200);
        var original = progressSnapshot();
        verify(author, task, false, "Rifiuto", 400);
        assertEquals(original, progressSnapshot());
        assertTrue(notifications.getAllForUser(player.getEmail()).isEmpty());
    }

    @Test
    void missingSubmissionCannotBeReviewed() throws Exception {
        start(Instant.now());
        verify(author, proof, true, "Prematura", 400);
        assertState(ParticipationStatus.IN_PROGRESS, 0);
        assertTrue(notifications.getAllForUser(player.getEmail()).isEmpty());
    }

    private List<Map<String, Object>> notificationSnapshot() {
        return sql.queryForList("""
                select * from notifications where recipient_id in (?, ?) order by id
                """, player.getId(), author.getId());
    }

    private int score() {
        return sql.queryForObject("select score_awarded from participations where id = ?", Integer.class, id);
    }

    @ParameterizedTest
    @CsvSource({"automatic,APPROVED", "pending,PENDING", "approved,APPROVED", "rejected,REJECTED"})
    void resubmissionPreservesFirstDelivery(String scenario, VerificationStatus expected) throws Exception {
        start(Instant.now());
        String path = (scenario.equals("automatic") ? task : proof) + "/complete";
        post(player, path, """
                {"proofText":"originale","proofImageUrl":"https://example.test/prima.png"}
                """, 200);
        boolean reviewed = scenario.equals("approved") || scenario.equals("rejected");
        if (reviewed) {
            verify(author, proof, scenario.equals("approved"), "Prima", 200);
        }
        var original = progressSnapshot();
        var messages = notificationSnapshot();
        int points = score();
        post(player, path, """
                {"proofText":"nuova","proofImageUrl":"https://example.test/seconda.png"}
                """, 409);
        assertState(ParticipationStatus.IN_PROGRESS, 1);
        assertEquals(original, progressSnapshot());
        assertEquals(messages, notificationSnapshot());
        assertEquals(points, score());
        var row = sql.queryForMap("""
                select proof_text, proof_image_url, submitted_at, verification_status, verification_note, verified_at
                from objective_progress where participation_id = ? and completed
                """, id);
        assertEquals("originale", row.get("proof_text"));
        assertEquals("https://example.test/prima.png", row.get("proof_image_url"));
        assertNotNull(row.get("submitted_at"));
        assertEquals(expected.name(), row.get("verification_status"));
        if (reviewed) {
            assertEquals("Prima", row.get("verification_note"));
            assertNotNull(row.get("verified_at"));
        }
    }

    private void passDeadline(boolean readDetailFirst) throws Exception {
        // Spostiamo il termine dopo gli invii già confermati, senza attendere il timer reale.
        assertEquals(1, sql.update("update participations set expires_at = current_timestamp where id = ?", id));
        assertEquals(0, sql.queryForObject("""
                select count(*) from objective_progress op join participations p on p.id = op.participation_id
                where p.id = ? and op.completed and op.submitted_at >= p.expires_at
                """, Integer.class, id));
        if (readDetailFirst) {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/participations/" + id))
                    .header("Authorization", "Bearer " + jwt.generateToken(player))
                    .GET().build();
            assertEquals(200, CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
        }
    }

    @ParameterizedTest
    @CsvSource({"false,true", "false,false", "true,true", "true,false"})
    void lateReviewExpiresPartialParticipation(boolean readDetailFirst, boolean approved) throws Exception {
        start(Instant.now());
        submitProof();
        assertState(ParticipationStatus.IN_PROGRESS, 1);
        var original = progressSnapshot();
        passDeadline(readDetailFirst);
        assertState(readDetailFirst ? ParticipationStatus.EXPIRED : ParticipationStatus.IN_PROGRESS, 1);
        verify(author, proof, approved, "Fuori tempo", 409);
        assertState(ParticipationStatus.EXPIRED, 1);
        assertEquals(original, progressSnapshot());
        assertEquals(0, score());
        assertNotifications(author);
        assertNotifications(player, MISSION_EXPIRED);
    }

    @ParameterizedTest
    @CsvSource({"false,true", "false,false", "true,true", "true,false"})
    void lateReviewAllowsTimelyDelivery(boolean readDetailFirst, boolean approved) throws Exception {
        start(Instant.now());
        submitProof();
        post(player, task + "/complete", "{}", 200);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        passDeadline(readDetailFirst);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        verify(author, proof, approved, "Esito tardivo", 200);
        assertState(approved ? ParticipationStatus.COMPLETED : ParticipationStatus.FAILED, 2);
        assertEquals(approved ? 100 : 0, score());
        assertEquals(approved ? "APPROVED" : "REJECTED", sql.queryForObject("""
                select verification_status from objective_progress
                where participation_id = ? and verification_note = 'Esito tardivo' and verified_at is not null
                """, String.class, id));
        assertNotifications(author, PROOF_SUBMITTED);
        if (approved) {
            assertNotifications(player, PROOF_VERIFIED, MISSION_COMPLETED);
        } else {
            assertNotifications(player, PROOF_VERIFIED);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void finalDecisionClosesParticipation(boolean approved) throws Exception {
        start(Instant.now());
        post(player, task + "/complete", "{}", 200);
        assertState(ParticipationStatus.IN_PROGRESS, 1);
        submitProof();
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        post(player, "/abandon", "{}", 409);
        post(player, proof + "/complete", "{\"proofText\":\"nuova\"}", 409);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        verify(author, proof, approved, "Esito", 200);
        var status = approved ? ParticipationStatus.COMPLETED : ParticipationStatus.FAILED;
        assertState(status, 2);
        assertNotifications(author, PROOF_SUBMITTED);
        if (approved) {
            assertNotifications(player, PROOF_VERIFIED, MISSION_COMPLETED);
        } else {
            assertNotifications(player, PROOF_VERIFIED);
        }
        assertEquals(approved ? 100 : 0, sql.queryForObject(
                "select score_awarded from participations where id = ? and completed_at is not null", Integer.class, id));
        var original = progressSnapshot();
        var messages = notifications.getAllForUser(player.getEmail());
        post(player, proof + "/complete", "{\"proofText\":\"nuova\"}", 409);
        post(player, "/abandon", "{}", 409);
        verify(author, proof, !approved, "Cambio", 409);
        assertEquals(original, progressSnapshot());
        assertEquals(messages, notifications.getAllForUser(player.getEmail()));
        assertState(status, 2);
    }

    @Test
    void abandonmentBlocksFurtherWork() throws Exception {
        start(Instant.now());
        submitProof();
        post(player, "/abandon", "{}", 200);
        assertState(ParticipationStatus.ABANDONED, 1);
        post(player, task + "/complete", "{}", 409);
        verify(author, proof, true, "Tardiva", 409);
        post(player, "/abandon", "{}", 409);
        assertState(ParticipationStatus.ABANDONED, 1);
        assertTrue(notifications.getAllForUser(player.getEmail()).isEmpty());
        assertTrue(notifications.getAllForUser(author.getEmail()).isEmpty());
    }

    @Test
    void onlyLastApprovalCompletesTwoPendingProofs() throws Exception {
        start(Instant.now(), true);
        submitProof();
        post(player, task + "/complete", "{\"proofText\":\"seconda\"}", 200);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        verify(author, proof, true, "Prima", 200);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        verify(author, proof, true, "Prima", 409);
        assertNotifications(player, PROOF_VERIFIED);
        verify(author, task, true, "Seconda", 200);
        assertState(ParticipationStatus.COMPLETED, 2);
        assertNotifications(author, PROOF_SUBMITTED);
        assertNotifications(player, PROOF_VERIFIED, PROOF_VERIFIED, MISSION_COMPLETED);
    }

    @Test
    void lastAutomaticObjectiveUsesPreviousApproval() throws Exception {
        start(Instant.now());
        submitProof();
        verify(author, proof, true, "Prima", 200);
        assertState(ParticipationStatus.IN_PROGRESS, 1);
        post(player, task + "/complete", "{}", 200);
        assertState(ParticipationStatus.COMPLETED, 2);
    }

    private void assertNotifications(User recipient, NotificationType... expected) {
        var messages = notifications.getAllForUser(recipient.getEmail());
        assertTrue(messages.stream().allMatch(message -> id.equals(message.referenceId())));
        assertEquals(Arrays.stream(expected).sorted().toList(),
                messages.stream().map(NotificationResponse::type).sorted().toList());
    }

    @Test
    void markingNotificationsReadIsPrivateAndIdempotent() throws Exception {
        start(Instant.now());
        submitProof();
        post(player, task + "/complete", "{}", 200);
        verify(author, proof, true, "Esito", 200);
        var unread = notifications.getUnreadForUser(player.getEmail());
        assertEquals(2, unread.size());
        Long first = unread.getFirst().id();
        var error = assertThrows(BusinessException.class,
                () -> notifications.markAsRead(author.getEmail(), first));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals(2, notifications.getUnreadForUser(player.getEmail()).size());
        assertTrue(notifications.getUnreadForUser(player.getEmail()).containsAll(unread));
        notifications.markAsRead(player.getEmail(), first);
        notifications.markAsRead(player.getEmail(), first);
        assertEquals(List.of(unread.getLast()), notifications.getUnreadForUser(player.getEmail()));
        notifications.markAllAsRead(player.getEmail());
        assertTrue(notifications.getUnreadForUser(player.getEmail()).isEmpty());
        assertNotifications(player, PROOF_VERIFIED, MISSION_COMPLETED);
        assertEquals(1, notifications.getUnreadForUser(author.getEmail()).size());
    }

    @ParameterizedTest
    @CsvSource({"anonymous,401,401", "other,403,403", "author,403,200", "admin,403,200"})
    void onlyParticipantCanAdvanceButAuthorAndAdminCanReview(
            String role, int writeStatus, int reviewStatus) throws Exception {
        start(Instant.now());
        submitProof();
        User actor = switch (role) {
            case "anonymous" -> null;
            case "other" -> createUser(Role.USER);
            case "author" -> author;
            case "admin" -> createUser(Role.ADMIN);
            default -> throw new IllegalArgumentException(role);
        };
        var original = progressSnapshot();
        post(actor, task + "/complete", "{}", writeStatus);
        post(actor, "/abandon", "{}", writeStatus);
        assertEquals(original, progressSnapshot());
        assertNotifications(player);
        verify(actor, proof, true, "Verifica", reviewStatus);
        assertState(ParticipationStatus.IN_PROGRESS, 1);
        assertNotifications(author);
        if (reviewStatus == 200) {
            assertNotifications(player, PROOF_VERIFIED);
            assertEquals("APPROVED", sql.queryForObject("""
                    select verification_status from objective_progress
                    where participation_id = ? and completed
                    """, String.class, id));
        } else {
            assertEquals(original, progressSnapshot());
            assertNotifications(player);
        }
    }

    @Test
    void participantCannotReviewOwnPendingProof() throws Exception {
        start(Instant.now());
        submitProof();
        post(player, task + "/complete", "{}", 200);
        var original = progressSnapshot();
        verify(player, proof, true, "Autoverifica", 403);
        assertState(ParticipationStatus.PENDING_VERIFICATION, 2);
        assertEquals(original, progressSnapshot());
        assertNotifications(author, PROOF_SUBMITTED);
        assertNotifications(player);
    }
}
