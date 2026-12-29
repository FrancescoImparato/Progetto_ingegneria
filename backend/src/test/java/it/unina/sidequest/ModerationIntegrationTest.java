package it.unina.sidequest;

import it.unina.sidequest.dto.CreateAppealRequest;
import it.unina.sidequest.dto.CreateReportRequest;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.security.JwtService;
import it.unina.sidequest.service.MissionService;
import it.unina.sidequest.service.ModerationService;
import it.unina.sidequest.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static it.unina.sidequest.model.ModerationAction.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ModerationIntegrationTest {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    @LocalServerPort private int port;
    @Autowired private UserRepository users;
    @Autowired private MissionRepository missions;
    @Autowired private ModerationService moderation;
    @Autowired private MissionService missionService;
    @Autowired private NotificationService notifications;
    @Autowired private JwtService jwt;
    @Autowired private JdbcTemplate sql;

    private User author;
    private User admin;
    private Long missionId;

    private User user(Role role) {
        String name = UUID.randomUUID().toString().substring(0, 12);
        return users.save(new User(name + "@example.test", UUID.randomUUID().toString(), name, role));
    }

    @BeforeEach
    void setUp() {
        author = user(Role.USER);
        admin = user(Role.ADMIN);
        Mission mission = new Mission("È".repeat(150), "Due segnalazioni", MissionCategory.ENIGMA,
                MissionType.ORDINARY, null, 100, null, null, null, null, author);
        mission.addObjective("Indizio", "Trova", 1, false);
        mission.publish();
        missionId = missions.saveAndFlush(mission).getId();
    }

    @Test
    void privateDraftCannotBeReportedOrDisclosed() throws Exception {
        sql.update("update missions set status = 'DRAFT' where id = ?", missionId);
        var reporter = user(Role.USER);
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/reports"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + jwt.generateToken(reporter))
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"missionId":%d,"reason":"OTHER","details":"Da verificare"}
                        """.formatted(missionId))).build();
        var response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(404, response.statusCode());
        assertFalse(response.body().contains("È"));
        assertTrue(moderation.getMyReports(reporter.getEmail()).isEmpty());
    }

    @Test
    void legacyDraftReportCanOnlyBeDismissedWithoutLeakingTitle() throws Exception {
        var reporter = user(Role.USER);
        Long reportId = report(reporter);
        sql.update("update missions set status = 'DRAFT' where id = ?", missionId);
        decide("reports", reportId, "\"action\":\"SUSPEND_MISSION\"", "Verifica", 409);
        assertVisibility(MissionStatus.DRAFT);
        decide("reports", reportId, "\"action\":\"DISMISS\"", "Archiviata", 200);
        var mine = moderation.getMyReports(reporter.getEmail()).getFirst();
        assertEquals(ReportStatus.DISMISSED, mine.status());
        assertFalse(mine.missionTitle().contains("È"));
        assertFalse(notifications.getAllForUser(reporter.getEmail()).getFirst().message().contains("È"));
    }

    @Test
    void appealWithoutEvidenceOfPriorPublicationCannotPublishLegacyMission() throws Exception {
        Long reportId = report(user(Role.USER));
        // Riproduce lo storico precedente alla registrazione dello stato editoriale.
        sql.update("""
                update reports set status = 'ACTION_TAKEN', action_taken = 'SUSPEND_MISSION',
                    moderator_id = ?, decision_note = 'Sospesa', decided_at = current_timestamp where id = ?
                """, admin.getId(), reportId);
        sql.update("update missions set status = 'SUSPENDED' where id = ?", missionId);
        Long review = appeal(reportId);
        decide("appeals", review, "\"accepted\":true", "Accolto", 409);
        assertVisibility(MissionStatus.SUSPENDED);
        assertEquals("PENDING", sql.queryForObject("select status from appeals where id = ?", String.class, review));
        assertHistory("APPEAL", review, null);
        assertNotification(author, NotificationType.APPEAL_DECIDED, review, false);
    }

    private Long report(User reporter) {
        return moderation.createReport(reporter.getEmail(),
                new CreateReportRequest(missionId, ReportReason.OTHER, "Da verificare")).id();
    }

    private Long appeal(Long reportId) {
        return moderation.createAppeal(author.getEmail(),
                new CreateAppealRequest(AppealTargetType.MODERATION_REPORT, reportId, "Chiedo revisione")).id();
    }

    private void decide(String target, Long id, String decision, String note, int expected) throws Exception {
        String body = """
                {%s, "decisionNote":"%s"}
                """.formatted(decision, note);
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/"
                        + target + "/" + id + "/decide"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + jwt.generateToken(admin))
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        assertEquals(expected, CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    private void sanction(Long id, ModerationAction action) throws Exception {
        decide("reports", id, "\"action\":\"" + action + "\"", "Motivo", 200);
    }

    private void accept(Long appealId) throws Exception {
        decide("appeals", appealId, "\"accepted\":true", "Accolto", 200);
    }

    // Nessuna transazione sul test. Ogni lettura osserva la decisione già confermata.
    private void assertVisibility(MissionStatus expected) throws Exception {
        assertEquals(expected, missions.findById(missionId).orElseThrow().getStatus());
        assertEquals(expected == MissionStatus.PUBLISHED, missionService.searchPublished(null, null, null)
                .stream().anyMatch(m -> m.id().equals(missionId)));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/missions/" + missionId))
                .GET().build();
        assertEquals(expected == MissionStatus.PUBLISHED ? 200 : 404,
                CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    @ParameterizedTest
    @CsvSource({"SUSPEND_MISSION,REMOVE_MISSION,REMOVED", "REMOVE_MISSION,SUSPEND_MISSION,SUSPENDED",
            "SUSPEND_MISSION,SUSPEND_MISSION,SUSPENDED"})
    void earlierAppealPreservesOtherSanction(ModerationAction first, ModerationAction second,
                                            MissionStatus remaining) throws Exception {
        Long one = report(user(Role.USER));
        Long two = report(user(Role.USER));
        sanction(one, first);
        Long review = appeal(one);
        sanction(two, second);
        assertVisibility(first == REMOVE_MISSION ? MissionStatus.REMOVED : remaining);
        accept(review);
        assertVisibility(remaining);
        assertEquals("ACCEPTED", sql.queryForObject("select status from appeals where id = ?", String.class, review));
        assertEquals(2, sql.queryForObject(
                "select count(*) from reports where id in (?, ?) and status = 'ACTION_TAKEN'", Integer.class, one, two));
        assertEquals(3, sql.queryForObject("""
                select count(*) from moderation_logs where actor_id = ? and target_type in ('REPORT', 'APPEAL')
                """, Integer.class, admin.getId()));
        assertEquals(1, sql.queryForObject("""
                select count(*) from moderation_logs where actor_id = ? and target_type = 'MISSION'
                    and target_id = ? and action = 'PUBLIC_BEFORE_SANCTION'
                """, Integer.class, admin.getId(), missionId));
        assertEquals(3, notifications.getAllForUser(author.getEmail()).size());
        accept(appeal(two));
        assertVisibility(MissionStatus.PUBLISHED);
    }

    @Test
    void acceptingOnlySanctionRestoresVisibility() throws Exception {
        Long id = report(user(Role.USER));
        sanction(id, SUSPEND_MISSION);
        assertVisibility(MissionStatus.SUSPENDED);
        accept(appeal(id));
        assertVisibility(MissionStatus.PUBLISHED);
    }

    @Test
    void rejectedAppealKeepsRemovalWhenAnotherSanctionIsLifted() throws Exception {
        Long removal = report(user(Role.USER));
        Long suspension = report(user(Role.USER));
        sanction(removal, REMOVE_MISSION);
        sanction(suspension, SUSPEND_MISSION);
        decide("appeals", appeal(removal), "\"accepted\":false", "Confermata", 200);
        accept(appeal(suspension));
        assertVisibility(MissionStatus.REMOVED);
    }

    private void assertHistory(String type, Long id, String expectedNote) {
        var notes = sql.queryForList(
                "select note from moderation_logs where target_type = ? and target_id = ?", String.class, type, id);
        if (expectedNote == null) {
            assertTrue(notes.isEmpty());
        } else {
            assertEquals(List.of(expectedNote), notes);
        }
    }

    private void assertNotification(User recipient, NotificationType type, Long id, boolean expected) {
        var messages = notifications.getAllForUser(recipient.getEmail()).stream()
                .filter(n -> n.type() == type).toList();
        assertEquals(expected ? 1 : 0, messages.size());
        if (expected) {
            var message = messages.getFirst();
            assertEquals(id, message.referenceId());
            assertFalse(message.message().isBlank());
            assertTrue(message.message().length() <= 500);
            assertFalse(message.message().contains("\uFFFD"));
        }
    }

    // @Size conta unità UTF-16. L'emoji occupa due unità.
    private String unicodeNote(int size) {
        return "🌍" + "è".repeat(size - 2);
    }

    @ParameterizedTest
    @CsvSource({"4,400", "5,200", "1000,200", "1001,400"})
    void reportNoteBoundaries(int length, int status) throws Exception {
        User reporter = user(Role.USER);
        Long id = report(reporter);
        String note = unicodeNote(length);
        decide("reports", id, "\"action\":\"SUSPEND_MISSION\"", note, status);
        boolean valid = status == 200;
        var result = moderation.getMyReports(reporter.getEmail()).getFirst();
        assertEquals(valid ? ReportStatus.ACTION_TAKEN : ReportStatus.OPEN, result.status());
        assertEquals(valid ? note : null, result.decisionNote());
        assertHistory("REPORT", id, valid ? note : null);
        assertVisibility(valid ? MissionStatus.SUSPENDED : MissionStatus.PUBLISHED);
        assertNotification(author, NotificationType.MISSION_MODERATED, id, valid);
        assertNotification(reporter, NotificationType.REPORT_DECIDED, id, valid);
    }

    @ParameterizedTest
    @CsvSource({"4,400", "5,200", "1000,200", "1001,400"})
    void appealNoteBoundaries(int length, int status) throws Exception {
        Long reportId = report(user(Role.USER));
        sanction(reportId, REMOVE_MISSION);
        Long id = appeal(reportId);
        String note = unicodeNote(length);
        decide("appeals", id, "\"accepted\":true", note, status);
        boolean valid = status == 200;
        var result = moderation.getMyAppeals(author.getEmail()).getFirst();
        assertEquals(valid ? AppealStatus.ACCEPTED : AppealStatus.PENDING, result.status());
        assertEquals(valid ? note : null, result.decisionNote());
        assertHistory("APPEAL", id, valid ? note : null);
        assertVisibility(valid ? MissionStatus.PUBLISHED : MissionStatus.REMOVED);
        assertNotification(author, NotificationType.APPEAL_DECIDED, id, valid);
    }

    @Test
    void longRemovalKeepsFullNoteAndShortUnicodePreview() throws Exception {
        Long id = report(user(Role.USER));
        String note = "🌍".repeat(121) + "è".repeat(758);
        decide("reports", id, "\"action\":\"REMOVE_MISSION\"", note, 200);
        assertHistory("REPORT", id, note);
        assertNotification(author, NotificationType.MISSION_MODERATED, id, true);
        String message = notifications.getAllForUser(author.getEmail()).getFirst().message();
        assertTrue(message.endsWith("🌍".repeat(120) + "…"));
        assertVisibility(MissionStatus.REMOVED);
    }
}
