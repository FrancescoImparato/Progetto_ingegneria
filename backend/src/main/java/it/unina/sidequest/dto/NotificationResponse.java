// dto/NotificationResponse.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.Notification;
import it.unina.sidequest.model.NotificationType;
import java.time.Instant;

public record NotificationResponse(
    Long id, NotificationType type, String message, Long referenceId, boolean read, Instant createdAt
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
            n.getId(), n.getType(), n.getMessage(), n.getReferenceId(), n.isRead(), n.getCreatedAt()
        );
    }
}