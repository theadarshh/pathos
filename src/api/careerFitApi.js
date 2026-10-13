// V2.2 — deterministic career-fit analysis. This endpoint is
// AUTHENTICATED (unlike knowledgeApi.js's public reference-data calls):
// it computes something about *this specific signed-in user's* profile,
// so client.js attaches the bearer token the normal way (auth defaults
// to true). A caller with no token, or an expired one, gets a rejected
// promise just like profileApi.js -- there is no silent-success path.
import { request } from './client.js';

/**
 * @param {string} roleId the target CareerRole's id (a UUID)
 * @returns {Promise<{
 *   roleId: string, roleName: string, score: number,
 *   matchedRequired: Array, missingRequired: Array,
 *   matchedPreferred: Array, missingPreferred: Array,
 *   unmatchedProfileSkills: Array,
 *   breakdown: object, explanation: string
 * }>}
 */
export function getCareerFit(roleId) {
  return request(`/api/career-fit/${roleId}`, { method: 'GET' });
}
