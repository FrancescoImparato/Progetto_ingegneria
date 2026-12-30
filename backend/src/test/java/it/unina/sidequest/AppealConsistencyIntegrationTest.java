package it.unina.sidequest;

import it.unina.sidequest.dto.*;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.security.JwtService;
import it.unina.sidequest.service.ModerationService;
import it.unina.sidequest.service.NotificationService;
import it.unina.sidequest.service.ParticipationService;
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
import java.util.Set;
import java.util.List;

import static it.unina.sidequest.model.AppealTargetType.*;
import static it.unina.sidequest.model.ModerationAction.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AppealConsistencyIntegrationTest {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final String REASON = "Chiedo di riesaminare la prova originale";
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired MissionRepository missions;
    @Autowired ParticipationService attempts;
    @Autowired ModerationService moderation;
    @Autowired NotificationService notifications;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate sql;

    private User author, player, admin, secondAdmin;
    private Long missionId, objectiveId;

    @BeforeEach
    void prepare() {
        author = SyntheticUsers.create(users, Role.USER);
        player = SyntheticUsers.create(users, Role.USER);
        admin = SyntheticUsers.create(users, Role.ADMIN);
        secondAdmin = SyntheticUsers.create(users, Role.ADMIN);
        Mission mission = new Mission("Portale", "Osserva il portale", MissionCategory.CULTURE,
                MissionType.SECRET_TIMED, 10, 120, null, null, null, null, author);
        mission.addObjective("Capitello", "Descrivi il motivo", 1, true);
        mission.publish();
        missions.saveAndFlush(mission);
        missionId = mission.getId();
        objectiveId = mission.getObjectives().getFirst().getId();
    }

    private Long start() {
        return attempts.acceptMission(player.getEmail(), missionId).id();
    }

    private void deliver(Long id, boolean approved) {
        attempts.completeObjective(player.getEmail(), id, objectiveId, new SubmitProgressRequest("Foglie", null));
        attempts.verifyObjectiveProof(author.getEmail(), id, objectiveId, new VerifyProofRequest(approved, "Giudizio"));
    }

    private void elapseDeadline(Long id) {
        sql.update("""
                update participations set accepted_at = now() - interval '11 minutes',
                expires_at = now() - interval '1 minute' where id = ?
                """, id);
    }

    private Long negative(boolean expired) {
        Long id = start();
        if (expired) {
            elapseDeadline(id);
            assertEquals(ParticipationStatus.EXPIRED, attempts.getParticipationDetail(player.getEmail(), id).status());
        } else {
            deliver(id, false);
            assertEquals(ParticipationStatus.FAILED, attempts.getParticipationDetail(player.getEmail(), id).status());
        }
        return id;
    }

    private Long appeal(Long id) {
        return moderation.createAppeal(player.getEmail(), new CreateAppealRequest(PARTICIPATION_OUTCOME, id, REASON)).id();
    }

    private void decide(Long id, boolean accept) {
        moderation.decideAppeal(admin.getEmail(), id, new DecideAppealRequest(accept, "Verdetto motivato"));
    }

    private int total() {
        return sql.queryForObject("""
                select coalesce(sum(score_awarded), 0) from participations where user_id = ? and mission_id = ?
                """, Integer.class, player.getId(), missionId);
    }

    private int decisions(Long id) {
        return sql.queryForObject("""
                select count(*) from moderation_logs where target_type = 'APPEAL' and target_id = ?
                """, Integer.class, id);
    }

    private List<NotificationResponse> messages(Long id) {
        return notifications.getAllForUser(player.getEmail()).stream()
                .filter(n -> n.type() == NotificationType.APPEAL_DECIDED && id.equals(n.referenceId())).toList();
    }

    @ParameterizedTest
    @CsvSource({"false,true", "false,false", "true,true", "true,false"})
    void outcomeHistoryAndCommunication(boolean expired, boolean accepted) {
        Long id = negative(expired);
        var before = attempts.getParticipationDetail(player.getEmail(), id);
        Long review = appeal(id);
        assertTrue(moderation.getMyAppeals(author.getEmail()).isEmpty());
        String note = "Evidenza verificata. " + "x".repeat(900);
        moderation.decideAppeal(admin.getEmail(), review, new DecideAppealRequest(accepted, note));

        var after = attempts.getParticipationDetail(player.getEmail(), id);
        assertEquals(accepted ? ParticipationStatus.COMPLETED : before.status(), after.status());
        assertEquals(accepted ? 120 : 0, after.scoreAwarded());
        assertEquals(after.scoreAwarded(), total());
        assertEquals(before.objectives(), after.objectives());
        assertEquals(before.expiresAt(), after.expiresAt());
        if (accepted) assertNotNull(after.completedAt());
        else assertEquals(before.completedAt(), after.completedAt());

        var history = moderation.getMyAppeals(player.getEmail());
        assertEquals(1, history.size());
        var decision = history.getFirst();
        assertEquals(review, decision.id());
        assertEquals(id, decision.targetId());
        assertEquals(REASON, decision.reason());
        assertEquals(accepted ? AppealStatus.ACCEPTED : AppealStatus.REJECTED, decision.status());
        assertEquals(note, decision.decisionNote());
        assertNotNull(decision.decidedAt());
        assertEquals(1, decisions(review));
        var log = moderation.getAuditLogs().stream()
                .filter(l -> "APPEAL".equals(l.targetType()) && review.equals(l.targetId())).findFirst().orElseThrow();
        assertEquals(note, log.note());
        assertEquals(admin.getNickname(), log.actorNickname());
        assertEquals(accepted ? "APPEAL_ACCEPTED" : "APPEAL_REJECTED", log.action());
        assertEquals(1, messages(review).size());
        String message = messages(review).getFirst().message();
        assertTrue(message.contains(accepted ? "ACCOLTA" : "RESPINTA"));
        assertTrue(message.contains("Evidenza verificata") && message.length() <= 500);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class, () -> appeal(id)).getStatus());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class, () -> decide(review, !accepted)).getStatus());
        assertEquals(1, decisions(review));
        assertEquals(1, messages(review).size());
    }

    @Test
    void anOutsiderCannotInferAnExistingAppeal() {
        Long id = negative(false);
        appeal(id);
        var error = assertThrows(BusinessException.class, () -> moderation.createAppeal(author.getEmail(),
                new CreateAppealRequest(PARTICIPATION_OUTCOME, id, REASON)));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"IN_PROGRESS", "PENDING_VERIFICATION"})
    void unresolvedRetryTemporarilyBlocksAcceptance(String state) {
        Long id = negative(true);
        Long review = appeal(id);
        Long retry = start();
        if (state.equals("PENDING_VERIFICATION")) {
            attempts.completeObjective(player.getEmail(), retry, objectiveId, new SubmitProgressRequest("Foglie", null));
            // Il termine riguarda la consegna, non la valutazione di una prova già inviata.
            elapseDeadline(retry);
            sql.update("update objective_progress set submitted_at = now() - interval '2 minutes' where participation_id = ?", retry);
        }
        var snapshot = attempts.getParticipationDetail(player.getEmail(), retry);
        assertEquals(state, snapshot.status().name());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class, () -> decide(review, true)).getStatus());
        var preserved = attempts.getParticipationDetail(player.getEmail(), retry);
        assertEquals(snapshot.status(), preserved.status());
        assertEquals(snapshot.objectives(), preserved.objectives());
        assertEquals(snapshot.scoreAwarded(), preserved.scoreAwarded());
        assertEquals(snapshot.expiresAt(), preserved.expiresAt());
        assertEquals(ParticipationStatus.EXPIRED, attempts.getParticipationDetail(player.getEmail(), id).status());
        assertEquals(snapshot.scoreAwarded(), total());
        assertEquals(AppealStatus.PENDING, moderation.getMyAppeals(player.getEmail()).getFirst().status());
        assertEquals(0, decisions(review));
        assertTrue(messages(review).isEmpty());
        if (state.equals("IN_PROGRESS")) {
            attempts.abandonMission(player.getEmail(), retry);
            decide(review, true);
        } else {
            decide(review, false);
        }
        assertEquals(1, decisions(review));
        assertEquals(state.equals("PENDING_VERIFICATION") ? 0 : 120, total());
    }

    private void assertNoNewCredit(Long review, Long original, Long retry) {
        var history = attempts.getMyParticipations(player.getEmail());
        assertEquals(2, history.size());
        var corrected = history.stream().filter(p -> p.id().equals(original)).findFirst().orElseThrow();
        var rewarded = history.stream().filter(p -> p.id().equals(retry)).findFirst().orElseThrow();
        assertEquals(ParticipationStatus.COMPLETED, corrected.status());
        assertEquals(0, corrected.scoreAwarded());
        assertNotNull(corrected.completedAt());
        assertEquals(ParticipationStatus.COMPLETED, rewarded.status());
        assertEquals(120, rewarded.scoreAwarded());
        assertEquals(120, total());
        var verdict = moderation.getMyAppeals(player.getEmail()).getFirst();
        assertEquals(review, verdict.id());
        assertEquals(AppealStatus.ACCEPTED, verdict.status());
        assertEquals(REASON, verdict.reason());
        assertEquals(1, decisions(review));
        assertEquals(1, messages(review).size());
        String message = messages(review).getFirst().message();
        assertTrue(message.contains("ACCOLTA") && message.contains("senza nuovo accredito"));
        assertTrue(message.contains(verdict.decisionNote()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completedRetryKeepsItsRewardWhenOldAppealIsAccepted(boolean expired) {
        Long original = negative(expired);
        var before = attempts.getParticipationDetail(player.getEmail(), original);
        Long review = appeal(original);
        Long retry = start();
        deliver(retry, true);
        var rewarded = attempts.getParticipationDetail(player.getEmail(), retry);

        decide(review, true);
        assertNoNewCredit(review, original, retry);
        assertEquals(rewarded, attempts.getParticipationDetail(player.getEmail(), retry));
        var corrected = attempts.getParticipationDetail(player.getEmail(), original);
        assertEquals(before.objectives(), corrected.objectives());
        assertEquals(before.expiresAt(), corrected.expiresAt());
        assertEquals("Verdetto motivato", moderation.getMyAppeals(player.getEmail()).getFirst().decisionNote());
        assertEquals("Verdetto motivato", sql.queryForObject(
                "select note from moderation_logs where target_type='APPEAL' and target_id=?", String.class, review));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class, () -> decide(review, true)).getStatus());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class, this::start).getStatus());
        assertNoNewCredit(review, original, retry);
    }

    @Test
    void rewardsAreScopedToBothPlayerAndMission() {
        Long original = negative(false);
        Long review = appeal(original);

        User other = SyntheticUsers.create(users, Role.USER);
        Long otherAttempt = attempts.acceptMission(other.getEmail(), missionId).id();
        attempts.completeObjective(other.getEmail(), otherAttempt, objectiveId, new SubmitProgressRequest("Volute", null));
        attempts.verifyObjectiveProof(author.getEmail(), otherAttempt, objectiveId, new VerifyProofRequest(true, "Valida"));

        Mission second = new Mission("Facciata", "Osserva la facciata", MissionCategory.CULTURE,
                MissionType.ORDINARY, null, 80, null, null, null, null, author);
        second.addObjective("Osservazione", "Raggiungi la facciata", 1, false);
        second.publish();
        missions.saveAndFlush(second);
        Long secondAttempt = attempts.acceptMission(player.getEmail(), second.getId()).id();
        attempts.completeObjective(player.getEmail(), secondAttempt, second.getObjectives().getFirst().getId(), null);

        decide(review, true);
        assertEquals(120, total());
        assertEquals(120, attempts.getParticipationDetail(other.getEmail(), otherAttempt).scoreAwarded());
        assertEquals(80, attempts.getParticipationDetail(player.getEmail(), secondAttempt).scoreAwarded());
        assertFalse(messages(review).getFirst().message().contains("senza nuovo accredito"));
    }

    @Test
    void elapsedRetryIsExpiredByReviewWithoutReadingItFirst() {
        Long original = negative(false);
        Long review = appeal(original);
        Long retry = start();
        elapseDeadline(retry);
        decide(review, true);

        // Una lettura del servizio potrebbe essa stessa registrare la scadenza.
        assertEquals("EXPIRED", sql.queryForObject(
                "select status from participations where id=?", String.class, retry));
        assertEquals(120, attempts.getParticipationDetail(player.getEmail(), original).scoreAwarded());
        assertEquals(0, attempts.getParticipationDetail(player.getEmail(), retry).scoreAwarded());
        assertEquals(120, total());
        assertEquals(1, notifications.getAllForUser(player.getEmail()).stream()
                .filter(n -> n.type() == NotificationType.MISSION_EXPIRED && retry.equals(n.referenceId())).count());
        assertEquals(1, messages(review).size());
        assertFalse(messages(review).getFirst().message().contains("senza nuovo accredito"));
    }

    private HttpRequest post(User actor, String path, String json) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/" + path))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + jwt.generateToken(actor))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
    }

    private HttpRequest decision(User actor, Long id, boolean accept) {
        return post(actor, "admin/appeals/" + id + "/decide",
                "{\"accepted\":" + accept + ",\"decisionNote\":\"Verdetto " + accept + "\"}");
    }

    // Il blocco esterno allinea le due richieste prima della decisione sul dato conteso.
    private List<Integer> race(String query, Long key, HttpRequest a, HttpRequest b) throws Exception {
        try (var gate = sql.getDataSource().getConnection(); var lock = gate.prepareStatement(query)) {
            gate.setAutoCommit(false);
            lock.setLong(1, key);
            try (var rows = lock.executeQuery()) {
                assertTrue(rows.next());
            }
            var one = CLIENT.sendAsync(a, HttpResponse.BodyHandlers.discarding());
            var two = CLIENT.sendAsync(b, HttpResponse.BodyHandlers.discarding());
            try {
                long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
                while (sql.queryForObject("""
                        select count(*) from pg_stat_activity where datname = current_database()
                        and wait_event_type = 'Lock' and cardinality(pg_blocking_pids(pid)) > 0
                        """, Integer.class) < 2) {
                    assertTrue(System.nanoTime() < deadline, "Mancata sovrapposizione delle richieste");
                    Thread.sleep(20);
                }
            } finally {
                gate.rollback();
            }
            return List.of(one.get().statusCode(), two.get().statusCode());
        }
    }

    @Test
    void concurrentDuplicateAppealsReturnOneConflict() throws Exception {
        Long id = negative(false);
        var request = post(player, "appeals", """
                {"targetType":"PARTICIPATION_OUTCOME","targetId":%d,"reason":"Prova valida"}
                """.formatted(id));
        var codes = race("select id from participations where id = ? for update", id, request, request);
        assertEquals(List.of(201, 409), codes.stream().sorted().toList());
        assertEquals(1, moderation.getMyAppeals(player.getEmail()).size());
    }

    @Test
    void oppositeDecisionsLeaveOneConsistentVerdict() throws Exception {
        Long review = appeal(negative(false));
        var codes = race("select id from appeals where id = ? for update", review,
                decision(admin, review, true), decision(secondAdmin, review, false));
        assertEquals(List.of(200, 409), codes.stream().sorted().toList());
        boolean accepted = codes.getFirst() == 200;
        var verdict = moderation.getMyAppeals(player.getEmail()).getFirst();
        assertEquals(accepted ? AppealStatus.ACCEPTED : AppealStatus.REJECTED, verdict.status());
        assertEquals("Verdetto " + accepted, verdict.decisionNote());
        assertEquals(accepted ? 120 : 0, total());
        assertEquals(1, decisions(review));
        assertEquals(1, messages(review).size());
        assertTrue(messages(review).getFirst().message().contains(accepted ? "ACCOLTA" : "RESPINTA"));
    }

    @Test
    void retryAndAppealCannotBothWin() throws Exception {
        Long review = appeal(negative(true));
        var codes = race("select id from users where id = ? for update", player.getId(),
                post(player, "missions/" + missionId + "/accept", "{}"), decision(admin, review, true));
        assertTrue(codes.equals(List.of(201, 409)) || codes.equals(List.of(409, 200)), codes.toString());
        assertEquals(codes.getFirst() == 201 ? 0 : 120, total());
        assertEquals(codes.getFirst() == 201 ? 0 : 1, decisions(review));
    }

    @Test
    void concurrentAppealsOnDifferentAttemptsCannotPayTwice() throws Exception {
        Long first = appeal(negative(true));
        Long second = appeal(negative(false));
        var codes = race("select id from users where id = ? for update", player.getId(),
                decision(admin, first, true), decision(secondAdmin, second, true));
        assertEquals(List.of(200, 200), codes);
        assertEquals(120, total());
        var history = attempts.getMyParticipations(player.getEmail());
        assertEquals(2, history.size());
        assertTrue(history.stream().allMatch(p -> p.status() == ParticipationStatus.COMPLETED));
        assertEquals(List.of(0, 120), history.stream().map(ParticipationResponse::scoreAwarded).sorted().toList());
        var reviews = moderation.getMyAppeals(player.getEmail());
        assertEquals(2, reviews.size());
        for (Long id : List.of(first, second)) {
            var verdict = reviews.stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
            assertEquals(AppealStatus.ACCEPTED, verdict.status());
            assertEquals(1, decisions(id));
            assertEquals(1, messages(id).size());
            var target = history.stream().filter(p -> p.id().equals(verdict.targetId())).findFirst().orElseThrow();
            assertEquals(target.scoreAwarded() == 0, messages(id).getFirst().message().contains("senza nuovo accredito"));
        }
    }

    @Test
    void simultaneousApprovalOfRetryAndAppealCannotDuplicateCredit() throws Exception {
        Long original = negative(false);
        Long review = appeal(original);
        Long retry = start();
        attempts.completeObjective(player.getEmail(), retry, objectiveId, new SubmitProgressRequest("Foglie", null));
        var codes = race("select id from participations where id = ? for update", retry,
                post(author, "participations/" + retry + "/objectives/" + objectiveId + "/verify",
                        "{\"approved\":true,\"note\":\"Verificata\"}"),
                decision(admin, review, true));
        assertEquals(200, codes.getFirst());
        assertTrue(Set.of(200, 409).contains(codes.getLast()), codes.toString());
        if (codes.getLast() == 409) {
            assertEquals(AppealStatus.PENDING, moderation.getMyAppeals(player.getEmail()).getFirst().status());
            assertTrue(messages(review).isEmpty());
            assertEquals(0, decisions(review));
            decide(review, true);
        }
        assertNoNewCredit(review, original, retry);
    }

    private Long report(User reporter) {
        return moderation.createReport(reporter.getEmail(),
                new CreateReportRequest(missionId, ReportReason.OTHER, "Descrizione incerta")).id();
    }

    @Test
    void simultaneousSanctionsOnSameReportHaveOneWinner() throws Exception {
        Long id = report(player);
        String route = "admin/reports/" + id + "/decide";
        var codes = race("select id from reports where id = ? for update", id,
                post(admin, route, "{\"action\":\"REMOVE_MISSION\",\"decisionNote\":\"Rimozione\"}"),
                post(secondAdmin, route, "{\"action\":\"DISMISS\",\"decisionNote\":\"Archiviazione\"}"));
        assertEquals(List.of(200, 409), codes.stream().sorted().toList());
        assertEquals(codes.getFirst() == 200 ? MissionStatus.REMOVED : MissionStatus.PUBLISHED,
                missions.findById(missionId).orElseThrow().getStatus());
        assertEquals(1, sql.queryForObject(
                "select count(*) from moderation_logs where target_type='REPORT' and target_id=?", Integer.class, id));
    }

    @Test
    void concurrentRevocationsRestoreOnlyAfterBothSanctionsAreLifted() throws Exception {
        Long first = report(player);
        Long second = report(SyntheticUsers.create(users, Role.USER));
        moderation.decideReport(admin.getEmail(), first, new DecideReportRequest(REMOVE_MISSION, "Prima misura"));
        moderation.decideReport(admin.getEmail(), second, new DecideReportRequest(SUSPEND_MISSION, "Seconda misura"));
        Long a = moderation.createAppeal(author.getEmail(), new CreateAppealRequest(MODERATION_REPORT, first, REASON)).id();
        Long b = moderation.createAppeal(author.getEmail(), new CreateAppealRequest(MODERATION_REPORT, second, REASON)).id();
        var codes = race("select id from missions where id = ? for update", missionId,
                decision(admin, a, true), decision(secondAdmin, b, true));
        assertEquals(List.of(200, 200), codes);
        assertEquals(MissionStatus.PUBLISHED, missions.findById(missionId).orElseThrow().getStatus());
        assertEquals(1, decisions(a));
        assertEquals(1, decisions(b));
    }
}
