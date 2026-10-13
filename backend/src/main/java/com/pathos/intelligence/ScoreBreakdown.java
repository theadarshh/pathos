package com.pathos.intelligence;

/**
 * The raw weight sums behind {@link CareerFitResult#score()} — exposed so
 * a caller (an API client, or a future AI layer that only *talks about*
 * these numbers) never has to recompute or guess them from the matched/
 * missing lists.
 *
 * <p>{@code hasRequirements=false} is the explicit "this role has zero
 * {@code RoleRequirement} rows of any kind" flag — the one case the
 * scoring formula genuinely cannot answer (see
 * backend/docs/V2.2-DETERMINISTIC-ENGINE.md, "Missing-data handling").
 * When false, {@code score} is 0 by construction, not a fabricated
 * number — the flag is what tells a caller the 0 means "no data", not
 * "zero fit".
 */
public record ScoreBreakdown(
    int requiredWeightTotal,
    int requiredWeightMatched,
    int preferredWeightTotal,
    int preferredWeightMatched,
    boolean hasRequirements
) {
}
