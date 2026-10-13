package com.pathos.intelligence;

import com.pathos.intelligence.dto.CareerFitAnalysisResponse;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/career-fit/{roleId}} — deterministic career-fit
 * analysis for the authenticated caller against one target role.
 *
 * <p>Unlike V2.1's knowledge endpoints, this is NOT public: it computes
 * something about *this specific user's* profile, so it is user data and
 * requires a JWT, exactly like {@code /api/profile} (see {@code
 * SecurityConfig} — this path is deliberately not added to the
 * {@code permitAll} list). The user comes only from {@link
 * Authentication#getName()} (the verified JWT subject) — there is no
 * endpoint shape that accepts a client-supplied user id, so one user can
 * never request another user's analysis.
 *
 * <p>No write endpoint exists here — career-fit analysis is always
 * computed on demand from {@code Profile.skills} and the V2.1 knowledge
 * tables, never stored (see backend/docs/V2.2-DETERMINISTIC-ENGINE.md).
 *
 * <h3>Example</h3>
 * <pre>
 * GET /api/career-fit/3fa85f64-5717-4562-b3fc-2c963f66afa6
 * Authorization: Bearer &lt;jwt&gt;
 *
 * 200 OK
 * {
 *   "roleId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
 *   "roleName": "DevOps Engineer",
 *   "score": 50,
 *   "matchedRequired": [{"skillId": "...", "skillName": "Git", "requirementType": "REQUIRED", "weight": 9}, ...],
 *   "missingRequired": [{"skillId": "...", "skillName": "AWS", "requirementType": "REQUIRED", "weight": 9}, ...],
 *   "matchedPreferred": [{"skillId": "...", "skillName": "Linux", "requirementType": "PREFERRED", "weight": 6}],
 *   "missingPreferred": [{"skillId": "...", "skillName": "Kubernetes", "requirementType": "PREFERRED", "weight": 3}, ...],
 *   "unmatchedProfileSkills": [],
 *   "breakdown": {
 *     "requiredWeightTotal": 36, "requiredWeightMatched": 18,
 *     "preferredWeightTotal": 12, "preferredWeightMatched": 6,
 *     "hasRequirements": true
 *   },
 *   "explanation": "Career-fit score: 50/100. Matched 2 of 4 required skills (50% of required weight); matched 1 of 3 preferred skills (50% of preferred weight). Required skills carry at least 70% of the score, so closing required gaps matters most."
 * }
 *
 * 404 CAREER_ROLE_NOT_FOUND  -- unknown roleId
 * 400 VALIDATION_FAILED      -- malformed (non-UUID) roleId
 * 401 UNAUTHENTICATED        -- missing/invalid/expired JWT
 * </pre>
 */
@RestController
@RequestMapping("/api/career-fit")
public class CareerFitController {

    private final CareerFitAnalysisService careerFitAnalysisService;

    public CareerFitController(CareerFitAnalysisService careerFitAnalysisService) {
        this.careerFitAnalysisService = careerFitAnalysisService;
    }

    @GetMapping("/{roleId}")
    public ResponseEntity<CareerFitAnalysisResponse> analyze(Authentication authentication, @PathVariable UUID roleId) {
        UUID userId = currentUserId(authentication);
        return ResponseEntity.ok(careerFitAnalysisService.analyze(userId, roleId));
    }

    /**
     * The authenticated user's id comes ONLY from the verified JWT subject
     * (set as the Authentication's name by JwtAuthenticationFilter) —
     * never from a path variable, query parameter, or request body, same
     * discipline as {@code ProfileController}.
     */
    private UUID currentUserId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
