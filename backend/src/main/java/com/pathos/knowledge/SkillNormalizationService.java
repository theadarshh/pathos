package com.pathos.knowledge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The V2.0 -&gt; V2.1 profile-skill migration strategy, in code — extended
 * in V2.2 to additionally report ambiguous mappings and blank entries, for
 * {@code CareerFitAnalysisService} to consume. This remains the single
 * place skill-matching logic lives; V2.2's intelligence layer calls this
 * service rather than re-implementing any part of the lookup.
 *
 * <p>V2.0's {@code Profile.skills} is (and remains, in V2.1/V2.2) a
 * free-text {@code List<String>} column — see {@code
 * com.pathos.profile.Profile} and {@code SkillListConverter}, both
 * untouched by this service. This service does NOT rewrite that column,
 * drop it, or migrate any existing row. Instead it provides a read-only,
 * additive lookup: given the raw strings a profile already has, which
 * ones match a canonical {@link Skill} (by exact name or alias,
 * case/whitespace-insensitive) and which remain unmapped or ambiguous
 * user claims.
 *
 * <p>This is deliberately conservative: no fuzzy matching, no guessed
 * mappings for ambiguous terms (e.g. "Java" vs "JavaScript" are never
 * cross-matched). An unmapped skill is not an error — it is preserved
 * exactly as entered; nothing about a user's existing profile data is
 * ever destroyed or silently rewritten by calling this service.
 *
 * <p>The actual switch of Profile persistence to canonical skill ids
 * remains deferred — see V2.1 KNOWLEDGE_MODEL.md "Migration strategy" and
 * V2.2 DETERMINISTIC-ENGINE.md "Persistence and migration". V2.2 reads
 * {@code Profile.skills} at request time and never persists a canonical
 * mapping.
 */
@Service
public class SkillNormalizationService {

    private final SkillRepository skillRepository;

    public SkillNormalizationService(SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    @Transactional(readOnly = true)
    public List<SkillMatch> normalize(List<String> rawSkills) {
        if (rawSkills == null || rawSkills.isEmpty()) {
            return List.of();
        }
        NormalizedLookup lookup = buildNormalizedLookup();
        return rawSkills.stream().map(raw -> matchOne(raw, lookup)).toList();
    }

    /**
     * Maps a normalized key to every distinct {@link Skill} whose
     * canonical name or an alias normalizes to it. Almost always a single
     * entry; more than one means an alias collision (see {@link
     * #matchOne}), which seed data (V4-V7) does not currently produce but
     * the lookup is built to detect regardless, rather than assuming it
     * never happens.
     */
    private NormalizedLookup buildNormalizedLookup() {
        Map<String, List<Skill>> lookup = new HashMap<>();
        for (Skill skill : skillRepository.findByActiveTrue()) {
            addCandidate(lookup, skill.getCanonicalName(), skill);
            for (String alias : skill.getAliases()) {
                addCandidate(lookup, Skill.normalize(alias), skill);
            }
        }
        return new NormalizedLookup(lookup);
    }

    private void addCandidate(Map<String, List<Skill>> lookup, String normalizedKey, Skill skill) {
        List<Skill> candidates = lookup.computeIfAbsent(normalizedKey, k -> new ArrayList<>());
        // A skill might register the same normalized key twice (e.g. its
        // canonical name coincides with one of its own aliases) -- that is
        // not an ambiguity, so de-dupe by id before treating this as a
        // collision between two *distinct* skills.
        boolean alreadyPresent = candidates.stream().anyMatch(existing -> existing.getId().equals(skill.getId()));
        if (!alreadyPresent) {
            candidates.add(skill);
        }
    }

    private SkillMatch matchOne(String raw, NormalizedLookup lookup) {
        if (raw == null || raw.trim().isEmpty()) {
            return SkillMatch.unmatched(raw, "blank skill entry");
        }
        String normalized = Skill.normalize(raw);
        List<Skill> candidates = lookup.candidatesFor(normalized);
        if (candidates.isEmpty()) {
            return SkillMatch.unmatched(raw, "no canonical skill matched this text");
        }
        if (candidates.size() > 1) {
            return SkillMatch.ambiguous(raw, "this text matches more than one canonical skill");
        }
        Skill matched = candidates.get(0);
        return SkillMatch.matched(raw, matched.getId(), matched.getName());
    }

    /** Small wrapper so the ambiguity-detecting map shape stays private to this class. */
    private record NormalizedLookup(Map<String, List<Skill>> byNormalizedKey) {
        List<Skill> candidatesFor(String normalizedKey) {
            return byNormalizedKey.getOrDefault(normalizedKey, List.of());
        }
    }
}
