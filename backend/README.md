# PathOS backend (V2.0 Foundation + V2.1 Career Knowledge + V2.2 Deterministic Engine)

A Spring Boot **modular monolith** — not microservices — organized by
Java package (`auth`, `profile`, `user`, `knowledge`, `intelligence`,
`shared`, `config`), all in one deployable.

- **V2.0 Foundation**: user accounts, JWT authentication, profile storage.
- **V2.1 Career Knowledge**: persistent skills/categories/career
  roles/requirements/skill-graph/transitions/learning-resources, replacing
  V1's hardcoded JS data maps. See
  [`docs/V2.1-KNOWLEDGE-MODEL.md`](docs/V2.1-KNOWLEDGE-MODEL.md) for the
  full domain model, migrations, API table, and migration strategy.
  V2.1 is knowledge only — no scoring/matching/AI behavior.
- **V2.2 Deterministic Career Intelligence Engine**: one authenticated
  endpoint (`GET /api/career-fit/{roleId}`) that computes a 0–100
  career-fit score, matched/missing required and preferred skills, and a
  deterministic explanation — all derived from persisted `RoleRequirement`
  weights and canonical skill matching, never from an LLM. See
  [`docs/V2.2-DETERMINISTIC-ENGINE.md`](docs/V2.2-DETERMINISTIC-ENGINE.md)
  for the full scoring formula, worked example, and contract. No LLM
  conversation, dynamic roadmap, or agent behavior yet — those are V2.3+.

## Stack

Java 21, Spring Boot 3.3.4 (Web, Data JPA, Security, Validation),
PostgreSQL 16, Flyway, JWT via `io.jsonwebtoken` (JJWT) — isolated behind
a `TokenService` interface so the concrete JWT implementation can later be
swapped for sessions or OAuth without touching `AuthService` or
`ProfileService`.

## Domain scope

**V2.0**: `User` (email, BCrypt password hash) and `Profile` (`role`,
`experience`, `skills`, `goal`, `complete` — the same fields V1's profile
object had). `Profile.skills` is still a JSON-text column via
`SkillListConverter` — **unchanged by V2.1**. The normalized skill-graph
model now exists (V2.1, see below) but `Profile` itself hasn't switched
to it yet; see `docs/V2.1-KNOWLEDGE-MODEL.md`'s migration-strategy
section for why and when.

**V2.1**: `SkillCategory`, `Skill`, `CareerRole`, `RoleRequirement`,
`SkillRelationship`, `CareerTransition`, `LearningResource` — all in
`com.pathos.knowledge`. Read-only reference data, seeded via Flyway only.

**V2.2**: `com.pathos.intelligence` — `CareerFitScoringService` (a plain,
Spring-free class that is the entire deterministic formula),
`CareerFitAnalysisService` (the `@Service` orchestrator: loads the
caller's `Profile` and the target `CareerRole`/`RoleRequirement`s, calls
the V2.1 `SkillNormalizationService`, then the scoring service),
`CareerFitController`. No new tables and no entities — it computes from
`Profile.skills` (V2.0) and the V2.1 knowledge tables at request time and
persists nothing. `SkillMatch` (V2.1) gained `status`
(`MATCHED`/`UNMATCHED`/`AMBIGUOUS`) and `reason` fields; `matched()` keeps
its original meaning, so V2.1 callers are unaffected.

## API

| Method | Path                | Auth | Notes |
|--------|---------------------|------|-------|
| POST   | `/api/auth/register`| no   | 201, returns `{ token, userId, email }` |
| POST   | `/api/auth/login`    | no   | 200, returns `{ token, userId, email }` |
| GET    | `/api/profile`       | yes  | returns the caller's own profile |
| PUT    | `/api/profile`       | yes  | updates the caller's own profile |
| GET    | `/api/skill-categories` | no | all skill categories |
| GET    | `/api/skills`         | no   | all active skills |
| GET    | `/api/skills/{id}`    | no   | one skill, 404 `SKILL_NOT_FOUND` if unknown |
| GET    | `/api/career-paths`   | no   | all active career roles |
| GET    | `/api/career-paths/{id}` | no | one role, 404 `CAREER_ROLE_NOT_FOUND` if unknown |
| GET    | `/api/career-paths/{id}/requirements` | no | that role's required/preferred skills |
| GET    | `/api/career-fit/{roleId}` | yes | deterministic career-fit analysis for the caller's own profile against that role; 404 `CAREER_ROLE_NOT_FOUND` if unknown |

The V2.1 knowledge endpoints are public by design (no user data, see
`docs/V2.1-KNOWLEDGE-MODEL.md`) — everything else keeps requiring a JWT.
**`/api/career-fit` is deliberately NOT in that public list** — it computes
something about *this specific user's* profile, so it carries the same
trust model as `/api/profile`. Profile and career-fit endpoints take the
user id **only** from the verified JWT subject (`SecurityContext` /
`Authentication.getName()`) — there is no endpoint shape that accepts a
client-supplied user/profile id. Errors are a uniform JSON shape
(`timestamp`, `status`, `code`, `message`, `details`); unhandled
exceptions are logged server-side and never leak a stack trace to the
client.

## Local setup

### 1. PostgreSQL

```bash
sudo service postgresql start   # or your platform's equivalent
sudo -u postgres psql -c "CREATE ROLE pathos WITH LOGIN PASSWORD 'change-me-locally';"
sudo -u postgres psql -c "CREATE DATABASE pathos OWNER pathos;"
sudo -u postgres psql -c "CREATE DATABASE pathos_test OWNER pathos;"   # used by the integration tests
```

