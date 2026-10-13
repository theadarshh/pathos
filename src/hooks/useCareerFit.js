import { useEffect, useState } from 'react';
import { getCareerFit } from '../api/careerFitApi.js';

export const CAREER_FIT_STATUS = {
  IDLE: 'idle', // no roleId resolved yet (e.g. knowledge API hasn't loaded)
  UNAUTHENTICATED: 'unauthenticated', // not signed in -- this is user data, requires a session
  LOADING: 'loading',
  READY: 'ready',
  UNAVAILABLE: 'unavailable', // backend unreachable -- never shown as a fabricated score
  ERROR: 'error',
};

/**
 * Fetches the V2.2 deterministic career-fit analysis for one role,
 * identified by id (resolved by the caller, typically from
 * useCareerKnowledge's `roleIdsByName`). This is purely additive to V1:
 * it never replaces `src/utils/scoring.js`'s offline match score, which
 * every V1 screen keeps computing locally regardless of this hook's
 * state. Callers show this analysis as a clearly separate "backend
 * career-fit analysis" block, only when `status === READY`.
 *
 * Because /api/career-fit is authenticated (unlike the V2.1 knowledge
 * endpoints), an unauthenticated caller gets UNAUTHENTICATED immediately,
 * with no network call -- there is nothing to fetch for a signed-out
 * session, and the V1 "Why this path fits" section already covers that
 * case on its own.
 */
export function useCareerFit(roleId, authed) {
  const [status, setStatus] = useState(CAREER_FIT_STATUS.IDLE);
  const [analysis, setAnalysis] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!authed) {
      setStatus(CAREER_FIT_STATUS.UNAUTHENTICATED);
      setAnalysis(null);
      return undefined;
    }
    if (!roleId) {
      setStatus(CAREER_FIT_STATUS.IDLE);
      setAnalysis(null);
      return undefined;
    }

    let cancelled = false;
    setStatus(CAREER_FIT_STATUS.LOADING);
    setError(null);

    getCareerFit(roleId)
      .then((result) => {
        if (cancelled) return;
        setAnalysis(result);
        setStatus(CAREER_FIT_STATUS.READY);
      })
      .catch((err) => {
        if (cancelled) return;
        // Never show a fabricated backend score on failure -- analysis
        // stays null and the caller falls back to the V1-only view.
        setAnalysis(null);
        if (err.offline) {
          setStatus(CAREER_FIT_STATUS.UNAVAILABLE);
        } else if (err.status === 401) {
          setStatus(CAREER_FIT_STATUS.UNAUTHENTICATED);
        } else {
          setError(err.message || 'Could not load career-fit analysis.');
          setStatus(CAREER_FIT_STATUS.ERROR);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [roleId, authed]);

  return { status, analysis, error };
}
