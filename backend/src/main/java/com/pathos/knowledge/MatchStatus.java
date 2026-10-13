package com.pathos.knowledge;

/**
 * The outcome of attempting to map one free-text profile skill string onto
 * a canonical {@link Skill}. Introduced in V2.2 alongside {@link SkillMatch}
 * so callers can distinguish "no canonical skill matched this text" from
 * "this text matches more than one canonical skill" — both are reported,
 * never silently resolved by guessing.
 */
public enum MatchStatus {
    /** Resolved to exactly one canonical skill. */
    MATCHED,
    /** No canonical skill (by name or alias) matched this text. */
    UNMATCHED,
    /** More than one distinct canonical skill claims this normalized text. */
    AMBIGUOUS
}
