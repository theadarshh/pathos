package com.pathos.intelligence;

import com.pathos.intelligence.dto.CareerFitAnalysisResponse;
import com.pathos.intelligence.dto.RequirementOutcomeResponse;
import com.pathos.intelligence.dto.ScoreBreakdownResponse;
import com.pathos.intelligence.dto.UnmatchedSkillResponse;
import com.pathos.knowledge.CareerRole;
import com.pathos.knowledge.CareerRoleRepository;
import com.pathos.knowledge.MatchStatus;
import com.pathos.knowledge.RoleRequirement;
import com.pathos.knowledge.RoleRequirementRepository;
import com.pathos.knowledge.SkillMatch;
import com.pathos.knowledge.SkillNormalizationService;
import com.pathos.profile.Profile;
import com.pathos.profile.ProfileRepository;
import com.pathos.shared.ApiException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates one career-fit analysis request: loads the caller's own
 * {@link Profile} and the target {@link CareerRole}, matches the
 * profile's free-text skills against canonical skills via {@link
 * SkillNormalizationService}, resolves the role's {@link RoleRequirement}
 * rows into plain {@link RequirementView}s, and delegates the actual
 * comparison to the pure {@link CareerFitScoringService} — this class
 * does no scoring math itself, so the score/gap/explanation can never
 * contradict what the scoring service computed.
 *
 * <p>This is the only layer that touches JPA/the database for V2.2; the
 * controller calls only this service, and the scoring service never sees
 * an entity. See backend/docs/V2.2-DETERMINISTIC-ENGINE.md for the full
 * contract.
 */
@Service
@Transactional(readOnly = true)
public class CareerFitAnalysisService {

    private final ProfileRepository profileRepository;
    private final CareerRoleRepository careerRoleRepository;
    private final RoleRequirementRepository roleRequirementRepository;
    private final SkillNormalizationService skillNormalizationService;
    private final CareerFitScoringService careerFitScoringService;

    public CareerFitAnalysisService(
        ProfileRepository profileRepository,
        CareerRoleRepository careerRoleRepository,
        RoleRequirementRepository roleRequirementRepository,
        SkillNormalizationService skillNormalizationService,
        CareerFitScoringService careerFitScoringService
    ) {
        this.profileRepository = profileRepository;
        this.careerRoleRepository = careerRoleRepository;
        this.roleRequirementRepository = roleRequirementRepository;
        this.skillNormalizationService = skillNormalizationService;
        this.careerFitScoringService = careerFitScoringService;
    }

    /**
     * @param userId the caller's own id — MUST come from the verified JWT
     *               subject only (see {@code CareerFitController}), never a
     *               client-supplied parameter.
     * @param roleId the target career role.
     */
    public CareerFitAnalysisResponse analyze(UUID userId, UUID roleId) {
        CareerRole role = careerRoleRepository.findById(roleId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CAREER_ROLE_NOT_FOUND", "No career role found with this id."));

        // Looked up strictly by the authenticated user's own id -- never by
        // a client-supplied profile id -- same pattern as ProfileService.
        Profile profile = profileRepository.findByUserId(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "No profile found for this account."));

        List<SkillMatch> skillMatches = skillNormalizationService.normalize(profile.getSkills());

        // Dedup for scoring only -- a skill entered multiple ways/times
        // counts once toward a requirement. LinkedHashSet keeps this
        // deterministic for callers that might iterate it.
        Set<UUID> matchedSkillIds = new LinkedHashSet<>();
        for (SkillMatch match : skillMatches) {
            if (match.status() == MatchStatus.MATCHED) {
                matchedSkillIds.add(match.skillId());
            }
        }

        List<RequirementView> requirements = roleRequirementRepository.findByRoleId(roleId).stream()
            .map(this::toRequirementView)
            .toList();

        CareerFitResult result = careerFitScoringService.score(requirements, matchedSkillIds);

        List<UnmatchedSkillResponse> unmatched = skillMatches.stream()
            .filter(match -> match.status() != MatchStatus.MATCHED)
            .map(UnmatchedSkillResponse::from)
            .toList();

        return new CareerFitAnalysisResponse(
            role.getId(),
            role.getName(),
            result.score(),
            toOutcomeList(result.matchedRequired()),
            toOutcomeList(result.missingRequired()),
            toOutcomeList(result.matchedPreferred()),
            toOutcomeList(result.missingPreferred()),
            unmatched,
            ScoreBreakdownResponse.from(result.breakdown()),
            result.explanation()
        );
    }

    private RequirementView toRequirementView(RoleRequirement requirement) {
        return new RequirementView(
            requirement.getSkill().getId(),
            requirement.getSkill().getName(),
            requirement.getRequirementType(),
            requirement.getWeight()
        );
    }

    private List<RequirementOutcomeResponse> toOutcomeList(List<RequirementView> views) {
        return views.stream().map(RequirementOutcomeResponse::from).toList();
    }
}
