package com.pathos.intelligence;

import java.util.List;

/**
 * The output of {@link CareerFitScoringService#score}. This is the single
 * place the score, the matched/missing requirement lists, and the
 * breakdown are computed together — {@code CareerFitAnalysisService}
 * (the gap analysis) reads this same result rather than running a second
 * comparison, so the score, gap list, and explanation can never disagree
 * with each other (see backend/docs/V2.2-DETERMINISTIC-ENGINE.md,
 * "Explainability").
 */
public record CareerFitResult(
    int score,
    List<RequirementView> matchedRequired,
    List<RequirementView> missingRequired,
    List<RequirementView> matchedPreferred,
    List<RequirementView> missingPreferred,
    ScoreBreakdown breakdown,
    String explanation
) {
}
