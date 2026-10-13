package com.pathos.intelligence.dto;

import com.pathos.intelligence.ScoreBreakdown;

public record ScoreBreakdownResponse(
    int requiredWeightTotal,
    int requiredWeightMatched,
    int preferredWeightTotal,
    int preferredWeightMatched,
    boolean hasRequirements
) {
    public static ScoreBreakdownResponse from(ScoreBreakdown breakdown) {
        return new ScoreBreakdownResponse(
            breakdown.requiredWeightTotal(),
            breakdown.requiredWeightMatched(),
            breakdown.preferredWeightTotal(),
            breakdown.preferredWeightMatched(),
            breakdown.hasRequirements()
        );
    }
}
