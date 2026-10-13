package com.pathos.knowledge;

import java.util.UUID;

/**
 * The result of attempting to map one free-text profile skill string onto
 * a canonical {@link Skill}.
 *
 * <p>{@code matched=false} means the raw text is an unmapped user claim —
 * it is NOT discarded or rewritten anywhere; callers keep showing/using
 * the original {@code rawText} exactly as the user entered it.
 *
 * <p>Extended in V2.2 with {@code status} and {@code reason}: {@code
 * matched()} keeps its original V2.1 meaning ("confidently resolved to
 * exactly one canonical skill"), now {@code false} for both {@link
 * MatchStatus#UNMATCHED} and {@link MatchStatus#AMBIGUOUS} — so existing
 * V2.1 callers that only look at {@code matched()}/{@code skillId()} are
 * unaffected by this change. {@code status} and {@code reason} let V2.2's
 * career-fit engine distinguish the two failure cases and explain why.
 */
public record SkillMatch(String rawText, UUID skillId, String skillName, boolean matched, MatchStatus status, String reason) {

    /** Convenience constructor for a confident match — reason is self-evident, so it's left null. */
    public static SkillMatch matched(String rawText, UUID skillId, String skillName) {
        return new SkillMatch(rawText, skillId, skillName, true, MatchStatus.MATCHED, null);
    }

    public static SkillMatch unmatched(String rawText, String reason) {
        return new SkillMatch(rawText, null, null, false, MatchStatus.UNMATCHED, reason);
    }

    public static SkillMatch ambiguous(String rawText, String reason) {
        return new SkillMatch(rawText, null, null, false, MatchStatus.AMBIGUOUS, reason);
    }
}
