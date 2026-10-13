package com.pathos.intelligence;

import static org.assertj.core.api.Assertions.assertThat;

import com.pathos.knowledge.RequirementType;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure unit tests for the deterministic scoring formula -- no Spring
 * context, no database, no web server: {@link CareerFitScoringService} is
 * instantiated directly with hand-built {@link RequirementView} lists,
 * exactly as backend/docs/V2.2-DETERMINISTIC-ENGINE.md requires ("Easy to
 * unit test without a running web server").
 */
class CareerFitScoringServiceTest {

    private final CareerFitScoringService scoringService = new CareerFitScoringService();

    private static RequirementView required(String name, int weight) {
        return new RequirementView(UUID.randomUUID(), name, RequirementType.REQUIRED, weight);
    }

    private static RequirementView preferred(String name, int weight) {
        return new RequirementView(UUID.randomUUID(), name, RequirementType.PREFERRED, weight);
    }

    @Test
    void workedExample_devOpsEngineerWithThreeMatchedSkills_scoresFifty() {
        // The exact worked example from the V2.2 design doc: required =
        // Git(9) AWS(9) Docker(9) CI/CD(9) -> W(R)=36; preferred =
        // Linux(6) Kubernetes(3) Terraform(3) -> W(P)=12. Matched: Git,
        // Docker (required, M(R)=18) and Linux (preferred, M(P)=6).
        RequirementView git = required("Git", 9);
        RequirementView aws = required("AWS", 9);
        RequirementView docker = required("Docker", 9);
        RequirementView cicd = required("CI/CD", 9);
        RequirementView linux = preferred("Linux", 6);
        RequirementView kubernetes = preferred("Kubernetes", 3);
        RequirementView terraform = preferred("Terraform", 3);

        List<RequirementView> requirements = List.of(git, aws, docker, cicd, linux, kubernetes, terraform);
        Set<UUID> matched = Set.of(git.skillId(), docker.skillId(), linux.skillId());

        CareerFitResult result = scoringService.score(requirements, matched);

        assertThat(result.score()).isEqualTo(50);
        assertThat(result.matchedRequired()).containsExactlyInAnyOrder(git, docker);
        assertThat(result.missingRequired()).containsExactlyInAnyOrder(aws, cicd);
        assertThat(result.matchedPreferred()).containsExactly(linux);
        assertThat(result.missingPreferred()).containsExactlyInAnyOrder(kubernetes, terraform);
        assertThat(result.breakdown().requiredWeightTotal()).isEqualTo(36);
        assertThat(result.breakdown().requiredWeightMatched()).isEqualTo(18);
        assertThat(result.breakdown().preferredWeightTotal()).isEqualTo(12);
        assertThat(result.breakdown().preferredWeightMatched()).isEqualTo(6);
        assertThat(result.breakdown().hasRequirements()).isTrue();
        assertThat(result.explanation()).contains("50/100");
    }

    @Test
    void fullMatchOnAllRequirements_scoresOneHundred() {
        RequirementView a = required("A", 10);
        RequirementView b = preferred("B", 10);
        CareerFitResult result = scoringService.score(List.of(a, b), Set.of(a.skillId(), b.skillId()));
        assertThat(result.score()).isEqualTo(100);
    }

    @Test
    void noMatchesAtAll_scoresZeroButStillHasRequirements() {
        RequirementView a = required("A", 10);
        CareerFitResult result = scoringService.score(List.of(a), Set.of());
        assertThat(result.score()).isEqualTo(0);
        assertThat(result.breakdown().hasRequirements()).isTrue();
        assertThat(result.missingRequired()).containsExactly(a);
    }

    @Test
    void roleWithOnlyRequiredSkills_isNotPenalizedForMissingPreferred() {
        RequirementView a = required("A", 10);
        CareerFitResult result = scoringService.score(List.of(a), Set.of(a.skillId()));
        // No preferred rows at all -> preferredRatio is null -> excluded
        // from the formula entirely, not treated as 0%.
        assertThat(result.score()).isEqualTo(100);
        assertThat(result.breakdown().preferredWeightTotal()).isZero();
    }

    @Test
    void roleWithOnlyPreferredSkills_usesPreferredRatioAlone() {
        RequirementView p = preferred("P", 5);
        CareerFitResult result = scoringService.score(List.of(p), Set.of(p.skillId()));
        assertThat(result.score()).isEqualTo(100);
    }

    @Test
    void roleWithZeroRequirements_scoresZeroAndFlagsHasRequirementsFalse() {
        CareerFitResult result = scoringService.score(List.of(), Set.of());
        assertThat(result.score()).isZero();
        assertThat(result.breakdown().hasRequirements()).isFalse();
        assertThat(result.explanation()).containsIgnoringCase("no recorded skill requirements");
    }

    @Test
    void nullRequirementsAndNullMatchedSkillIds_areHandledSafely() {
        CareerFitResult result = scoringService.score(null, null);
        assertThat(result.score()).isZero();
        assertThat(result.breakdown().hasRequirements()).isFalse();
        assertThat(result.matchedRequired()).isEmpty();
        assertThat(result.missingRequired()).isEmpty();
    }

    @Test
    void scoreIsAlwaysBoundedBetweenZeroAndOneHundred() {
        for (int weight = 1; weight <= 10; weight++) {
            RequirementView r = required("R", weight);
            CareerFitResult full = scoringService.score(List.of(r), Set.of(r.skillId()));
            CareerFitResult none = scoringService.score(List.of(r), Set.of());
            assertThat(full.score()).isBetween(0, 100);
            assertThat(none.score()).isBetween(0, 100);
        }
    }

    @Test
    void identicalInputsAlwaysProduceIdenticalScores_deterministic() {
        RequirementView a = required("A", 7);
        RequirementView b = preferred("B", 4);
        List<RequirementView> requirements = List.of(a, b);
        Set<UUID> matched = Set.of(a.skillId());

        CareerFitResult first = scoringService.score(requirements, matched);
        CareerFitResult second = scoringService.score(requirements, matched);

        assertThat(first.score()).isEqualTo(second.score());
        assertThat(first.breakdown()).isEqualTo(second.breakdown());
        assertThat(first.explanation()).isEqualTo(second.explanation());
    }

    @Test
    void matchedAndMissingListsAlwaysPartitionTheFullRequirementSetWithoutOverlap() {
        RequirementView a = required("A", 5);
        RequirementView b = required("B", 5);
        RequirementView c = preferred("C", 5);
        RequirementView d = preferred("D", 5);
        CareerFitResult result = scoringService.score(List.of(a, b, c, d), Set.of(a.skillId(), c.skillId()));

        // Agreement between the score breakdown and the gap lists: every
        // requirement appears in exactly one of matched/missing for its
        // type, and the breakdown's counts are derived from the very same
        // lists -- there is exactly one computation, so they cannot disagree.
        assertThat(result.matchedRequired()).containsExactly(a);
        assertThat(result.missingRequired()).containsExactly(b);
        assertThat(result.matchedPreferred()).containsExactly(c);
        assertThat(result.missingPreferred()).containsExactly(d);
        assertThat(result.breakdown().requiredWeightMatched()).isEqualTo(5);
        assertThat(result.breakdown().requiredWeightTotal()).isEqualTo(10);
        assertThat(result.breakdown().preferredWeightMatched()).isEqualTo(5);
        assertThat(result.breakdown().preferredWeightTotal()).isEqualTo(10);
    }

    @Test
    void requiredSkillsCarryAtLeastSeventyPercentWeight_evenWithFullPreferredMatch() {
        // All preferred matched, zero required matched -> score must not
        // look like a strong fit (bounded by the 30% preferred share).
        RequirementView requiredReq = required("Required", 10);
        RequirementView preferredReq = preferred("Preferred", 10);
        CareerFitResult result = scoringService.score(List.of(requiredReq, preferredReq), Set.of(preferredReq.skillId()));
        assertThat(result.score()).isEqualTo(30);
    }
}
