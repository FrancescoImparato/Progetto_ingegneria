package it.unina.sidequest;

import it.unina.sidequest.dto.SubmitProgressRequest;
import it.unina.sidequest.dto.VerifyProofRequest;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.ParticipationRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.service.ParticipationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpStatus.*;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ParticipationRulesIntegrationTest {
    @Autowired private ParticipationService service;
    @Autowired private UserRepository users;
    @Autowired private MissionRepository missions;
    @Autowired private ParticipationRepository participations;

    private User author;
    private User player;
    private Mission mission;
    private Long objectiveId;

    // Spring annulla la transazione dopo ogni test, inclusi i dati di preparazione.
    @BeforeEach
    void setUp() {
        author = users.save(new User("author@rules.test", "unused", "rulesAuthor", Role.USER));
        player = users.save(new User("player@rules.test", "unused", "rulesPlayer", Role.USER));
        mission = new Mission("Enigma a Napoli", "Trova la risposta", MissionCategory.ENIGMA,
                MissionType.SECRET_TIMED, 20, 100, null, null, null, null, author);
        mission.addObjective("Indizio", "Invia la soluzione", 1, true);
        mission.publish();
        missions.saveAndFlush(mission);
        objectiveId = mission.getObjectives().get(0).getId();
        assertNotNull(objectiveId);
    }

    private Long accept() {
        return service.acceptMission(player.getEmail(), mission.getId()).id();
    }

    private void expectStatus(HttpStatus expected, Executable action) {
        BusinessException error = assertThrows(BusinessException.class, action);
        assertEquals(expected, error.getStatus(), error.getMessage());
    }

    @Test
    @DisplayName("TC-05 - Accettazione valida con timer di venti minuti")
    void acceptsPublishedMission() {
        var result = service.acceptMission(player.getEmail(), mission.getId());
        participations.flush();
        assertNotNull(result.id());
        assertEquals(player.getId(), result.participantId());
        assertEquals(mission.getId(), result.missionId());
        assertEquals(ParticipationStatus.IN_PROGRESS, result.status());
        assertEquals(result.acceptedAt().plusSeconds(1200), result.expiresAt());
        assertEquals(1, result.objectives().size());
    }

    @Test
    @DisplayName("TC-06 - L'autore non può accettare la propria missione")
    void rejectsAuthor() {
        expectStatus(BAD_REQUEST, () -> service.acceptMission(author.getEmail(), mission.getId()));
    }

    @Test
    @DisplayName("TC-07 - Una partecipazione attiva impedisce una seconda accettazione")
    void rejectsDuplicate() {
        accept();
        expectStatus(CONFLICT, this::accept);
    }

    @Test
    @DisplayName("TC-08 - Missione inesistente")
    void rejectsMissingMission() {
        expectStatus(NOT_FOUND, () -> service.acceptMission(player.getEmail(), -1L));
    }

    @Test
    @DisplayName("TC-09 - Una missione sospesa non è disponibile")
    void rejectsSuspendedMission() {
        mission.suspend();
        missions.flush();
        expectStatus(CONFLICT, this::accept);
    }

    @Test
    @DisplayName("TC-10 - L'autore non può abbandonare per conto del partecipante")
    void rejectsAbandonByAuthor() {
        Long id = accept();
        expectStatus(FORBIDDEN, () -> service.abandonMission(author.getEmail(), id));
    }

    @Test
    @DisplayName("TC-11 - L'autore non può completare l'obiettivo al posto del partecipante")
    void rejectsSubmissionByAuthor() {
        Long id = accept();
        expectStatus(FORBIDDEN, () -> service.completeObjective(author.getEmail(), id,
                objectiveId, new SubmitProgressRequest("Soluzione", null)));
    }

    @Test
    @DisplayName("TC-12 - Una prova composta da soli spazi non è valida")
    void rejectsBlankProof() {
        Long id = accept();
        expectStatus(BAD_REQUEST, () -> service.completeObjective(player.getEmail(), id,
                objectiveId, new SubmitProgressRequest("   ", null)));
    }

    @Test
    @DisplayName("TC-13 - Il partecipante non può approvare la propria prova")
    void rejectsSelfApproval() {
        Long id = accept();
        service.completeObjective(player.getEmail(), id, objectiveId,
                new SubmitProgressRequest("Soluzione", null));
        expectStatus(FORBIDDEN, () -> service.verifyObjectiveProof(player.getEmail(), id,
                objectiveId, new VerifyProofRequest(true, null)));
    }

    @Test
    @DisplayName("TC-14 - Il servizio rifiuta una prova oltre la scadenza")
    void rejectsLateSubmission() {
        // La missione dura 20 minuti. Retrodatando l'inizio evitiamo attese reali.
        Participation late = participations.saveAndFlush(
                new Participation(player, mission, Instant.now().minusSeconds(1260)));
        expectStatus(CONFLICT, () -> service.completeObjective(player.getEmail(), late.getId(),
                objectiveId, new SubmitProgressRequest("Soluzione", null)));
        assertEquals(ParticipationStatus.EXPIRED, late.getStatus());
    }
}
