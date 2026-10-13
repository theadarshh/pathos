// V2.2 frontend tests, in the same style as logic.test.mjs (plain Node,
// no test framework/browser DOM is installed in this project -- see
// package.json). These exercise src/api/careerFitApi.js and client.js's
// error classification directly: success, non-2xx failure, and the
// offline (network-unreachable) case, which is exactly what
// src/hooks/useCareerFit.js branches on. The hook itself composes React
// state around this same classification (LOADING -> READY/ERROR/
// UNAVAILABLE/UNAUTHENTICATED); it is not re-tested here with a renderer
// because this project has no React component-test harness (V1 never
// added one either -- see logic.test.mjs, which is pure-logic-only).
// client.js's getToken/setToken use localStorage, which only exists in a
// browser (Vite dev/build and the real app always have it). Plain `node`
// has no localStorage global at all, so without a shim, setToken() would
// silently no-op (caught by client.js's own try/catch) and this test
// couldn't tell "token attached" from "localStorage unavailable" -- a
// minimal in-memory polyfill here (before importing client.js) is purely
// test-harness setup, matching how a browser actually behaves.
globalThis.localStorage = (() => {
  let store = {};
  return {
    getItem: (k) => (k in store ? store[k] : null),
    setItem: (k, v) => { store[k] = String(v); },
    removeItem: (k) => { delete store[k]; },
  };
})();

import { getCareerFit } from './src/api/careerFitApi.js';
import { setToken, clearToken, ApiClientError } from './src/api/client.js';

let pass = 0, fail = 0;
function check(label, cond) {
  if (cond) { pass++; } else { fail++; console.log('FAIL:', label); }
}

function mockFetchOnce(impl) {
  globalThis.fetch = impl;
}

const ROLE_ID = '3fa85f64-5717-4562-b3fc-2c963f66afa6';

// --- Success: a 200 response is returned as-is, bearer token attached ---
await (async () => {
  setToken('fake-jwt-token');
  let capturedHeaders = null;
  mockFetchOnce(async (url, options) => {
    capturedHeaders = options.headers;
    return {
      status: 200,
      ok: true,
      text: async () => JSON.stringify({
        roleId: ROLE_ID,
        roleName: 'DevOps Engineer',
        score: 50,
        matchedRequired: [],
        missingRequired: [],
        matchedPreferred: [],
        missingPreferred: [],
        unmatchedProfileSkills: [],
        breakdown: { requiredWeightTotal: 36, requiredWeightMatched: 18, preferredWeightTotal: 12, preferredWeightMatched: 6, hasRequirements: true },
        explanation: 'Career-fit score: 50/100.',
      }),
    };
  });

  const result = await getCareerFit(ROLE_ID);
  check('getCareerFit resolves with the parsed body', result.score === 50 && result.roleName === 'DevOps Engineer');
  check('getCareerFit attaches the bearer token (authenticated endpoint)', capturedHeaders.Authorization === 'Bearer fake-jwt-token');
  clearToken();
})();

// --- Unauthenticated: a 401 is surfaced as a distinguishable ApiClientError ---
await (async () => {
  mockFetchOnce(async () => ({
    status: 401,
    ok: false,
    text: async () => JSON.stringify({ code: 'UNAUTHENTICATED', message: 'Authentication required' }),
  }));

  try {
    await getCareerFit(ROLE_ID);
    check('401 response rejects the promise', false);
  } catch (err) {
    check('401 response throws ApiClientError', err instanceof ApiClientError);
    check('401 response carries status 401', err.status === 401);
    check('401 response is not flagged offline', err.offline !== true);
  }
})();

// --- Nonexistent role: a 404 is surfaced with its code intact ---
await (async () => {
  mockFetchOnce(async () => ({
    status: 404,
    ok: false,
    text: async () => JSON.stringify({ code: 'CAREER_ROLE_NOT_FOUND', message: 'No career role found with this id.' }),
  }));

  try {
    await getCareerFit(ROLE_ID);
    check('404 response rejects the promise', false);
  } catch (err) {
    check('404 response preserves the backend error code', err.code === 'CAREER_ROLE_NOT_FOUND');
  }
})();

// --- Offline: a network failure (fetch throws) is classified as offline, not a generic error ---
await (async () => {
  mockFetchOnce(async () => {
    throw new TypeError('fetch failed');
  });

  try {
    await getCareerFit(ROLE_ID);
    check('network failure rejects the promise', false);
  } catch (err) {
    check('network failure is classified offline (never a fabricated score)', err.offline === true);
  }
})();

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail > 0 ? 1 : 0);
