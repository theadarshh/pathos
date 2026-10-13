package com.pathos.intelligence;

import com.pathos.knowledge.RequirementType;
import java.util.UUID;

/**
 * One role requirement, resolved out of JPA before being handed to {@link
 * CareerFitScoringService}. Deliberately a plain record with no entity
 * reference: the scoring service must never touch an {@code EntityManager}
 * or trigger lazy loading, so it can be unit-tested with hand-built
 * instances of this type and no Spring context or database.
 */
public record RequirementView(UUID skillId, String skillName, RequirementType requirementType, int weight) {
}
