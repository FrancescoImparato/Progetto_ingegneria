package it.unina.sidequest.unit;

import it.unina.sidequest.dto.SubmitProgressRequest;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.exception.ParticipationExpiredException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.ParticipationRepository;
import it.unina.sidequest.repository.UserRepository;
import it.unina.sidequest.service.NotificationService;
import it.unina.sidequest.service.ParticipationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ParticipationServiceUnitTest {
    private static final String EMAIL = "player@example.invalid";
    private final ParticipationRepository attempts = mock(ParticipationRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final NotificationService notices = mock(NotificationService.class);
    private final ParticipationService service = new ParticipationService(
            attempts, mock(MissionRepository.class), users, notices);
    private final User player = mock(User.class);
    private final User author = mock(User.class);
    private final Mission mission = mock(Mission.class);
    private final Objective objective = mock(Objective.class);
    private Participation attempt;

    @BeforeEach
    void prepare() {
        when(player.getId()).thenReturn(1L);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(player));
        when(mission.getAuthor()).thenReturn(author);
        when(mission.getPoints()).thenReturn(120);
        when(mission.getObjectives()).thenReturn(List.of(objective));
        when(objective.getId()).thenReturn(9L);
        when(objective.isRequiresProof()).thenReturn(true);
        prepareAttempt(Instant.now());
    }

    private void prepareAttempt(Instant start) {
        attempt = spy(new Participation(player, mission, start));
        doReturn(7L).when(attempt).getId();
        when(attempts.findForUpdateById(7L)).thenReturn(Optional.of(attempt));
    }

    private void rejected(Long objectiveId, SubmitProgressRequest body, HttpStatus expected) {
        var error = assertThrows(BusinessException.class,
                () -> service.completeObjective(EMAIL, 7L, objectiveId, body));
        assertEquals(expected, error.getStatus());
        verify(attempts, never()).save(any());
        verifyNoInteractions(notices);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void missingEvidence(String text) {
        rejected(9L, text == null ? null : new SubmitProgressRequest(text, " "), HttpStatus.BAD_REQUEST);
        assertFalse(attempt.getProgresses().getFirst().isCompleted());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void oneNonBlankFieldIsEnough(boolean image) {
        String url = image ? "https://example.invalid/prova" : null;
        String text = image ? " " : "x";
        var result = service.completeObjective(EMAIL, 7L, 9L, new SubmitProgressRequest(text, url));
        assertEquals(ParticipationStatus.PENDING_VERIFICATION, result.status());
        assertEquals(0, result.scoreAwarded());
        var proof = result.objectives().getFirst();
        assertEquals(VerificationStatus.PENDING, proof.verificationStatus());
        assertEquals(text, proof.proofText());
        assertEquals(url, proof.proofImageUrl());
        verify(attempts).save(attempt);
        verify(notices).notify(eq(author), eq(NotificationType.PROOF_SUBMITTED), anyString(), eq(7L));
        verifyNoMoreInteractions(notices);
    }

    @Test
    void automaticObjectiveCompletesAndRewardsOnce() {
        when(objective.isRequiresProof()).thenReturn(false);
        var result = service.completeObjective(EMAIL, 7L, 9L, null);
        assertEquals(ParticipationStatus.COMPLETED, result.status());
        assertEquals(120, result.scoreAwarded());
        assertEquals(VerificationStatus.APPROVED, result.objectives().getFirst().verificationStatus());
        var error = assertThrows(BusinessException.class, () -> service.completeObjective(EMAIL, 7L, 9L, null));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(attempts).save(attempt);
        verify(notices).notify(eq(player), eq(NotificationType.MISSION_COMPLETED), contains("120"), eq(7L));
        verifyNoMoreInteractions(notices);
    }

    @Test
    void alreadySubmittedWhileAnotherObjectiveIsOpen() {
        when(mission.getObjectives()).thenReturn(List.of(objective, mock(Objective.class)));
        prepareAttempt(Instant.now());
        attempt.getProgresses().getFirst().submit("originale", null, Instant.now());
        rejected(9L, new SubmitProgressRequest("nuova", null), HttpStatus.CONFLICT);
        assertEquals("originale", attempt.getProgresses().getFirst().getProofText());
    }

    @Test
    void foreignObjective() {
        rejected(10L, null, HttpStatus.NOT_FOUND);
    }

    @Test
    void outsiderCannotSubmit() {
        User other = mock(User.class);
        when(other.getId()).thenReturn(2L);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(other));
        rejected(9L, null, HttpStatus.FORBIDDEN);
    }

    @Test
    void lateSubmissionExpiresOnlyOnce() {
        when(mission.isSecretTimed()).thenReturn(true);
        when(mission.getDurationMinutes()).thenReturn(1);
        prepareAttempt(Instant.EPOCH);
        assertThrows(ParticipationExpiredException.class, () -> service.completeObjective(EMAIL, 7L, 9L, null));
        assertEquals(ParticipationStatus.EXPIRED, attempt.getStatus());
        assertFalse(attempt.getProgresses().getFirst().isCompleted());
        var error = assertThrows(BusinessException.class, () -> service.completeObjective(EMAIL, 7L, 9L, null));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(notices).notify(eq(player), eq(NotificationType.MISSION_EXPIRED), anyString(), eq(7L));
        verifyNoMoreInteractions(notices);
    }
}