### 2. Environment variables

Copy `../.env.example` to `.env` (or export the variables some other way)
and fill in real local values — **never commit a real secret or
password**. Required variables:

| Variable | Purpose | Local-dev default (insecure, see `application.yml`) |
|---|---|---|
| `DB_URL` | JDBC URL | `jdbc:postgresql://localhost:5432/pathos` |
| `DB_USERNAME` | DB role | `pathos` |
| `DB_PASSWORD` | DB role password | `pathos` — **local-dev placeholder only, never a real credential** |
| `JWT_SECRET` | HMAC signing key, ≥32 bytes | an insecure fixed string — must be overridden outside local dev |
| `JWT_EXPIRATION_MINUTES` | token lifetime | `60` |
| `SERVER_PORT` | HTTP port | `8080` |
| `CORS_ALLOWED_ORIGINS` | comma-separated allowed origins | `http://localhost:5173` (never `*`) |

### 3. Migrations (Flyway)

Migrations live in `src/main/resources/db/migration/` and run
automatically on application startup (`spring.flyway.enabled: true`).
There is no separate CLI step — `mvn spring-boot:run` applies them.

### 4. Run

```bash
mvn spring-boot:run
```

### 5. Tests

```bash
mvn test
```

Covers: registration, BCrypt hashing, duplicate-email rejection
(409), login success/failure (401), unauthenticated profile access (401),
tampered-JWT rejection (401), profile get/update, **one user unable to
read or modify another user's profile**, and validation failures (400) —
see `src/test/java/com/pathos/auth/` and `.../profile/`.
`AuthFlowTest`/`ProfileFlowTest` run against a real local `pathos_test`
database (via Flyway `clean()`+`migrate()` in `@BeforeEach`), not mocks;
`SecurityComponentsTest` is pure unit tests with no Spring context.

V2.1 adds (`src/test/java/com/pathos/knowledge/`): seed-data verification
for skills/categories/career-roles/requirements/skill-graph/transitions/
learning-resources, all six knowledge API endpoints (including the two
404 cases and a malformed-id 400 case), the profile-skill normalization
strategy, and a regression test proving the V2.0 profile API still
accepts arbitrary free-text skills unaffected by V2.1. Same real-Postgres
pattern as V2.0's tests above — none of it executed in this environment.

V2.2 adds: `CareerFitScoringServiceTest` (pure unit tests, no Spring
context — the worked-example score, boundary/rounding/determinism checks,
agreement between the breakdown and the matched/missing lists), a
Mockito-based `CareerFitAnalysisServiceTest` (404s, zero-requirement
roles, duplicate-skill dedup, determinism — no database), a
`SkillNormalizationServiceAmbiguityUnitTest` (also Mockito, proving the
`AMBIGUOUS` status actually fires, since current seed data has no alias
collisions to exercise it against), new cases appended to
`SkillNormalizationServiceTest` (status/reason fields, blank/null
entries, duplicate inputs), and `CareerFitApiTest` (MockMvc, real
`pathos_test`: the worked-example score end-to-end, 401/404/400, user
isolation, no client-suppliable identity). None of the Spring-context
tests have been executed in this environment — see "Known limitation"
below; the pure/Mockito tests need no database but still need `mvn test`
to actually run, which is equally blocked.

## ⚠️ Known limitation in this development environment

This backend **could not be compiled, run, or have its tests executed**
in the sandbox this was built in: `mvn compile` fails resolving the
Spring Boot parent POM from Maven Central, confirmed in both offline mode
(`Cannot access central ... in offline mode`, exit code 1) and online mode
(`repo.maven.apache.org: Name or service not known` — a DNS resolution
failure, exit code 1), caused by an organizational egress policy that
blocks that host from this environment. This is **not a code defect** —
no workaround, mirror substitution, or policy bypass was attempted, per
explicit instruction.

As a partial, honestly-scoped substitute:
- The Flyway migration SQL (`V1__create_users_table.sql`,
  `V2__create_profiles_table.sql`) was applied directly via `psql` against
  a real local PostgreSQL database and the resulting schema (columns,
  types, defaults, primary/unique/foreign keys, check constraints) was
  inspected and confirmed correct, in an earlier (V2.0/V2.1) session.
  **This is a SQL-validity check only — it is not Flyway and not an
  application-driven migration.** V2.2 adds no new migration, so there is
  nothing new to validate this way; PostgreSQL itself was also reported
  down (`pg_lsclusters` shows cluster 16/main stopped) in this session, so
  even that substitute check was not re-run for V2.2 — it is deferred,
  along with full integration verification, to the stabilization phase
  after V2.6, per explicit instruction.
- All backend source and test code is written and internally consistent,
  but **has not been compiled or executed** anywhere in this process.
- The frontend, in contrast, **was actually run**: `npm test` (31/31 —
  V1's 24 plus 7 new V2.2 tests for `careerFitApi`/`client.js`'s
  success/401/404/offline classification) and `npm run build` both
  executed for real in this environment and both passed.

Do not treat anything backend-related as "passing" beyond what's stated
above — see the root README / final implementation report for the exact
VERIFIED / PARTIALLY VERIFIED / NOT VERIFIED — ENVIRONMENT BLOCKED
breakdown. In any normal environment with Maven Central access, the setup
steps above are expected to work as described.
