// service/ModerationService.java
package it.unina.sidequest.service;

import it.unina.sidequest.dto.*;
import it.unina.sidequest.exception.BusinessException;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class ModerationService {

    private static final String PUBLIC_BEFORE_SANCTION = "PUBLIC_BEFORE_SANCTION";
    private static final String PRIVATE_TITLE = "Missione non disponibile";

    private final ReportRepository reportRepository;
    private final AppealRepository appealRepository;
    private final ModerationLogRepository logRepository;
    private final MissionRepository missionRepository;
    private final ParticipationRepository participationRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final ParticipationService participationService;

    public ModerationService(
        ReportRepository reportRepository,
        AppealRepository appealRepository,
        ModerationLogRepository logRepository,
        MissionRepository missionRepository,
        ParticipationRepository participationRepository,
        UserRepository userRepository,
        NotificationService notificationService,
        ParticipationService participationService
    ) {
        this.reportRepository = reportRepository;
        this.appealRepository = appealRepository;
        this.logRepository = logRepository;
        this.missionRepository = missionRepository;
        this.participationRepository = participationRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.participationService = participationService;
    }

    // --- R13: Segnalazioni ---
    @Transactional
    public ReportResponse createReport(String userEmail, CreateReportRequest req) {
        User reporter = findUser(userEmail);
        Mission mission = missionRepository.findById(req.missionId())
            .filter(Mission::isPublished)
            .orElseThrow(() -> new BusinessException("Missione non trovata", HttpStatus.NOT_FOUND));

        if (mission.isOwnedBy(reporter)) {
            throw new BusinessException("Non puoi segnalare una tua missione", HttpStatus.BAD_REQUEST);
        }
        if (reportRepository.existsByReporterIdAndMissionIdAndStatus(reporter.getId(), mission.getId(), ReportStatus.OPEN)) {
            throw new BusinessException("Hai già una segnalazione aperta per questa missione", HttpStatus.CONFLICT);
        }

        Report report = reportRepository.save(new Report(reporter, mission, req.reason(), req.details().trim()));
        return ReportResponse.from(report);
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> getMyReports(String userEmail) {
        User reporter = findUser(userEmail);
        return reportRepository.findByReporterIdOrderByCreatedAtDesc(reporter.getId())
            .stream().map(this::responseForReporter).toList();
    }

    private ReportResponse responseForReporter(Report report) {
        Mission mission = report.getMission();
        if (hasPublicationEvidence(mission)) {
            return ReportResponse.from(report);
        }
        // Segnalazioni pregresse su bozze: mantenere consultabile lo stato della segnalazione.
        return new ReportResponse(report.getId(), mission.getId(), PRIVATE_TITLE, null,
            report.getReporter().getId(), report.getReporter().getNickname(), report.getReason(),
            report.getDetails(), report.getStatus(), report.getActionTaken(), null,
            report.getDecidedAt(), report.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> getAllReports() {
        return reportRepository.findAllByOrderByCreatedAtDesc()
            .stream().map(ReportResponse::from).toList();
    }

    // --- R14: Moderazione Admin ---
    @Transactional
    public ReportResponse decideReport(String adminEmail, Long reportId, DecideReportRequest req) {
        User admin = findUser(adminEmail);
        Report report = reportRepository.findForUpdateById(reportId)
            .orElseThrow(() -> new BusinessException("Segnalazione non trovata", HttpStatus.NOT_FOUND));

        Mission mission = lockMission(report);
        if (mission.getStatus() == MissionStatus.DRAFT && req.action() != ModerationAction.DISMISS) {
            throw new BusinessException("Una bozza non può essere sanzionata", HttpStatus.CONFLICT);
        }
        Instant now = Instant.now();
        try {
            report.decide(admin, req.action(), req.decisionNote(), now);
        } catch (IllegalStateException ex) {
            throw new BusinessException(ex.getMessage(), HttpStatus.CONFLICT);
        }

        boolean publicTitle = hasPublicationEvidence(mission);
        if (report.getStatus() == ReportStatus.ACTION_TAKEN) {
            // Dopo la sospensione lo stato della missione, da solo, non prova la pubblicazione.
            if (mission.isPublished()) {
                logRepository.save(new ModerationLog(admin, PUBLIC_BEFORE_SANCTION, "MISSION",
                    mission.getId(), "Missione pubblicata prima della sanzione sul report #" + reportId));
            }
            applyActiveSanctions(mission);
            String action = req.action() == ModerationAction.REMOVE_MISSION ? "Rimozione" : "Sospensione";
            String remaining = req.action() == ModerationAction.SUSPEND_MISSION
                    && mission.getStatus() == MissionStatus.REMOVED ? " (resta rimossa)" : "";
            notificationService.notify(
                mission.getAuthor(),
                NotificationType.MISSION_MODERATED,
                action + " della missione '" + mission.getTitle() + "'" + remaining
                    + ": " + notificationSummary(report.getDecisionNote()),
                report.getId()
            );
        }

        notificationService.notify(
            report.getReporter(),
            NotificationType.REPORT_DECIDED,
            "La tua segnalazione su '" + (publicTitle ? mission.getTitle() : PRIVATE_TITLE)
                + "' è stata esaminata (" + report.getStatus() + ").",
            report.getId()
        );

        logRepository.save(new ModerationLog(
            admin, req.action().name(), "REPORT", report.getId(), req.decisionNote()
        ));

        reportRepository.save(report);
        return ReportResponse.from(report);
    }

    // --- R15: Contestazioni e riesame ---
    @Transactional
    public AppealResponse createAppeal(String userEmail, CreateAppealRequest req) {
        User requester = findUser(userEmail);

        // Il bersaglio esiste anche prima del primo ricorso. Controlla prima la titolarità.
        if (req.targetType() == AppealTargetType.MODERATION_REPORT) {
            Report report = reportRepository.findForUpdateById(req.targetId())
                .orElseThrow(() -> new BusinessException("Segnalazione non trovata", HttpStatus.NOT_FOUND));
            if (!report.getMission().isOwnedBy(requester)) {
                throw new BusinessException("Solo l'autore della missione può contestare la moderazione", HttpStatus.FORBIDDEN);
            }
            checkNoAppeal(req);
            if (report.getStatus() != ReportStatus.ACTION_TAKEN) {
                throw new BusinessException("Puoi chiedere il riesame solo per sanzioni effettive", HttpStatus.BAD_REQUEST);
            }
        } else {
            Participation p = participationRepository.findForUpdateById(req.targetId())
                .orElseThrow(() -> new BusinessException("Partecipazione non trovata", HttpStatus.NOT_FOUND));
            if (!p.getUser().getId().equals(requester.getId())) {
                throw new BusinessException("Solo il partecipante coinvolto può contestare l'esito", HttpStatus.FORBIDDEN);
            }
            checkNoAppeal(req);
            if (!isNegativeOutcome(p)) {
                throw new BusinessException("Puoi contestare solo un esito negativo o scaduto", HttpStatus.BAD_REQUEST);
            }
        }

        Appeal appeal = appealRepository.save(
            new Appeal(requester, req.targetType(), req.targetId(), req.reason().trim())
        );
        return AppealResponse.from(appeal);
    }

    @Transactional(readOnly = true)
    public List<AppealResponse> getMyAppeals(String userEmail) {
        User user = findUser(userEmail);
        return appealRepository.findByRequesterIdOrderByCreatedAtDesc(user.getId())
            .stream().map(AppealResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AppealResponse> getAllAppeals() {
        return appealRepository.findAllByOrderByCreatedAtDesc()
            .stream().map(AppealResponse::from).toList();
    }

    @Transactional
    public AppealResponse decideAppeal(String adminEmail, Long appealId, DecideAppealRequest req) {
        User admin = findUser(adminEmail);
        Appeal appeal = appealRepository.findForUpdateById(appealId)
            .orElseThrow(() -> new BusinessException("Richiesta di riesame non trovata", HttpStatus.NOT_FOUND));

        boolean correctOutcome = req.accepted() && appeal.getTargetType() == AppealTargetType.PARTICIPATION_OUTCOME;
        List<Participation> attempts = correctOutcome && appeal.getStatus() == AppealStatus.PENDING
                ? lockAttempts(appeal) : List.of();
        // L'attesa dei lock può aver superato il termine del nuovo tentativo.
        Instant now = Instant.now();
        try {
            appeal.decide(admin, req.accepted(), req.decisionNote(), now);
        } catch (IllegalStateException ex) {
            throw new BusinessException(ex.getMessage(), HttpStatus.CONFLICT);
        }

        String verdict = req.accepted() ? "ACCOLTA" : "RESPINTA";
        if (correctOutcome) {
            boolean alreadyRewarded = restoreOutcome(appeal, attempts, now);
            if (alreadyRewarded) {
                verdict += " con rettifica senza nuovo accredito. I punti sono già stati assegnati a un altro tentativo";
            }
        } else if (req.accepted()) {
            Report report = reportRepository.findForUpdateById(appeal.getTargetId())
                .orElseThrow(() -> new BusinessException("Segnalazione collegata non trovata", HttpStatus.NOT_FOUND));
            applyActiveSanctions(lockMission(report));
        }

        notificationService.notify(
            appeal.getRequester(),
            NotificationType.APPEAL_DECIDED,
            "La tua richiesta di riesame #" + appeal.getId() + " è stata "
                + verdict + ": " + notificationSummary(appeal.getDecisionNote()),
            appeal.getId()
        );

        logRepository.save(new ModerationLog(
            admin,
            req.accepted() ? "APPEAL_ACCEPTED" : "APPEAL_REJECTED",
            "APPEAL",
            appeal.getId(),
            req.decisionNote()
        ));

        appealRepository.save(appeal);
        return AppealResponse.from(appeal);
    }

    @Transactional(readOnly = true)
    public List<ModerationLogResponse> getAuditLogs() {
        return logRepository.findAllByOrderByCreatedAtDesc()
            .stream().map(ModerationLogResponse::from).toList();
    }

    private void checkNoAppeal(CreateAppealRequest req) {
        if (appealRepository.existsByTargetTypeAndTargetId(req.targetType(), req.targetId())) {
            throw new BusinessException("Esiste già una richiesta di riesame per questo elemento", HttpStatus.CONFLICT);
        }
    }

    private boolean isNegativeOutcome(Participation attempt) {
        return attempt.getStatus() == ParticipationStatus.FAILED || attempt.getStatus() == ParticipationStatus.EXPIRED;
    }

    private Mission lockMission(Report report) {
        return reportRepository.lockMission(report.getMission().getId())
            .orElseThrow(() -> new BusinessException("Missione non trovata", HttpStatus.NOT_FOUND));
    }

    private List<Participation> lockAttempts(Appeal appeal) {
        // Stesso lock di acceptMission, anche quando si decidono ricorsi distinti.
        User player = participationRepository.lockParticipant(appeal.getRequester().getEmail())
            .orElseThrow(() -> new BusinessException("Utente non trovato", HttpStatus.NOT_FOUND));
        return participationRepository.lockAttemptsForAppeal(player.getId(), appeal.getTargetId());
    }

    // Restituisce true se il premio appartiene già a un altro tentativo della stessa coppia.
    private boolean restoreOutcome(Appeal appeal, List<Participation> attempts, Instant now) {
        Participation target = attempts.stream()
            .filter(p -> appeal.getTargetId().equals(p.getId()))
            .findFirst()
            .orElseThrow(() -> new BusinessException("Partecipazione collegata non trovata", HttpStatus.NOT_FOUND));
        if (!isNegativeOutcome(target)) {
            throw new BusinessException("Esito non più rettificabile", HttpStatus.CONFLICT);
        }

        boolean alreadyRewarded = false;
        for (Participation attempt : attempts) {
            if (attempt == target) {
                continue;
            }
            participationService.expireAndNotify(attempt, now);
            if (attempt.getStatus() == ParticipationStatus.IN_PROGRESS
                    || attempt.getStatus() == ParticipationStatus.PENDING_VERIFICATION) {
                throw new BusinessException("Esiste un altro tentativo in corso o in verifica", HttpStatus.CONFLICT);
            }
            if (attempt.getScoreAwarded() > 0) {
                alreadyRewarded = true;
            }
        }
        target.completeAfterAppeal(!alreadyRewarded, now);
        return alreadyRewarded;
    }

    // Titolo fino a 150 unità UTF-16, estratto fino a 240 e spazio per il testo fisso (limite 500).
    private String notificationSummary(String note) {
        int maxCodePoints = 120;
        String text = note.strip();
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints)) + "…";
    }

    private boolean hasPublicationEvidence(Mission mission) {
        if (mission.getStatus() == MissionStatus.DRAFT) {
            return false;
        }
        return mission.isPublished()
            || logRepository.existsByTargetTypeAndTargetIdAndAction("MISSION", mission.getId(), PUBLIC_BEFORE_SANCTION)
            || participationRepository.existsByMissionId(mission.getId());
    }

    private void applyActiveSanctions(Mission mission) {
        List<ModerationAction> active = reportRepository.findActiveSanctions(mission.getId());
        // Una sospensione non può attenuare una rimozione ancora valida.
        if (active.contains(ModerationAction.REMOVE_MISSION)) {
            mission.remove();
        } else if (active.contains(ModerationAction.SUSPEND_MISSION)) {
            mission.suspend();
        } else if (hasPublicationEvidence(mission)) {
            mission.restoreToPublished();
        } else {
            // Il rollback lascia il riesame pendente, senza log o notifiche di accoglimento.
            throw new BusinessException("Pubblicazione precedente non verificabile", HttpStatus.CONFLICT);
        }
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
            .orElseThrow(() -> new BusinessException("Utente non trovato", HttpStatus.NOT_FOUND));
    }
}
