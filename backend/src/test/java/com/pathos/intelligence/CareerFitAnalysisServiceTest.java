package com.pathos.intelligence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pathos.intelligence.dto.CareerFitAnalysisResponse;
import com.pathos.knowledge.CareerRole;
import com.pathos.knowledge.CareerRoleRepository;
import com.pathos.knowledge.RequirementType;
import com.pathos.knowledge.RoleRequirement;
import com.pathos.knowledge.RoleRequirementRepository;
import com.pathos.knowledge.Skill;
import com.pathos.knowledge.SkillMatch;
import com.pathos.knowledge.SkillNormalizationService;
import com.pathos.profile.Profile;
import com.pathos.profile.ProfileRepository;
import com.pathos.shared.ApiException;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the orchestrator -- repositories and {@link
 * SkillNormalizationService} are mocked (Mockito, no Spring context, no
 * database); only the real {@link CareerFitScoringService} is used, so
 * these tests also double as a check that the orchestrator wires its
 * inputs to the scoring service correctly.
 */
class CareerFitAnalysisServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID ROLE_ID = UUID.randomUUID();

    @Test
    void successfulAnalysis_combinesProfileAndRoleIntoAConsistentResult() throws Exception {
        Skill git = skill("Git");
        Skill docker = skill("Docker");
        CareerRole role = role(ROLE_ID, "DevOps Engineer");

        ProfileRepository profileRepository = mock(ProfileRepository.class);
        Profile profile = new Profile(USER_ID);
        profile.setSkills(List.of("Git", "docker", "Underwater Basket Weaving"));
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));

        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        RoleRequirementRepository roleRequirementRepository = mock(RoleRequirementRepository.class);
        when(roleRequirementRepository.findByRoleId(ROLE_ID)).thenReturn(List.of(
            new RoleRequirement(role, git, RequirementType.REQUIRED, 9),
            new RoleRequirement(role, docker, RequirementType.REQUIRED, 9)
        ));

        SkillNormalizationService skillNormalizationService = mock(SkillNormalizationService.class);
        when(skillNormalizationService.normalize(profile.getSkills())).thenReturn(List.of(
            SkillMatch.matched("Git", git.getId(), "Git"),
            SkillMatch.matched("docker", docker.getId(), "Docker"),
            SkillMatch.unmatched("Underwater Basket Weaving", "no canonical skill matched this text")
        ));

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, roleRequirementRepository,
            skillNormalizationService, new CareerFitScoringService()
        );

        CareerFitAnalysisResponse response = service.analyze(USER_ID, ROLE_ID);

        assertThat(response.score()).isEqualTo(100);
        assertThat(response.roleName()).isEqualTo("DevOps Engineer");
        assertThat(response.matchedRequired()).hasSize(2);
        assertThat(response.missingRequired()).isEmpty();
        assertThat(response.unmatchedProfileSkills()).hasSize(1);
        assertThat(response.unmatchedProfileSkills().get(0).rawText()).isEqualTo("Underwater Basket Weaving");
        assertThat(response.unmatchedProfileSkills().get(0).status()).isEqualTo("UNMATCHED");

        // Profile data was read, never mutated -- no save/update call exists on this path.
        verify(profileRepository).findByUserId(USER_ID);
    }

    @Test
    void unknownRole_throws404CareerRoleNotFound() {
        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.empty());

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            mock(ProfileRepository.class), careerRoleRepository, mock(RoleRequirementRepository.class),
            mock(SkillNormalizationService.class), new CareerFitScoringService()
        );

        assertThatThrownBy(() -> service.analyze(USER_ID, ROLE_ID))
            .isInstanceOf(ApiException.class)
            .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("CAREER_ROLE_NOT_FOUND"));
    }

    @Test
    void userWithNoProfileYet_throws404ProfileNotFound() throws Exception {
        CareerRole role = role(ROLE_ID, "DevOps Engineer");
        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        ProfileRepository profileRepository = mock(ProfileRepository.class);
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, mock(RoleRequirementRepository.class),
            mock(SkillNormalizationService.class), new CareerFitScoringService()
        );

        assertThatThrownBy(() -> service.analyze(USER_ID, ROLE_ID))
            .isInstanceOf(ApiException.class)
            .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("PROFILE_NOT_FOUND"));
    }

    @Test
    void roleWithNoRequirementsYet_returnsZeroScoreWithHasRequirementsFalse() throws Exception {
        CareerRole role = role(ROLE_ID, "Brand New Role");
        ProfileRepository profileRepository = mock(ProfileRepository.class);
        Profile profile = new Profile(USER_ID);
        profile.setSkills(List.of());
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));

        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        RoleRequirementRepository roleRequirementRepository = mock(RoleRequirementRepository.class);
        when(roleRequirementRepository.findByRoleId(ROLE_ID)).thenReturn(List.of());

        SkillNormalizationService skillNormalizationService = mock(SkillNormalizationService.class);
        when(skillNormalizationService.normalize(any())).thenReturn(List.of());

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, roleRequirementRepository,
            skillNormalizationService, new CareerFitScoringService()
        );

        CareerFitAnalysisResponse response = service.analyze(USER_ID, ROLE_ID);

        assertThat(response.score()).isZero();
        assertThat(response.breakdown().hasRequirements()).isFalse();
    }

    @Test
    void emptyProfileSkills_matchNothingAndScoreLow_notAnError() throws Exception {
        Skill git = skill("Git");
        CareerRole role = role(ROLE_ID, "DevOps Engineer");

        ProfileRepository profileRepository = mock(ProfileRepository.class);
        Profile profile = new Profile(USER_ID);
        profile.setSkills(List.of());
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));

        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        RoleRequirementRepository roleRequirementRepository = mock(RoleRequirementRepository.class);
        when(roleRequirementRepository.findByRoleId(ROLE_ID)).thenReturn(List.of(
            new RoleRequirement(role, git, RequirementType.REQUIRED, 9)
        ));

        SkillNormalizationService skillNormalizationService = mock(SkillNormalizationService.class);
        when(skillNormalizationService.normalize(List.of())).thenReturn(List.of());

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, roleRequirementRepository,
            skillNormalizationService, new CareerFitScoringService()
        );

        CareerFitAnalysisResponse response = service.analyze(USER_ID, ROLE_ID);

        assertThat(response.score()).isZero();
        assertThat(response.missingRequired()).hasSize(1);
    }

    @Test
    void repeatedCallsWithIdenticalInputs_produceIdenticalResults_deterministic() throws Exception {
        Skill git = skill("Git");
        CareerRole role = role(ROLE_ID, "DevOps Engineer");

        ProfileRepository profileRepository = mock(ProfileRepository.class);
        Profile profile = new Profile(USER_ID);
        profile.setSkills(List.of("Git"));
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));

        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        RoleRequirementRepository roleRequirementRepository = mock(RoleRequirementRepository.class);
        when(roleRequirementRepository.findByRoleId(ROLE_ID)).thenReturn(List.of(
            new RoleRequirement(role, git, RequirementType.REQUIRED, 9)
        ));

        SkillNormalizationService skillNormalizationService = mock(SkillNormalizationService.class);
        when(skillNormalizationService.normalize(List.of("Git"))).thenReturn(List.of(
            SkillMatch.matched("Git", git.getId(), "Git")
        ));

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, roleRequirementRepository,
            skillNormalizationService, new CareerFitScoringService()
        );

        CareerFitAnalysisResponse first = service.analyze(USER_ID, ROLE_ID);
        CareerFitAnalysisResponse second = service.analyze(USER_ID, ROLE_ID);

        assertThat(first).isEqualTo(second);
    }

    @Test
    void duplicateMatchedSkillEntries_countOnceTowardTheRequirement() throws Exception {
        // A user who typed "Docker" and "docker" both matching the same
        // canonical skill must not double-count toward the requirement's
        // weight (scoring works on a Set<UUID>, not a raw match count).
        Skill docker = skill("Docker");
        CareerRole role = role(ROLE_ID, "DevOps Engineer");

        ProfileRepository profileRepository = mock(ProfileRepository.class);
        Profile profile = new Profile(USER_ID);
        profile.setSkills(List.of("Docker", "docker"));
        when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));

        CareerRoleRepository careerRoleRepository = mock(CareerRoleRepository.class);
        when(careerRoleRepository.findById(ROLE_ID)).thenReturn(Optional.of(role));

        RoleRequirementRepository roleRequirementRepository = mock(RoleRequirementRepository.class);
        when(roleRequirementRepository.findByRoleId(ROLE_ID)).thenReturn(List.of(
            new RoleRequirement(role, docker, RequirementType.REQUIRED, 9)
        ));

        SkillNormalizationService skillNormalizationService = mock(SkillNormalizationService.class);
        when(skillNormalizationService.normalize(List.of("Docker", "docker"))).thenReturn(List.of(
            SkillMatch.matched("Docker", docker.getId(), "Docker"),
            SkillMatch.matched("docker", docker.getId(), "Docker")
        ));

        CareerFitAnalysisService service = new CareerFitAnalysisService(
            profileRepository, careerRoleRepository, roleRequirementRepository,
            skillNormalizationService, new CareerFitScoringService()
        );

        CareerFitAnalysisResponse response = service.analyze(USER_ID, ROLE_ID);

        assertThat(response.score()).isEqualTo(100);
        assertThat(response.breakdown().requiredWeightMatched()).isEqualTo(9);
    }

    private static Skill skill(String name) throws Exception {
        Skill skill = new Skill(name, null, "test skill");
        Field idField = Skill.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(skill, UUID.randomUUID());
        return skill;
    }

    private static CareerRole role(UUID id, String name) throws Exception {
        CareerRole role = new CareerRole(name, "test role", "Test");
        Field idField = CareerRole.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(role, id);
        return role;
    }
}
