package it.unina.sidequest.unit;

import it.unina.sidequest.dto.DecideAppealRequest;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.*;
import it.unina.sidequest.service.ModerationService;
import it.unina.sidequest.service.NotificationService;
import it.unina.sidequest.service.ParticipationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationServiceUnitTest {
    private static final String ADMIN = "admin@example.invalid";
    private static final String PLAYER = "player@example.invalid";
    private final AppealRepository appeals = mock(AppealRepository.class);
    private final ReportRepository reports = mock(ReportRepository.class);
    private final ModerationLogRepository logs = mock(ModerationLogRepository.class);
    private final ParticipationRepository attempts = mock(ParticipationRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final NotificationService notices = mock(NotificationService.class);
    private final ModerationService service = new ModerationService(reports, appeals, logs,
            mock(MissionRepository.class), attempts, users, notices, mock(ParticipationService.class));
    private final User player = mock(User.class);
    private final User admin = mock(User.class);
    private final Appeal appeal = spy(new Appeal(player, AppealTargetType.PARTICIPATION_OUTCOME, 7L, "Motivo"));

    @BeforeEach
    void prepare() {
        when(users.findByEmail(ADMIN)).thenReturn(Optional.of(admin));
        when(player.getId()).thenReturn(1L);
        when(player.getEmail()).thenReturn(PLAYER);
        doReturn(55L).when(appeal).getId();
        when(appeals.findForUpdateById(55L)).thenReturn(Optional.of(appeal));
    }

    private Participation failedAttempt() {
        Mission mission = mock(Mission.class);
        Objective objective = mock(Objective.class);
        when(mission.getId()).thenReturn(3L);
        when(mission.getPoints()).thenReturn(120);
        when(mission.getObjectives()).thenReturn(List.of(objective));
        when(objective.isRequiresProof()).thenReturn(true);
        var attempt = spy(new Participation(player, mission, Instant.EPOCH));
        doReturn(7L).when(attempt).getId();
        var proof = attempt.getProgresses().getFirst();
        proof.submit("Prova", null, Instant.EPOCH);
        proof.verify(false, "Respinta", Instant.EPOCH);
        attempt.evaluateOutcome(Instant.EPOCH);
        assertEquals(ParticipationStatus.FAILED, attempt.getStatus());
        when(attempts.lockParticipant(PLAYER)).thenReturn(Optional.of(player));
        when(attempts.lockAttemptsForAppeal(1L, 7L)).thenReturn(List.of(attempt));
        return attempt;
    }

    private void verifyDecision(String action, String note, String preview) {
        var entry = ArgumentCaptor.forClass(ModerationLog.class);
        verify(logs).save(entry.capture());
        assertEquals(action, entry.getValue().getAction());
        assertEquals(note, entry.getValue().getNote());
        assertEquals(55L, entry.getValue().getTargetId());
        assertSame(admin, entry.getValue().getActor());
        verify(appeals).save(appeal);
        verify(notices).notify(eq(player), eq(NotificationType.APPEAL_DECIDED), endsWith(preview), eq(55L));
        verifyNoMoreInteractions(logs, notices);
    }

    @ParameterizedTest
    @ValueSource(ints = {119, 120, 121})
    void rejectionKeepsFullNoteAndTruncatesOnlyThePreview(int length) {
        String note = "x".repeat(Math.min(119, length)) + (length >= 120 ? "🌿" : "") + (length > 120 ? "z" : "");
        var result = service.decideAppeal(ADMIN, 55L, new DecideAppealRequest(false, note));
        assertEquals(AppealStatus.REJECTED, result.status());
        assertEquals("Motivo", result.reason());
        assertEquals(note, result.decisionNote());
        assertNotNull(result.decidedAt());
        verifyNoInteractions(attempts, reports);
        String preview = length <= 120 ? note : "x".repeat(119) + "🌿…";
        verifyDecision("APPEAL_REJECTED", note, "RESPINTA: " + preview);
    }

    @Test
    void acceptedAppealCorrectsOnlyTheOutcome() {
        Participation attempt = failedAttempt();
        var result = service.decideAppeal(ADMIN, 55L, new DecideAppealRequest(true, "Valida"));
        assertEquals(AppealStatus.ACCEPTED, result.status());
        assertEquals(ParticipationStatus.COMPLETED, attempt.getStatus());
        assertEquals(120, attempt.getScoreAwarded());
        assertEquals(result.decidedAt(), attempt.getCompletedAt());
        assertEquals(VerificationStatus.REJECTED, attempt.getProgresses().getFirst().getVerificationStatus());
        verify(attempts).lockAttemptsForAppeal(1L, 7L);
        verifyDecision("APPEAL_ACCEPTED", "Valida", "ACCOLTA: Valida");
    }

    private void refused(HttpStatus status) {
        var error = assertThrows(BusinessException.class,
                () -> service.decideAppeal(ADMIN, 55L, new DecideAppealRequest(true, "Valida")));
        assertEquals(status, error.getStatus());
        verify(appeals, never()).save(any());
        verifyNoInteractions(logs, notices);
    }

    @Test
    void conflictingAttemptPreventsCredit() {
        var attempt = failedAttempt();
        var retry = new Participation(player, attempt.getMission(), Instant.EPOCH);
        when(attempts.lockAttemptsForAppeal(1L, 7L)).thenReturn(List.of(retry, attempt));
        refused(HttpStatus.CONFLICT);
        assertEquals(ParticipationStatus.FAILED, attempt.getStatus());
        assertEquals(0, attempt.getScoreAwarded());
    }

    @Test
    void acceptanceKeepsTheOriginalRewardOnTheRetry() {
        var attempt = failedAttempt();
        var retry = new Participation(player, attempt.getMission(), Instant.EPOCH);
        var proof = retry.getProgresses().getFirst();
        proof.submit("Prova", null, Instant.EPOCH);
        proof.verify(true, "Valida", Instant.EPOCH);
        retry.evaluateOutcome(Instant.EPOCH);
        when(attempts.lockAttemptsForAppeal(1L, 7L)).thenReturn(List.of(retry, attempt));

        var result = service.decideAppeal(ADMIN, 55L, new DecideAppealRequest(true, "Valida"));
        assertEquals(AppealStatus.ACCEPTED, result.status());
        assertEquals(ParticipationStatus.COMPLETED, attempt.getStatus());
        assertEquals(0, attempt.getScoreAwarded());
        assertEquals(120, retry.getScoreAwarded());
        assertEquals(Instant.EPOCH, retry.getCompletedAt());
        verifyDecision("APPEAL_ACCEPTED", "Valida", "Valida");
        verify(notices).notify(eq(player), eq(NotificationType.APPEAL_DECIDED),
                contains("senza nuovo accredito"), eq(55L));
    }

    @Test
    void outcomeAlreadyCorrectedIsNotEligible() {
        var attempt = failedAttempt();
        attempt.completeAfterAppeal(true, Instant.EPOCH);
        refused(HttpStatus.CONFLICT);
        assertEquals(Instant.EPOCH, attempt.getCompletedAt());
    }

    @Test
    void closedAppealCannotBeReversed() {
        appeal.decide(admin, false, "Respinta", Instant.EPOCH);
        refused(HttpStatus.CONFLICT);
        assertEquals(AppealStatus.REJECTED, appeal.getStatus());
        assertEquals("Respinta", appeal.getDecisionNote());
        verifyNoInteractions(attempts);
    }

    @Test
    void missingAppeal() {
        when(appeals.findForUpdateById(55L)).thenReturn(Optional.empty());
        refused(HttpStatus.NOT_FOUND);
        verifyNoInteractions(attempts);
    }
}
