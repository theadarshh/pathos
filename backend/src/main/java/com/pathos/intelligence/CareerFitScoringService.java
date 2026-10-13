package com.pathos.intelligence;

import com.pathos.knowledge.RequirementType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The deterministic career-fit scoring engine. Deliberately a plain Java
 * class with zero Spring/JPA dependencies — instantiable via {@code new
 * CareerFitScoringService()} for fast unit tests with hand-built {@link
 * RequirementView} lists and no database or web server, and also
 * registered as a {@code @Component} so {@code CareerFitAnalysisService}
 * can get it injected like everything else.
 *
 * <p>See backend/docs/V2.2-DETERMINISTIC-ENGINE.md, "Score calculation
 * and weighting", for the full formula and a worked example — this class
 * is that formula, and nothing more. No randomness, no I/O, no LLM call:
 * {@link #score} is a pure function of its two arguments.
 *
 * <p>Formula: split {@code requirements} into required ({@code R}) and
 * preferred ({@code P}). Let {@code W(x)} be the sum of weights in a
 * list, and {@code M(x)} the sum of weights for entries whose skill id is
 * in {@code matchedSkillIds}.
 *
 * <pre>
 * requiredRatio  = W(R) &gt; 0 ? M(R) / W(R) : null
 * preferredRatio = W(P) &gt; 0 ? M(P) / W(P) : null
 *
 * both present:      score = round(70 * requiredRatio + 30 * preferredRatio)
 * only requiredRatio: score = round(100 * requiredRatio)
 * only preferredRatio: score = round(100 * preferredRatio)
 * neither (no requirements at all): score = 0, breakdown.hasRequirements = false
 * </pre>
 */
@Component
public class CareerFitScoringService {

    private static final double REQUIRED_WEIGHT_SHARE = 0.70;
    private static final double PREFERRED_WEIGHT_SHARE = 0.30;

    /**
     * @param requirements    every {@code RoleRequirement} for the target role, already
     *                        resolved out of JPA by the caller.
     * @param matchedSkillIds the user's distinct matched canonical skill ids (already
     *                        deduplicated by the caller — see {@code CareerFitAnalysisService}).
     */
    public CareerFitResult score(List<RequirementView> requirements, Set<UUID> matchedSkillIds) {
        List<RequirementView> safeRequirements = requirements == null ? List.of() : requirements;
        Set<UUID> safeMatched = matchedSkillIds == null ? Set.of() : matchedSkillIds;

        List<RequirementView> required = new ArrayList<>();
        List<RequirementView> preferred = new ArrayList<>();
        for (RequirementView requirement : safeRequirements) {
            if (requirement.requirementType() == RequirementType.REQUIRED) {
                required.add(requirement);
            } else {
                preferred.add(requirement);
            }
        }

        List<RequirementView> matchedRequired = matchedOf(required, safeMatched);
        List<RequirementView> missingRequired = missingOf(required, safeMatched);
        List<RequirementView> matchedPreferred = matchedOf(preferred, safeMatched);
        List<RequirementView> missingPreferred = missingOf(preferred, safeMatched);

        int requiredWeightTotal = totalWeight(required);
        int requiredWeightMatched = totalWeight(matchedRequired);
        int preferredWeightTotal = totalWeight(preferred);
        int preferredWeightMatched = totalWeight(matchedPreferred);

        boolean hasRequirements = !safeRequirements.isEmpty();

        Double requiredRatio = requiredWeightTotal > 0 ? (double) requiredWeightMatched / requiredWeightTotal : null;
        Double preferredRatio = preferredWeightTotal > 0 ? (double) preferredWeightMatched / preferredWeightTotal : null;

        int score = computeScore(requiredRatio, preferredRatio);

        ScoreBreakdown breakdown = new ScoreBreakdown(
            requiredWeightTotal,
            requiredWeightMatched,
            preferredWeightTotal,
            preferredWeightMatched,
            hasRequirements
        );

        String explanation = buildExplanation(
            hasRequirements, requiredRatio, preferredRatio, score,
            matchedRequired.size(), missingRequired.size(),
            matchedPreferred.size(), missingPreferred.size()
        );

        return new CareerFitResult(score, matchedRequired, missingRequired, matchedPreferred, missingPreferred, breakdown, explanation);
    }

    private int computeScore(Double requiredRatio, Double preferredRatio) {
        int score;
        if (requiredRatio != null && preferredRatio != null) {
            score = (int) Math.round(100 * (REQUIRED_WEIGHT_SHARE * requiredRatio + PREFERRED_WEIGHT_SHARE * preferredRatio));
        } else if (requiredRatio != null) {
            score = (int) Math.round(100 * requiredRatio);
        } else if (preferredRatio != null) {
            score = (int) Math.round(100 * preferredRatio);
        } else {
            // Role has no requirements of any kind -- the formula cannot
            // answer this; see ScoreBreakdown.hasRequirements and the
            // explanation text, not a fabricated percentage.
            score = 0;
        }
        // Defensive clamp: by construction this is already in [0, 100],
        // since each ratio is in [0, 1] and the weighted sum's weights
        // sum to 100 -- but never trust arithmetic alone for a bound
        // that is part of the public contract.
        return Math.max(0, Math.min(100, score));
    }

    private List<RequirementView> matchedOf(List<RequirementView> requirements, Set<UUID> matchedSkillIds) {
        return requirements.stream().filter(r -> matchedSkillIds.contains(r.skillId())).toList();
    }

    private List<RequirementView> missingOf(List<RequirementView> requirements, Set<UUID> matchedSkillIds) {
        return requirements.stream().filter(r -> !matchedSkillIds.contains(r.skillId())).toList();
    }

    private int totalWeight(List<RequirementView> requirements) {
        return requirements.stream().mapToInt(RequirementView::weight).sum();
    }

    private String buildExplanation(
        boolean hasRequirements,
        Double requiredRatio,
        Double preferredRatio,
        int score,
        int matchedRequiredCount,
        int missingRequiredCount,
        int matchedPreferredCount,
        int missingPreferredCount
    ) {
        if (!hasRequirements) {
            return "This role has no recorded skill requirements yet, so a career-fit score cannot be "
                + "calculated. This reflects a gap in the current knowledge model, not a claim about your fit.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Career-fit score: ").append(score).append("/100. ");
        if (requiredRatio != null) {
            sb.append("Matched ").append(matchedRequiredCount)
                .append(" of ").append(matchedRequiredCount + missingRequiredCount)
                .append(" required skills (").append(Math.round(requiredRatio * 100)).append("% of required weight)");
        } else {
            sb.append("This role defines no required skills");
        }
        if (preferredRatio != null) {
            sb.append("; matched ").append(matchedPreferredCount)
                .append(" of ").append(matchedPreferredCount + missingPreferredCount)
                .append(" preferred skills (").append(Math.round(preferredRatio * 100)).append("% of preferred weight).");
        } else {
            sb.append("; this role defines no preferred skills.");
        }
        if (requiredRatio != null && missingRequiredCount > 0) {
            sb.append(" Required skills carry at least 70% of the score, so closing required gaps matters most.");
        }
        return sb.toString();
    }
}
