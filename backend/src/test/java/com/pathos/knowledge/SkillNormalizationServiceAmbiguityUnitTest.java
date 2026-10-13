package com.pathos.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Plain JUnit + Mockito unit test -- no Spring context, no database. The
 * current seed data (V4-V7) has no alias collisions (see
 * backend/docs/V2.2-DETERMINISTIC-ENGINE.md, "Skill matching and
 * normalization"), so ambiguity detection can't be exercised against
 * real seeded data; this test builds two in-memory {@link Skill}
 * instances that deliberately collide on a normalized alias to prove the
 * {@link MatchStatus#AMBIGUOUS} path actually fires rather than silently
 * picking whichever skill happened to be found first.
 */
class SkillNormalizationServiceAmbiguityUnitTest {

    @Test
    void twoDistinctSkillsSharingAnAlias_areReportedAmbiguousNotGuessed() throws Exception {
        Skill skillA = newSkill("Skill A", List.of("shared-alias"));
        Skill skillB = newSkill("Skill B", List.of("shared-alias"));

        SkillRepository repository = mock(SkillRepository.class);
        when(repository.findByActiveTrue()).thenReturn(List.of(skillA, skillB));

        SkillNormalizationService service = new SkillNormalizationService(repository);
        List<SkillMatch> matches = service.normalize(List.of("shared-alias"));

        assertThat(matches).hasSize(1);
        SkillMatch match = matches.get(0);
        assertThat(match.status()).isEqualTo(MatchStatus.AMBIGUOUS);
        assertThat(match.matched()).isFalse();
        assertThat(match.skillId()).isNull();
        assertThat(match.reason()).containsIgnoringCase("more than one");
    }

    @Test
    void aSkillWhoseCanonicalNameEqualsItsOwnAlias_isNotTreatedAsAmbiguous() throws Exception {
        // Guards against a false-positive ambiguity: the same skill
        // registering the same normalized key twice (once via its
        // canonical name, once via a redundant alias) is not a collision
        // between two *distinct* skills.
        Skill skill = newSkill("Docker", List.of("Docker", "docker"));

        SkillRepository repository = mock(SkillRepository.class);
        when(repository.findByActiveTrue()).thenReturn(List.of(skill));

        SkillNormalizationService service = new SkillNormalizationService(repository);
        List<SkillMatch> matches = service.normalize(List.of("Docker"));

        assertThat(matches.get(0).status()).isEqualTo(MatchStatus.MATCHED);
    }

    /** Builds an in-memory Skill with a real (random) id, bypassing JPA's @GeneratedValue. */
    private static Skill newSkill(String name, List<String> aliases) throws Exception {
        Skill skill = new Skill(name, null, "test skill");
        skill.setAliases(aliases);
        Field idField = Skill.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(skill, UUID.randomUUID());
        return skill;
    }
}
