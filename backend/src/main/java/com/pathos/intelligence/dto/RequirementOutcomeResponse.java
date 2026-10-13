package com.pathos.intelligence.dto;

import com.pathos.intelligence.RequirementView;
import java.util.UUID;

/** One requirement's outcome (matched or missing) in a {@link CareerFitAnalysisResponse} list. */
public record RequirementOutcomeResponse(UUID skillId, String skillName, String requirementType, int weight) {

    public static RequirementOutcomeResponse from(RequirementView view) {
        return new RequirementOutcomeResponse(view.skillId(), view.skillName(), view.requirementType().name(), view.weight());
    }
}
