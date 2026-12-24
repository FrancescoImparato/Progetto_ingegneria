// dto/AppealResponse.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.*;
import java.time.Instant;

public record AppealResponse(
    Long id,
    Long requesterId,
    String requesterNickname,
    AppealTargetType targetType,
    Long targetId,
    String reason,
    AppealStatus status,
    String decisionNote,
    Instant decidedAt,
    Instant createdAt
) {
    public static AppealResponse from(Appeal a) {
        return new AppealResponse(
            a.getId(),
            a.getRequester().getId(),
            a.getRequester().getNickname(),
            a.getTargetType(),
            a.getTargetId(),
            a.getReason(),
            a.getStatus(),
            a.getDecisionNote(),
            a.getDecidedAt(),
            a.getCreatedAt()
        );
    }
}