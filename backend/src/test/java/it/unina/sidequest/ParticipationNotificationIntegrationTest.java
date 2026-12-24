package it.unina.sidequest;

import it.unina.sidequest.dto.SubmitProgressRequest;
import it.unina.sidequest.dto.VerifyProofRequest;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.NotificationRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.service.ParticipationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import static it.unina.sidequest.model.NotificationType.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ParticipationNotificationIntegrationTest {
    @Autowired private ParticipationService service;
    @Autowired private UserRepository users;
    @Autowired private MissionRepository missions;
    @Autowired private NotificationRepository notifications;

    private User author;
    private User player;
    private Mission mission;
    private Long id;

    @BeforeEach
    void setUp() {
        author = users.save(new User("author@alerts.test", "unused", "alertsAuthor", Role.USER));
        player = users.save(new User("player@alerts.test", "unused", "alertsPlayer", Role.USER));
    }

    private void start(boolean... proofs) {
        mission = new Mission("Indizi", "Trova gli indizi", MissionCategory.ENIGMA,
                MissionType.ORDINARY, null, 100, null, null, null, null, author);
        for (int i = 0; i < proofs.length; i++) {
            mission.addObjective("Indizio " + (i + 1), "Rispondi", i + 1, proofs[i]);
        }
        mission.publish();
        missions.saveAndFlush(mission);
        id = service.acceptMission(player.getEmail(), mission.getId()).id();
    }

    private Long objective(int index) {
        return mission.getObjectives().get(index).getId();
    }

    private void submit(int index) {
        service.completeObjective(player.getEmail(), id, objective(index),
                new SubmitProgressRequest("Soluzione", null));
    }

    private void verify(int index, boolean approved) {
        service.verifyObjectiveProof(author.getEmail(), id, objective(index),
                new VerifyProofRequest(approved, null));
    }

    private long count(User recipient, NotificationType type) {
        return notifications.findByRecipientIdOrderByCreatedAtDesc(recipient.getId()).stream()
                .filter(n -> n.getType() == type && id.equals(n.getReferenceId()))
                .count();
    }

    @Test
    void notifiesPlayerOnlyAfterLastObjective() {
        start(false, false);
        submit(0);
        assertEquals(0, count(player, MISSION_COMPLETED));
        submit(1);
        assertEquals(1, count(player, MISSION_COMPLETED));
        assertEquals(0, count(author, MISSION_COMPLETED));
        assertEquals(0, count(author, PROOF_SUBMITTED));
    }

    @Test
    void notifiesAuthorWhenVerificationIsNeeded() {
        start(true);
        submit(0);
        assertEquals(1, count(author, PROOF_SUBMITTED));
        assertEquals(0, count(player, PROOF_SUBMITTED));
        assertEquals(0, count(player, MISSION_COMPLETED));
    }

    @Test
    void finalApprovalNotifiesPlayerWithoutRepeatingSubmission() {
        start(true, true);
        submit(0);
        submit(1);
        verify(0, true);
        assertEquals(1, count(author, PROOF_SUBMITTED));
        assertEquals(0, count(player, MISSION_COMPLETED));
        verify(1, true);
        assertEquals(1, count(player, MISSION_COMPLETED));
        assertEquals(2, count(player, PROOF_VERIFIED));
        assertEquals(1, count(author, PROOF_SUBMITTED));
    }

    @Test
    void rejectionSendsVerificationWithoutCompletion() {
        start(true);
        submit(0);
        verify(0, false);
        assertEquals(1, count(player, PROOF_VERIFIED));
        assertEquals(0, count(player, MISSION_COMPLETED));
    }
}
