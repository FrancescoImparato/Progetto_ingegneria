// dto/ObjectiveResponse.java
package it.unina.sidequest.dto;

import it.unina.sidequest.model.Objective;

public record ObjectiveResponse(
    Long id, String title, String description, int orderIndex, boolean requiresProof
) {
    public static ObjectiveResponse from(Objective o) {
        return new ObjectiveResponse(o.getId(), o.getTitle(), o.getDescription(), o.getOrderIndex(), o.isRequiresProof());
    }
}