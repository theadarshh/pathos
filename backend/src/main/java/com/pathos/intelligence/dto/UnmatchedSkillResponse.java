package com.pathos.intelligence.dto;

import com.pathos.knowledge.SkillMatch;

/**
 * A profile skill entry that did not resolve to exactly one canonical
 * skill — either {@code UNMATCHED} (no canonical skill matched) or {@code
 * AMBIGUOUS} (more than one did). {@code rawText} preserves exactly what
 * the user entered; {@code reason} explains why it didn't resolve.
 */
public record UnmatchedSkillResponse(String rawText, String status, String reason) {

    public static UnmatchedSkillResponse from(SkillMatch match) {
        return new UnmatchedSkillResponse(match.rawText(), match.status().name(), match.reason());
    }
}
