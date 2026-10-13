package com.pathos.intelligence.dto;

import java.util.List;
import java.util.UUID;

/**
 * The stable, API-facing shape for {@code GET /api/career-fit/{roleId}}.
 * Never a JPA entity — assembled entirely from {@code CareerFitResult}
 * (the deterministic engine's output) plus the target role's own id/name,
 * so the score, the matched/missing lists, and the explanation can never
 * disagree with each other (they all come from one computation).
 *
 * <p>{@code score} reflects career fit — how well self-reported skills
 * line up with this role's requirements — not verified proficiency or
 * employment readiness. See backend/docs/V2.2-DETERMINISTIC-ENGINE.md,
 * "What this is not".
 */
public record CareerFitAnalysisResponse(
    UUID roleId,
    String roleName,
    int score,
    List<RequirementOutcomeResponse> matchedRequired,
    List<RequirementOutcomeResponse> missingRequired,
    List<RequirementOutcomeResponse> matchedPreferred,
    List<RequirementOutcomeResponse> missingPreferred,
    List<UnmatchedSkillResponse> unmatchedProfileSkills,
    ScoreBreakdownResponse breakdown,
    String explanation
) {
}
