# Fitness module (plan-man) + training app — implementation plan

Status: **plan only, nothing implemented.** Written 2026-12-12 on branch `fitness-plan`.
Implementation starts after explicit approval.

| File | Content |
|---|---|
| `doc/fitness/IMPLEMENTATION_PLAN.md` | this plan |
| `doc/fitness/openapi.yaml` | API draft app ↔ plan-man (OpenAPI 3.1) |
| `doc/fitness/prototypes/index.html` | entry point of the clickable prototypes (training app, plan-man pages, sources) |

The brief asked for `docs/fitness/`; plan-man's existing plans live in `doc/` (`doc/health-review.md`,
`doc/notification-system-implementation-plan.md`), so the files follow that convention.

---

## 0. Decisions (2026-12-12)

| # | Topic | Decision |
|---|---|---|
| D1 | LLM for the monthly review | **Claude Opus 5.5 through plan-man's existing `AnthropicGateway`** (structured output, cost metrics, billing/outage handling). No AI gateway: it does not exist any more (Ollama removed 2026-10-28, Spring AI only carries the disabled MCP server). |
| D2a | Freeletics | The module **replaces Freeletics Coach**. |
| D2b | Health section | A finished session writes a `workout` row (new type `STRENGTH`, *Krafttraining*): duration from the log, intensity from effort, so the calorie bonus and the weekly Opus review keep working. The Freeletics chip is removed after the 30-day check. |
| D2c | Football | The existing *Fußball heute? Gespielt / Fällt aus* answer is the actual; a per-week toggle *Fußball diese Woche* (default: on, Tuesday) is the plan. |
| D2d | Push-up test | Moves into the module (assessment + re-test every 4 weeks), still written to `body_measurement` (`PUSH_UPS`). |
| D3 | Scheduling | **Rolling queue** (next session is always the next A/B; dates are suggestions). Target **3/week**, **2 = on track**. |
| D4 | Session length | **≈ 30 min** including a 3-min warm-up (skippable). **Supersets** of non-competing exercises with the same setup. |
| D5 | App URL + login | `training.altenburger.io`, LAN + Headscale only (`internal-only`), static container; Traefik routes `/api/fitness/*` and `/media/fitness/*` on that host to plan-man (same origin, no CORS). **Device pairing** (QR from plan-man) → long-lived, revocable, hashed device token; no Authelia in front of the app. |
| D6 | App repo | Forgejo `michael/fitness-app` (like `kidslaptop`); Jenkins polls Forgejo. |
| D7 | Plan files | `doc/fitness/` in plan-man, committed on the local branch `fitness-plan` (**not pushed**, see § 1.3: any pushed branch deploys); prototypes additionally published as a private claude.ai page for the phone. |
| D8 | Equipment | To be bought: BRAINGAIN 24 kg adjustable pair, NEOLYMP tube band set. Band colours, exact levels, handles/anchors are **placeholders until delivery** (§ 4.3). |
| D9 | plan-man UI | The *Training* tab under *Gesundheit* becomes the fitness area: sub-tabs **Plan · Fortschritt · Ausrüstung · Übungen · Review**. |
| D10 | Reminders | Push on suggested training days at a chosen time (*Heute: Plan B · 29 min*), off during *Pause*, counts towards the two-health-pushes-a-day cap. |

Relation to earlier decisions (`/opt/appl/plans/DISMISSED.md`, `plans/health.md`):

- *Hantelgewichte* (dropped 2026-11-08) was dropped because "the weights live in Freeletics". With D2a the
  weights live in plan-man; that premise no longer holds. DISMISSED.md gets a note when this is built.
- *Opus by API for plan generation* (dropped 2026-11-07) was about free-form, conversational plan changes.
  The monthly review here is schema-bound, validated by the rule engine and only ever a proposal — the
  same pattern as the existing weekly review. Deep conversations stay in Claude Code (*health review*).
- `plans/health.md` § 6 (screw-collar dumbbells, Freeletics 2×/week) is superseded by this plan once live.

---

## 1. Repo analysis (current state)

### 1.1 plan-man

| Area | Current state | Consequence for the module |
|---|---|---|
| Stack | Spring Boot 4.0.1, Java 25 toolchain (runtime image `amazoncorretto:27-alpine-jdk`), Gradle, Lombok, JPA/Hibernate, MariaDB | Same stack; no new runtime |
| Structure | Layered by type: `controller/ui`, `controller/api`, `service/<area>`, `entity/<area>`, flat `dao/`, `dto/<area>`; health lives in `*.health` sub-packages | Fitness gets **one feature package** with its own layers inside (§ 2.2) — a deliberate deviation so the module stays bounded |
| Persistence | Liquibase XML changelogs `db.changelog_1_N.xml`, latest **1_42** | Fitness starts at **1_43** |
| Tests | JUnit 5, H2 with `create-drop` and Liquibase **off**, `@WebMvcTest` slices, WireMock; **no `@SpringBootTest`**; JaCoCo 90 % line gate in `check` | Schema-pin test per table (memory *plan-man column naming*: `modelB` → `modelb`); `@Autowired` on beans with two constructors (memory *bean constructors*); rule engine as pure Java with golden scenario tests |
| UI | Thymeleaf, Bootstrap 5 **NiceAdmin**, jQuery, Chart.js, small plain JS files, German texts; phone bottom bar; health tab row (`fragments/health-tabs`) | Fitness pages reuse header/sidebar/bottom bar/tab row; charts with Chart.js like `health-charts.js` |
| Auth | Authelia forward-auth → `Remote-User` trusted only with `X-Plan-Man-Proxy-Auth` secret (`SecurityConfig` chain 1); form login fallback (chain 2); `/api/digest` uses a bearer token checked in the controller; `conf/CurrentUser` reads the user | New **chain 0** for `/api/fitness/**` with device bearer tokens (§ 6.4) |
| Users | `UserProfile` (username PK); health rows reference `USER_PROFILE_ID` | Every fitness row that belongs to a person has `USER_PROFILE_ID` → multi-profile stays possible |
| AI | `service/health/AnthropicGateway`: official `com.anthropic:anthropic-java` 3.6.0, structured output into Java records, billing vs outage errors, `planman_ai_*` metrics; Sonnet for meals, Opus (effort `medium`, 3-min timeout) for the weekly review | Monthly review uses the same gateway with purpose `fitness-review` |
| Jobs | `@Scheduled` + `JobStatus` table (last success/failure) watched by a Grafana job-health alert | `fitness_review` and `fitness_schedule` jobs register in `JobStatus` |
| Notifications | Evaluators + inbox + Web Push, max two health pushes/day, nothing during *Pause* | Reminder rule *Training heute* (D10), *Review bereit*, *Review fehlgeschlagen* |
| Health integration | `Workout` (type FREELETICS/FOOTBALL/…, MET, bonus kcal), football state per day, `body_measurement` (`PUSH_UPS`), `weekly_review` | Events into health (§ 2.3) |
| PWA | plan-man itself is installable (`manifest.webmanifest`, `sw.js`, Web Push) | The training app is a **separate** PWA with its own scope/origin |

### 1.2 Homelab (`/opt/appl`)

| Area | Current state | Consequence |
|---|---|---|
| Reverse proxy | Traefik, file middlewares `internal-only` (LAN `192.168.178.0/24`, Headscale `100.64.0.0/10`, dockernet), `strip-remote-headers`, `authelia`, `sts-header`, `ratelimit-auth`; wildcard Let's Encrypt cert | App router: `internal-only,strip-remote-headers,sts-header`; pairing endpoint also `ratelimit-auth` |
| DNS | Pi-hole custom DNS for every service, never public Namecheap records | `training.altenburger.io` → Pi-hole entry |
| Authelia | `two_factor` default, `one_factor` on LAN; sessions 2 h idle / 12 h total, no *remember me* | Cookie sessions would break offline sync → device token (D5) |
| Self-built app pattern | `kids-dashboard`: Forgejo repo → Jenkins job (`pollSCM */5`, tests first, deploy lock `/opt/appl/.git/git-pull-in-progress`, copy artefact into `/opt/appl/<stack>/docker`, `compose up --force-recreate`, `.healthcheck`); stock image pinned by digest (Renovate), `read_only`, `cap_drop: ALL`, `user: 1000`, `mem_limit` | `fitness-app` follows it 1:1 (artefact = static `dist/` instead of a jar) |
| Backups | Backrest/restic backs up `/opt/appl` (read-only mount) + MariaDB dumps | Media volume under `/opt/appl/plan-man/data/` is covered automatically |
| Monitoring | Prometheus/Grafana/Loki; Traefik router metrics (used for usage checks, e.g. `traefik_router_active_days`) | 30-day usage check on router `training` + logged sessions |
| Local LLM | `llm` (llama.cpp, gpt-oss-20b, OpenAI-compatible) | Not used (D1) |

### 1.3 Build and deploy finding (important)

The Jenkins job `plan-man` is a **multibranch** project (GitHub branch source, branch + PR discovery).
Its `Jenkinsfile` clones `master` explicitly and then runs `compose down` / `up`. So **every pushed branch
builds and deploys `master`** (≈ 30 s outage), and Jenkins runs `bootJar` only — never `check`.

Phase 0 fixes this before any fitness branch is pushed: `when { branch 'master' }` on the deploy stage,
`checkout scm` instead of the hard-coded `git` step, and `./gradlew check bootJar` (tests + JaCoCo gate)
so a red test blocks the deploy like in `kidslaptop`. Until then this plan stays an unpushed local commit.

---

## 2. Target architecture

### 2.1 Overview

```mermaid
flowchart LR
    subgraph Phone["Android phone (LAN or Headscale)"]
        PWA["Training app (PWA)<br/>Svelte · IndexedDB · Service Worker"]
    end
    subgraph Browser["Browser (Authelia + passkey)"]
        PMUI["plan-man UI<br/>Gesundheit → Training"]
    end
    subgraph Server["Homeserver (dockernet)"]
        T["Traefik<br/>internal-only"]
        APP["fitness-app container<br/>nginx-unprivileged, static dist/"]
        subgraph PM["plan-man (Spring Boot)"]
            API["fitness.api<br/>/api/fitness/**"]
            WEB["fitness.web<br/>Thymeleaf"]
            ENG["fitness.engine<br/>pure rule engine"]
            REV["fitness.review"]
            HEALTH["health module"]
            NOTI["notifications"]
            GW["AnthropicGateway"]
        end
        DB[("MariaDB<br/>plan-man")]
        MEDIA[("/opt/appl/plan-man/data/fitness-media")]
    end
    ANTH["Anthropic API<br/>Opus 5.5"]

    PWA -- "app shell" --> T --> APP
    PWA -- "Bearer device token<br/>/api/fitness, /media/fitness" --> T --> API
    PMUI -- "Remote-User + proxy secret" --> T --> WEB
    API --> ENG
    WEB --> ENG
    REV --> ENG
    REV --> GW --> ANTH
    ENG --> DB
    API --> MEDIA
    API -- "SessionCompleted event" --> HEALTH
    HEALTH -- "FootballCalendar port" --> ENG
    REV --> NOTI
```

**Data flow**

1. **Plan:** the engine materialises the next 3 sessions (rolling queue) from the active block's templates and
   the per-exercise progression state.
2. **Play:** the app fetches `GET /sessions/upcoming?count=3`, prefetches the images, plays a session fully offline.
3. **Log:** on finish the app queues the log (IndexedDB outbox) and posts it with a `clientLogId`. plan-man stores
   it idempotently, runs the engine (progression, stall, pain, deload), regenerates the upcoming sessions,
   publishes `SessionCompleted` (→ health `workout` row), and answers with PRs + next session.
4. **Review:** on the 1st of each month the review job aggregates the month, calls Opus via the gateway, validates
   the JSON against the engine's rules and stores a draft; a notification asks for review. Only on approval in
   plan-man does the engine create the next block. Without the LLM, the engine rolls the block over by its own rules.

### 2.2 Module boundaries (package `at.v3rtumnus.planman.fitness`)

| Sub-package | Responsibility | May depend on |
|---|---|---|
| `fitness.engine` | Pure, deterministic rule engine: scheduling, session generation, ordering, progression, stall, deload, pain, volume, assessment evaluation, review validation. **No Spring, no JPA**, `java.time.Clock` passed in | JDK only |
| `fitness.catalog` | Equipment, capabilities, dumbbell steps, bands + levels, exercises, variation graph, media (entities, repos, services) | `engine` (value types) |
| `fitness.planning` | Blocks, templates, sessions, progression state, schedule settings, football weeks; adapter engine ↔ JPA | `engine`, `catalog` |
| `fitness.logging` | Session logs, set logs, pain flags, idempotency, `SessionCompleted` event | `planning`, `catalog` |
| `fitness.analytics` | e1RM trends, volume per muscle/week, adherence, PRs (read models) | `logging`, `planning`, `catalog` |
| `fitness.review` | Monthly aggregation, Opus call, validation, approval, history | `analytics`, `planning`, `engine`, `AnthropicGateway`, `NotificationService` |
| `fitness.device` | Pairing codes, device tokens, security filter chain for `/api/fitness/**` | `UserProfile` |
| `fitness.api` | REST controllers + DTOs implementing `openapi.yaml`, media endpoint | all of the above (application layer) |
| `fitness.web` | Thymeleaf controllers for the plan-man pages | all of the above (application layer) |
| `fitness.events` | Published events (`SessionCompleted`, `PushUpTestRecorded`) and ports (`FootballCalendar`, `HealthPauseCalendar`) | — |

Rules, enforced by an **ArchUnit** test (`testImplementation 'com.tngtech.archunit:archunit-junit5'`):

- Nothing outside `fitness` depends on `fitness.*` except `fitness.events` (the health module listens to events and
  implements the ports).
- `fitness.engine` depends on nothing but the JDK.
- Allowed outbound dependencies of `fitness`: `conf.CurrentUser`, `entity.UserProfile`, `service.health.AnthropicGateway`,
  `service.notification.NotificationService`, `JobStatusService`.

Spring Modulith was considered: its `ApplicationModules.verify()` treats every top-level package
(`controller`, `service`, `dao`, …) as a module and would fail on the existing layered code. ArchUnit gives the
same guarantee for the new package without touching the rest. If plan-man is later restructured by feature,
Modulith can replace the ArchUnit test.

Entities and repositories of the module live **inside** `fitness.*` (not in the global `entity/`, `dao/`), Liquibase
changelogs stay in the shared `db/changelog/` (one master changelog), tables are prefixed `fitness_`.

### 2.3 Integration with the health module

| Direction | Mechanism | Effect |
|---|---|---|
| fitness → health | `SessionCompleted(user, date, durationMin, effort, sessionId)` (Spring `ApplicationEvent`, `@TransactionalEventListener(AFTER_COMMIT)`) | `TrainingService` writes a `workout` row type `STRENGTH` (*Krafttraining*), MET from effort (≤4 → 3.5, 5–7 → 5, ≥8 → 6), bonus kcal like Freeletics; idempotent on `sessionId` |
| fitness → health | `PushUpTestRecorded(user, date, reps)` | `body_measurement` row `PUSH_UPS`, source `FITNESS` |
| health → fitness | port `FootballCalendar`: `actualFootball(date)` from *Gespielt / Fällt aus*; plan from `fitness_football_week` | scheduler avoids leg-heavy work the day before football |
| health → fitness | port `HealthPauseCalendar`: *Pause* periods | no reminders, no "missed" sessions, adherence ignores paused days |
| weekly Opus review | `workout` rows of type `STRENGTH` appear in the existing review input automatically | nothing else to change |

Changelog adds `STRENGTH` to the `workout.type` values (enum stored as string; no column change).

---

## 3. Domain model

### 3.1 Entities (ER overview)

```mermaid
erDiagram
    USER_PROFILE ||--o{ FITNESS_EQUIPMENT : owns
    FITNESS_EQUIPMENT ||--o{ FITNESS_DUMBBELL_STEP : "has steps"
    FITNESS_EQUIPMENT ||--o{ FITNESS_BAND : "has tubes"
    FITNESS_EQUIPMENT }o--o{ FITNESS_CAPABILITY : provides
    USER_PROFILE ||--o{ FITNESS_BAND_LEVEL : "ladder"
    FITNESS_BAND_LEVEL }o--o{ FITNESS_BAND : combines
    FITNESS_EXERCISE }o--o{ FITNESS_CAPABILITY : requires
    FITNESS_EXERCISE ||--o{ FITNESS_EXERCISE_MUSCLE : loads
    FITNESS_EXERCISE ||--o{ FITNESS_VARIATION : "easier / harder"
    FITNESS_EXERCISE }o--|| FITNESS_MEDIA : "start / end image"
    USER_PROFILE ||--o{ FITNESS_BLOCK : trains
    FITNESS_BLOCK ||--o{ FITNESS_TEMPLATE : "A / B"
    FITNESS_TEMPLATE ||--o{ FITNESS_TEMPLATE_SLOT : slots
    FITNESS_TEMPLATE_SLOT }o--|| FITNESS_EXERCISE : "current exercise"
    USER_PROFILE ||--o{ FITNESS_EXERCISE_STATE : "progression state"
    FITNESS_BLOCK ||--o{ FITNESS_SESSION : "rolling queue"
    FITNESS_SESSION ||--o| FITNESS_SESSION_LOG : "logged as"
    FITNESS_SESSION_LOG ||--o{ FITNESS_SET_LOG : sets
    FITNESS_SESSION_LOG ||--o{ FITNESS_PAIN_FLAG : "pain flags"
    USER_PROFILE ||--o{ FITNESS_REVIEW : "monthly"
    FITNESS_REVIEW |o--o| FITNESS_BLOCK : "applied as"
    USER_PROFILE ||--o{ FITNESS_DEVICE : pairs
    USER_PROFILE ||--o{ FITNESS_ENGINE_EVENT : "audit"
```

### 3.2 Tables

Global catalog rows have `USER_PROFILE_ID` null (shared); per-person data always carries it.

**Catalog and equipment (changelog 1_43)**

| Table | Columns (main) | Notes |
|---|---|---|
| `fitness_capability` | `code` PK (`DUMBBELL`, `BAND`, `DOOR_ANCHOR`, `CHAIR`, `SOFA_EDGE`, `STAIR_STEP`, `FLOOR`, `SUSPENSION_TRAINER`, `PULLUP_BAR`, …), `label_de` | New equipment kinds = new rows, **no code change** |
| `fitness_equipment` | `id`, `user_profile_id`, `name`, `load_model` (`DUMBBELL_STEPS` · `BAND_LEVELS` · `NONE`), `active`, `note` | BRAINGAIN, NEOLYMP, door anchor, chair, sofa, stair, floor; later suspension trainer / pull-up bar with `load_model NONE` |
| `fitness_equipment_capability` | `equipment_id`, `capability_code` | |
| `fitness_dumbbell_step` | `equipment_id`, `kg` DECIMAL(5,2), `active` | 2.5 / 3.5 / 4.5 / 5.5 / 6.5 / 8 / 9 / 10 / 11.5 / 13.5 / 16 / 18 / 20.5 / 22.5 / 24 |
| `fitness_band` | `id`, `equipment_id`, `colour_hex`, `label_de`, `nominal_kg`, `sort` | 5 tubes; values editable after delivery |
| `fitness_band_level` | `id`, `user_profile_id`, `rank`, `label_de`, `total_kg`, `active` | Generated ladder of distinct combinations (§ 4.3) |
| `fitness_band_level_member` | `level_id`, `band_id` | |
| `fitness_exercise` | `id`, `slug` (stable, English), `name_de`, `pattern` (`KNEE` · `HIP` · `H_PUSH` · `H_PULL` · `V_PULL` · `V_PUSH` · `PREHAB` · `CORE` · `WARMUP`), `load_model` (`DUMBBELL` · `BAND` · `BODYWEIGHT` · `TIMED`), `dumbbells` (0/1/2), `laterality` (`BILATERAL` · `UNILATERAL` · `ALTERNATING`), `anchor_position` (`TOP` · `MIDDLE` · `BOTTOM` · null), `anchor_facing` (`TOWARDS` · `AWAY` · `SIDEWAYS`), `difficulty` 1–5, `rep_min`, `rep_max`, `seconds_min`, `seconds_max`, `tempo`, `cues_de` (JSON array, 2–3), `setup_de`, `image_start_id`, `image_end_id`, `active`, `user_profile_id` (null = shared) | Exercise names/cues German (shown to the user), identifiers English |
| `fitness_exercise_requirement` | `exercise_id`, `capability_code` | Exercise eligible ⇔ all capabilities owned and active |
| `fitness_exercise_muscle` | `exercise_id`, `muscle_group` (`CHEST`, `LATS`, `UPPER_BACK`, `FRONT_DELTS`, `SIDE_REAR_DELTS`, `ROTATOR_CUFF`, `TRICEPS`, `BICEPS`, `QUADS`, `GLUTES`, `HAMSTRINGS`, `CALVES`, `CORE`), `factor` (1.0 primary, 0.5 secondary) | Weekly volume = Σ hard sets × factor |
| `fitness_variation` | `from_exercise_id`, `to_exercise_id`, `kind` (`HARDER` · `EASIER` · `ALTERNATIVE`), `load_factor` (start load of `to` ≈ factor × load of `from`), `relieves` (body locations it spares, JSON) | Drives stall, ceiling, pain regressions |
| `fitness_media` | `id` (UUID), `sha256`, `content_type`, `width`, `height`, `file_name`, `source` (`FREE_EXERCISE_DB` · `WGER` · `OWN`), `source_ref`, `license`, `author`, `source_url`, `created_at` | Files on the media volume, served by hash; **no BLOBs in the DB** (memory: insurance BLOB OOM) |

**Planning and logging (changelog 1_44)**

| Table | Columns (main) | Notes |
|---|---|---|
| `fitness_schedule_settings` | `user_profile_id` PK, `target_per_week` (3), `min_per_week` (2), `preferred_days` (`WED,FRI,SUN`), `session_minutes` (30), `football_enabled`, `football_weekday` (TUE), `reminder_time`, `reminders_enabled` | |
| `fitness_football_week` | `user_profile_id`, `iso_week` (`2027-W09`), `planned` bool, `weekday` | Row only when it differs from the default |
| `fitness_block` | `id`, `user_profile_id`, `number`, `starts_on`, `weeks` (4–6), `deload_week`, `status` (`PLANNED` · `ACTIVE` · `DONE`), `origin` (`ASSESSMENT` · `RULES` · `REVIEW`), `review_id` | One block ≈ one mesocycle ending in a deload |
| `fitness_template` | `id`, `block_id`, `code` (`A`/`B`), `name_de` | |
| `fitness_template_slot` | `id`, `template_id`, `position`, `superset_group`, `pattern`, `priority` (main/secondary/fixed), `exercise_id`, `sets`, `rep_min`, `rep_max`, `rir_target`, `rest_seconds` | The plan |
| `fitness_exercise_state` | `user_profile_id`, `exercise_id`, `dumbbell_kg`, `band_level_id`, `band_distance` (1–3), `variation_label`, `target_reps`, `target_seconds`, `rep_min`, `rep_max`, `technique` (`NORMAL` · `SLOW_ECCENTRIC` · `PAUSE` · `ONE_AND_HALF`), `best_e1rm`, `stall_count`, `miss_count`, `exposures`, `last_progress_on`, `calibrating` | The engine's memory per exercise |
| `fitness_session` | `id`, `user_profile_id`, `block_id`, `sequence_no`, `template_code`, `kind` (`REGULAR` · `DELOAD` · `ASSESSMENT` · `REENTRY`), `status` (`PLANNED` · `STARTED` · `DONE` · `SKIPPED`), `suggested_date`, `plan_version`, `plan_json` (resolved session as served), `modifiers` (JSON, e.g. `FOOTBALL_TOMORROW`, `PAIN_SHOULDER_R`), `engine_version`, `generated_at` | Planned sessions are regenerated until `STARTED`; `plan_json` is the frozen snapshot |
| `fitness_session_log` | `id`, `session_id`, `user_profile_id`, `client_log_id` UNIQUE(user, client_log_id), `device_id`, `started_at`, `finished_at`, `duration_min`, `effort` 1–10, `soreness` 0–3, `note`, `app_version`, `received_at`, `payload_json` | Logs are facts: always accepted if well-formed |
| `fitness_set_log` | `id`, `log_id`, `slot_id`, `exercise_id`, `set_no`, `reps`, `seconds`, `dumbbell_kg`, `band_level_id`, `band_distance`, `rir` (0–3, 3 = "3+"), `skipped`, `assessment_step`, `completed_at` | |
| `fitness_pain_flag` | `id`, `log_id`, `user_profile_id`, `location` (`SHOULDER`, `ELBOW`, `WRIST`, `NECK`, `UPPER_BACK`, `LOWER_BACK`, `HIP`, `KNEE`, `ANKLE`, `OTHER`), `side` (`LEFT` · `RIGHT` · `BOTH` · `NONE`), `severity` 1–3, `exercise_id`, `note`, `pain_free_sessions`, `resolved_on` | |
| `fitness_personal_record` | `id`, `user_profile_id`, `exercise_id`, `kind` (`E1RM` · `REPS_AT_LOAD` · `LOAD` · `SECONDS` · `MAX_REPS`), `value`, `load`, `set_log_id`, `achieved_on` | |
| `fitness_engine_event` | `id`, `user_profile_id`, `at`, `type` (`PROGRESS_REPS`, `PROGRESS_LOAD`, `STALL`, `VARIATION_SWITCH`, `DELOAD`, `PAIN_REGRESS`, `PAIN_RESOLVED`, `VOLUME_CHANGE`, `REENTRY`, …), `exercise_id`, `session_id`, `details_json`, `message_de` | Audit trail "why did this change", shown in plan-man |

**Review (changelog 1_45)**

| Table | Columns (main) |
|---|---|
| `fitness_review` | `id`, `user_profile_id`, `month` (`2027-02`), `status` (`PENDING` · `DRAFT` · `FAILED` · `APPROVED` · `DISCARDED`), `input_json`, `output_json` (raw model answer), `edited_json`, `validation_json`, `model`, `input_tokens`, `output_tokens`, `cost_usd`, `attempts`, `last_error`, `created_at`, `decided_at`, `applied_block_id` |

**Devices (changelog 1_46)**

| Table | Columns (main) |
|---|---|
| `fitness_device` | `id`, `user_profile_id`, `name`, `token_sha256` UNIQUE, `created_at`, `last_seen_at`, `last_app_version`, `revoked_at` |
| `fitness_pairing_code` | `id`, `user_profile_id`, `code_sha256`, `expires_at` (10 min), `used_at` |

Seed data (exercise catalog, capabilities, variation graph, muscle factors) comes as Liquibase `loadData` CSVs
in `db/changelog/fitness/`; equipment rows for the user are created by a changeset for `michael` (editable later).
Every new entity gets a column-pin test (`FitnessSchemaTest`, H2 `INFORMATION_SCHEMA` vs changelog columns).

---

## 4. Rule engine

### 4.1 Principles

- **Pure and deterministic:** `EngineInput` (state, catalog, equipment, calendar, settings, today) → `EngineOutput`
  (plans, state changes, events). No randomness; ties break by catalog sort order. Same input → same output.
- **Logs are facts, the plan is derived:** after each log the engine recomputes the next 3 sessions; anything not yet
  `STARTED` may change.
- **Every decision is an event** with a German one-line message (`fitness_engine_event`).
- **Engine version** is stored with each generated session so behaviour changes can be traced.

### 4.2 Weekly structure (evaluation of the proposal)

The proposal (3 full-body sessions, A/B alternating, ≥ 1 rest day, no heavy legs before football, default
Wed/Fri/Sun) is sound for a beginner: each pattern is trained ~1.5×/week, full-body frequency suits beginners, and
Wed/Fri/Sun keeps Monday (day before football) free. Two changes:

1. **30 minutes instead of 40–45 (D4):** 8 slots × 2–3 straight sets do not fit. Each session gets **6 exercises in
   3 supersets** covering all 8 patterns across A + B; prehab and core are in both.
2. **Rolling queue instead of fixed weekdays (D3):** sessions are not lost when a day is missed; Wed/Fri/Sun are
   only the preferred suggestion days.

| Superset | Plan A | Plan B | Setup idea |
|---|---|---|---|
| 1 (main, 3 rounds) | **Knee:** Goblet Squat ↔ **V-pull:** kneeling band lat pulldown | **Hip:** Romanian deadlift (DB) ↔ **H-pull:** band row | one dumbbell exercise + one band exercise per superset → no re-dialing within a round |
| 2 (main, 3 rounds) | **H-push:** DB floor press ↔ **Prehab:** band face pull | **V-push:** DB shoulder press ↔ **Prehab:** band external rotation | A: anchor stays **top**; B: anchor stays **middle** |
| 3 (secondary, 2 rounds) | **Hip:** hip thrust on sofa edge ↔ **Core:** plank | **Knee:** Bulgarian split squat ↔ **Core:** Pallof press | |

Time budget (beginner start: 2–3 rounds): warm-up 3 min + superset 1 ≈ 9 min + superset 2 ≈ 8 min + superset 3 ≈ 5 min
+ changeovers ≈ 2 min → **≈ 27–30 min**. Per week (A/B/A or B/A/B) this gives ≈ 4–6 hard sets per main muscle
group — adequate for a beginner; growth comes from load first, sets second (§ 4.8).

### 4.3 Load models

**Dumbbells (`DUMBBELL_STEPS`):** the load is always one of the active steps of `fitness_dumbbell_step`.
`stepUp(kg)` = next larger active step, `stepDown(kg)` = next smaller; never interpolated (11.5 → 13.5, not 12.5).
`dumbbells = 1` (goblet squat, hip thrust) uses one dumbbell; the setup list says which.

**Bands (`BAND_LEVELS`):** a band load = (`band_level`, `distance` 1–3, `anchor_position`).

- **Ladder generation:** all non-empty combinations of the active tubes (5 tubes → 31), total = Σ nominal kg;
  sorted by total; a combination becomes a new level only if it is ≥ 2 kg above the previous level; of two combinations
  closer than 2 kg the one with fewer tubes wins (fewer carabiners to clip, e.g. black 22.7 over blue + yellow 22.6). Placeholder ladder with 4.5 / 9.1 / 13.6 / 18.1 / 22.7 kg → 4.5, 9.1, 13.6,
  18.1, 22.7, 27.2 (22.7 + 4.5), 31.8, 36.3, 40.8, 45.4, … up to 68 kg. The user can deactivate impractical combos.
- **Distance steps:** 1 = *nah* (≈ 1 step from the door), 2 = *mittel* (≈ 2 steps), 3 = *weit* (≈ 3 steps);
  roughly +10 % tension per step. Labels editable.
- **Progression order:** reps → distance 1 → 2 → 3 → next band level at distance 1 (reps reset).
- **Anchor:** fixed per exercise (`TOP` lat pulldown/face pull, `MIDDLE` row/external rotation/Pallof/chest press,
  `BOTTOM` e.g. band pull-through); part of the setup list and changeover hints.

**Bodyweight (`BODYWEIGHT`):** progression along the variation graph (incline push-up on sofa → push-up →
feet-elevated push-up on stair → tempo/pause push-up), reps within the range first.

**Timed (`TIMED`):** seconds within `seconds_min..seconds_max` (+5 s steps), then harder variation.

### 4.4 Scheduler (rolling queue)

```text
function suggestDates(state, settings, calendar, today):
    next = nextTemplateCode(state.lastDone)            # A ↔ B alternate; ASSESSMENT first if none done
    d = max(today, state.lastDoneDate + 2 days)         # ≥ 1 full rest day
    candidates = []
    while len(candidates) < 3:
        if allowed(d): candidates.append(d); d = d + 2 days
        else: d = d + 1 day
    return candidates (sequence nos n, n+1, n+2 with A/B alternating)

function allowed(d):
    if calendar.paused(d): return false
    if calendar.footballPlanned(d): return false          # no session on a football day
    if calendar.footballPlanned(d + 1 day): return false  # no (leg) session the day before
    prefer d if d.weekday in settings.preferredDays, else allowed only if the week's
        target would otherwise be missed (remaining allowed preferred days < remaining target)
    return true
```

- The app always offers **the next session**, whatever the date; dates are only suggestions/reminders.
- **Training anyway on the day before football** (user starts it): the session is served with modifier
  `FOOTBALL_TOMORROW`: leg slots (`KNEE`, `HIP`) get −1 round (min 1), `rir_target ≥ 3`, no load progression for them;
  the app shows *„Fußball morgen: Beine heute leicht"*.
- **Football cancelled** (*Fällt aus* or toggle off): the next recompute drops the restriction; suggestions move.
- **Missed days:** nothing is "missed" except in adherence. **> 10 days** since the last session → next session is
  `REENTRY` (loads one step down, RIR 3, no progression evaluation). **> 21 days** → plan-man suggests a re-assessment.
- **Adherence:** per ISO week, sessions done vs target (3); ≥ 2 = on track; paused days reduce the target pro rata.

### 4.5 Session generation and changeover optimisation

```text
function generate(template, states, catalog, modifiers, settings):
    blocks = group template.slots by superset_group
    for each slot:
        ex = resolveExercise(slot, states, painFlags, equipment)   # § 4.7 substitutions
        load, sets, reps, rir = prescribe(ex, states[ex], modifiers, blockWeek)
    order = argmin over permutations of blocks (≤ 4 blocks → ≤ 24) of
              changeoverCost(order) + 10 × priorityViolations(order)   # main supersets before secondary
    within a superset: keep DB exercise first, band/bodyweight second (rest after the pair)
    estimate = warmup + Σ rounds × (work(a) + transition + work(b) + rest) + changeovers
    while estimate > settings.session_minutes + 2:
        drop one round from the lowest-priority superset still above 2 rounds (prehab never below 2)
    setupList = initial state of every equipment item (see below)
    changeovers = diff(stateAfter(block i), stateNeeded(block i+1)) as hint lines
```

Changeover cost: anchor move 3 · band combination change 1 per tube clipped/unclipped · dumbbell re-dial 1 per dumbbell ·
position change (floor ↔ standing ↔ sofa) 0.5. The **setup list** pre-sets the two dumbbells to the two most-used
weights (e.g. *Hantel 1: 16 kg, Hantel 2: 10 kg*) so most blocks need no re-dial.

Example (Plan A, session 22): setup *Hantel 1 16 kg · Hantel 2 10 kg · Band Grün · Anker oben · Matte, Sofa*.
Hints: before superset 2 *„Hantel 1 auf 10 kg stellen · Band wechseln: Grün → Gelb"*; before superset 3
*„Hantel 1 zurück auf 16 kg · Matte vor das Sofa"*. Anchor never moves.

### 4.6 Progression (double progression)

```text
function evaluate(exerciseState s, setLogs sets, session):
    if session.kind in (DELOAD, REENTRY) or modifiers make it non-progressive: recordPRs(); return s
    work = sets not skipped
    topReached = all(r.reps >= s.rep_max for r in work)
    minRir = min(r.rir for r in work)
    allAtTarget = all(r.reps >= s.target_reps for r in work)
    e1rm = max(epley(r.load, r.reps + r.rir) for r in work)      # load × (1 + (reps+rir)/30); bands use total_kg × distance factor
    if topReached and minRir >= 1:
        s.load = stepUp(s)                                       # DB step, band distance/level, variation
        s.target_reps = clamp(repsFor(e1rm, s.load, rirTarget), s.rep_min, s.rep_max)
        if s.load unchanged (ceiling): applyCeiling(s)           # § 4.6.1
        event(PROGRESS_LOAD)
    elif allAtTarget and minRir >= 1:
        s.target_reps = min(s.target_reps + (2 if minRir >= 3 else 1), s.rep_max); event(PROGRESS_REPS)
    elif mean(reps) < s.rep_min or (minRir == 0 and any(r.reps < s.target_reps)):
        s.miss_count += 1
        if s.miss_count >= 2: s.load = stepDown(s); s.target_reps = s.rep_min + 2; s.miss_count = 0; event(LOAD_DOWN)
    # stall bookkeeping
    if e1rm > s.best_e1rm * 1.01: s.best_e1rm = e1rm; s.stall_count = 0; s.last_progress_on = today
    else: s.stall_count += 1
    if s.stall_count >= 3: handleStall(s)                      # 3 exposures without progress
```

**Beginner start values:** sets 2–3 (start 2 rounds in weeks 1–2, 3 from week 3), reps 8–12 (upper body DB),
10–15 (legs, bands), 12–20 (prehab), RIR target 3 in weeks 1–2, then 2, main lifts 1–2 from block 2.

#### 4.6.1 Stall and ceiling

```text
function handleStall(s):            # ladder, one step per stall, reset stall_count after each step
    1. if s.rep range not yet switched in this block: switch 8–12 ↔ 12–15 (or 10–15 ↔ 6–10); event(STALL_RANGE)
    2. elif harder variation exists (HARDER edge) and its requirements are owned:
           switch exercise; start load = stepNearest(load × edge.load_factor); calibrating = true; event(VARIATION_SWITCH)
    3. else technique ladder: NORMAL → SLOW_ECCENTRIC (3 s down) → PAUSE (2 s) → ONE_AND_HALF; event(TECHNIQUE)
    4. else flag for the monthly review ("stall without option")

function applyCeiling(s):           # dumbbell at the top step (24 kg) and top of range reached
    if technique < ONE_AND_HALF: technique = next; target_reps = rep_min; event(CEILING_TECHNIQUE)
    else: VARIATION_SWITCH along HARDER (e.g. Goblet Squat → Bulgarian split squat, RDL → single-leg RDL,
          floor press → single-arm floor press, shoulder press → single-arm, hip thrust → single-leg hip thrust)
```

`calibrating = true` marks the first session of a new variation: it is served as normal sets, but the engine does
not count a miss; the logged sets set `best_e1rm` and the next target.

### 4.7 Pain flags

```text
on log with painFlag(location, side, severity, exercise?):
    affected = exercises loading `location` (muscle/pattern map, e.g. SHOULDER → V_PUSH, H_PUSH, V_PULL;
               KNEE → KNEE; LOWER_BACK → HIP, KNEE with axial load) ∪ {exercise}
    severity 1: next exposure of affected: load stepDown, rir_target ≥ 3, no progression
    severity 2: swap to EASIER/ALTERNATIVE variation whose `relieves` contains location; else severity-1 rule
    severity 3: drop the affected slot for the next session (prehab for SHOULDER is kept but at the lightest band);
                plan-man notification "Schmerz gemeldet: im Zweifel ärztlich abklären"
    the app asks after each following session: "Noch Schmerzen: Schulter rechts?" (ja/nein)
    2 consecutive pain-free sessions → resolved; the original exercise returns at the pre-flag load minus one step
    open and resolved flags are part of the monthly review input and shown on Fortschritt
```

### 4.8 Volume and deload

- **Volume per muscle group per week** = Σ hard sets × muscle factor. Bounds per group: **min 4, max 12** (beginner,
  30-min sessions; editable in settings within 2–16). Start ≈ 5–6.
- **Adjustment** once per block (and by an approved review): a group goes **+1 set** (one more round in the superset
  that trains it most) if all its exercises progressed in the last 2 weeks, mean soreness ≤ 1 and mean effort ≤ 7 —
  only if the session estimate stays within the time cap; **−1 set** if ≥ 2 of its exercises stalled, soreness ≥ 2 in
  2 consecutive sessions or mean effort ≥ 9. Never outside the bounds.
- **Planned deload:** last week of each block (block = 4–6 weeks, default 6: 5 build + 1 deload). Deload sessions:
  rounds −1 (min 2 for prehab, min 1 otherwise), same load, reps at `rep_min`, RIR 4; no progression evaluation.
- **Early deload** (fatigue): ≥ 2 of — mean effort ≥ 8.5 over the last 3 sessions; ≥ 2 exercises with a load-down in
  2 weeks; soreness ≥ 2 in 2 consecutive sessions; 2 pain flags in 7 days. The next session becomes `DELOAD` and the
  current week becomes the deload week; the block then ends.

### 4.9 Assessment

Session kind `ASSESSMENT` (first session ever; re-assessment on request or after > 21 days off).

- **Main exercises:** Goblet Squat, RDL, floor press, shoulder press, one-arm row (DB); lat pulldown, band row,
  face pull (band); push-ups max; plank max hold.
- **Ramp, decided in plan-man, played by the app:** the session payload carries per exercise a **ladder** of loads
  and a **jump table** (`rir → steps`): e.g. Goblet Squat ladder 8 · 10 · 11.5 · 13.5 · 16 · 18 · 20.5 kg,
  jump table `RIR ≥ 6 → +2 steps`, `RIR 4–5 → +1 step`, `RIR ≤ 3 → done`, max 4 ramp sets, 90 s rest. The app only
  looks the next load up in the table — no logic beyond a lookup (the brief's "no training logic in the app" holds:
  the table is data produced by the engine).
- **Evaluation (plan-man, on log):** for each exercise the e1RM of the best ramp set → starting load = largest step
  giving `rep_min..rep_min+2` reps at RIR 3; push-ups max < 8 → incline push-up, 8–20 → push-up 6–12…, > 20 →
  feet-elevated; plank hold → starting seconds. Writes `PushUpTestRecorded`.
- **First plan:** block 1 (`origin ASSESSMENT`), templates A/B from the default slot layout (§ 4.2) with the
  eligible exercises, weeks 1–2 at RIR 3 and 2 rounds.
- **Re-test:** every 4 weeks the first session of the week starts with a push-up max set (D2d).

### 4.10 Test scenarios (golden tests, JSON fixtures: given state + logs → expected plan/events)

| # | Scenario | Given | Expected |
|---|---|---|---|
| T1 | Reps up | Floor press 10 kg, target 10, range 8–12; logged 10/10/10 RIR 2 | target 11 (PROGRESS_REPS) |
| T2 | Load up on real step | Goblet 16 kg, 12/12/12 RIR 2, range 10–12 | 18 kg, target ≈ 10 (from e1RM), PROGRESS_LOAD |
| T3 | Uneven steps | Shoulder press 11.5 kg top of range RIR 1 | 13.5 kg (never 12.5) |
| T4 | Top reached at RIR 0 | 12/12/12, last set RIR 0 | hold load and target |
| T5 | Stall at 24 kg | Goblet 24 kg, 15/15/15 RIR 1, 3 sessions | SLOW_ECCENTRIC → PAUSE → 1½ reps → switch to Bulgarian split squat, start 10 kg per hand (24 × 0.4 = 9.6 → nearest step 10), calibrating |
| T6 | Stall below max | RDL 16 kg, e1RM flat 3 exposures | range 8–12 → 12–15; next stall → single-leg RDL |
| T7 | Band progression | Face pull yellow, distance 1, 20/20 RIR 2, range 15–20 | distance 2 → 3 → next level (red) distance 1, reps 15 |
| T8 | Band ladder | Tubes 4.5/9.1/13.6/18.1/22.7 | 4.5, 9.1, 13.6, 18.1, 22.7 (black beats blue + yellow 22.6), 27.2, 31.8, …; ≥ 2 kg gaps |
| T9 | Football cancelled | Last session Sat; football Tue planned → Mon excluded, suggestion Wed | after *Fällt aus* on Mon morning: Mon suggested |
| T10 | Training day before football | Start on Mon, football Tue | modifier FOOTBALL_TOMORROW: leg slots −1 round, RIR 3, no leg progression |
| T11 | Football off for the week | toggle off for 2027-W10 | no restriction in that week only |
| T12 | Shoulder pain flag | Shoulder press, SHOULDER RIGHT severity 2 | next B: single-arm neutral-grip press (relieves SHOULDER) one step lighter; face pull unchanged; flag in review input |
| T13 | Pain resolved | 2 following sessions answered "no pain" | flag resolved, original exercise back at pre-flag load −1 step |
| T14 | Severity 3 | KNEE severity 3 | next session without the KNEE slot, notification |
| T15 | Planned deload | Block week 6 | DELOAD sessions, no progression, PRs still recorded |
| T16 | Early deload | Effort 9, 9, 8 + two load-downs | next session DELOAD, block ends after the week |
| T17 | Re-entry | 12 days since last session | REENTRY session, loads −1 step |
| T18 | Time cap | Estimate 35 min | superset 3 down to 2 rounds, then superset 2; prehab ≥ 2 |
| T19 | Changeover order | Blocks needing anchor TOP, MIDDLE, TOP | order TOP, TOP, MIDDLE (if priorities allow) |
| T20 | Assessment | Floor press ramp 6.5×12 RIR 6, 9×12 RIR 4, 10×12 RIR 2 | start 10 kg, range 8–12, target 9–10 |
| T21 | Idempotent log | Same `clientLogId` twice | one log; 2nd answer 200 `duplicate: true`, same body |
| T22 | Offline log for a regenerated session | Session regenerated (planVersion 2), log references planVersion 1 | accepted; evaluation uses the logged values |
| T23 | New equipment | Pull-up bar added (capability PULLUP_BAR) | pull-up exercises become eligible (catalog, review), no code change |
| T24 | Review validation | Proposal uses `pullup` without PULLUP_BAR, sets beyond max | rejected with field errors; approve disabled |
| T25 | LLM down | Gateway throws UNAVAILABLE | review FAILED, retried daily (7 days), block rolls over by rules |

Plus property tests: generated sessions never exceed `session_minutes + 2`, loads are always real steps/levels,
every session has a PREHAB slot, A + B together cover all 8 patterns.

---

## 5. API

The full draft is **`doc/fitness/openapi.yaml`** (OpenAPI 3.1). Summary:

| Method + path | Purpose |
|---|---|
| `POST /api/fitness/devices/pair` | Exchange a one-time pairing code for a device token (no auth, rate-limited) |
| `GET /api/fitness/me` | Profile, settings, app config (`minAppVersion`), device info |
| `GET /api/fitness/sessions/next` | The next session, fully resolved (exercises, sets, target reps, load as real step or band combo + anchor, rest, cues, image URLs, setup list, changeover hints, assessment ladders) |
| `GET /api/fitness/sessions/upcoming?count=3` | Next N sessions for prefetching |
| `GET /api/fitness/sessions/{id}` | One session (frozen snapshot once started) |
| `POST /api/fitness/sessions/{id}/start` | Marks it STARTED (freezes the plan); idempotent; optional when offline |
| `POST /api/fitness/sessions/{id}/log` | Logged session, idempotent via `clientLogId`; returns PRs + next session |
| `POST /api/fitness/sessions/{id}/skip` | Skip (reason); queue moves on |
| `POST /api/fitness/sessions/{id}/reschedule` | Move the suggestion to another date |
| `GET /api/fitness/week` | Week overview (suggested days, done, football) |
| `PUT /api/fitness/weeks/{isoWeek}/football` | "Fußball diese Woche ja/nein" + weekday |
| `GET /api/fitness/pain-flags/open` | Open flags (for the "noch Schmerzen?" question) |
| `GET /api/fitness/sources` | Image sources and licenses for the app's *Quellen* page |
| `GET /media/fitness/{mediaId}` | Exercise image (immutable, `Cache-Control: max-age=31536000, immutable`) |

Conventions: JSON, `application/problem+json` errors (RFC 9457), English identifiers, German display texts
(`nameDe`, `cuesDe`, `text`), ISO dates, kg as decimals. Header `X-Fitness-App-Version`; plan-man answers **426**
if the app is older than `minAppVersion`. Contract test in plan-man: `@WebMvcTest` responses validated against
`openapi.yaml` (`com.atlassian.oai:swagger-request-validator-mockmvc`); the app generates its TypeScript types from
the same file (`openapi-typescript`). The yaml lives in plan-man (`src/main/resources/static/fitness/openapi.yaml`
after implementation) and is copied into the app repo by a script, pinned by hash.

---

## 6. Training app

### 6.1 Stack choice

**Vite + Svelte 5 + TypeScript + `vite-plugin-pwa` (Workbox, `injectManifest`) + `idb`.** Tests: Vitest (player
state machine, outbox), Playwright smoke test (optional, phase 2).

| Option | For | Against |
|---|---|---|
| **Svelte 5** (chosen) | Compiles away, ~15–25 KB runtime-free bundle; runes make the player state machine and bottom-sheet/rest transitions short and readable; built-in transitions; first-class Vite support | Second UI technology next to Thymeleaf |
| Preact + signals | Tiny (≈ 4 KB), React knowledge transfers | More boilerplate for transitions/state; JSX tooling |
| Plain JS (like plan-man) | No build step | A multi-screen offline player with a persisted state machine gets messy fast; no typed API |
| Lit / web components | Standards-based | Verbose for app-like screens |

`vite-plugin-pwa` generates the manifest and precache list; `injectManifest` keeps a hand-written service worker
for the media cache and background sync. No UI kit: own CSS (dark, large targets), ≈ 300 lines.

### 6.2 Structure (repo `fitness-app`)

```text
src/
  lib/api/        client.ts (fetch + bearer + problem+json), schema.d.ts (generated from openapi.yaml)
  lib/db/         idb.ts — stores: device, sessions, media-index, activeRun, outbox, settings
  lib/player/     machine.ts — pure state machine (states: today → warmup → exercise → logSheet → rest →
                  changeover → … → finish → feedback → synced), timers.ts (timestamp-based)
  lib/sync/       outbox.ts (queue, backoff, flush triggers), prefetch.ts
  lib/device/     wakeLock.ts, feedback.ts (vibrate + WebAudio beep)
  screens/        Pair, Today, Warmup, Exercise, LogSheet, Rest, Changeover, Finish, Assessment, Sources
  sw.ts           Workbox precache + media cache-first + background-sync flush
public/           icons, manifest
Dockerfile? none — stock nginx-unprivileged + mounted dist/ (§ 8)
Jenkinsfile, nginx.conf, scripts/sync-openapi.sh
```

### 6.3 Offline strategy and sync

- **App shell:** precached by the service worker (hashed assets `immutable`; `index.html` and `sw.js` `no-cache`).
- **Sessions:** `GET /sessions/upcoming?count=3` on start, on `online`, after each successful log and every 6 h while
  open → stored in IndexedDB. The *Heute* screen always works from IndexedDB.
- **Images:** for every session stored, all `images[].url` are fetched into Cache Storage `media-v1` (cache-first,
  URLs are content-hashed → never stale). Media requests outside the cache while offline show a placeholder.
- **Active run:** every action (set done, rest start, log values) is written to `activeRun` in IndexedDB immediately;
  reload or crash resumes at the same set with the correct remaining rest.
- **Outbox:** on finish the complete `SessionLog` (with `clientLogId` = UUIDv7 created at session start) goes into the
  outbox. Flush triggers: immediately, `online` event, app start, `visibilitychange` → visible, every 60 s while
  items are pending, and Background Sync (`SyncManager`, Chrome Android) from the service worker. Exponential backoff
  (5 s → 10 min). 201/200 → remove + store PRs/next session; 4xx other than 401/409/426 → keep, mark *Fehler*, show
  details; 401 → *Gerät neu koppeln* (outbox kept).
- **Sync status** on *Heute* and *Fertig*: *Synchronisiert ✓* · *1 Einheit wartet (offline)* · *Fehler – erneut
  versuchen*.
- **Conflicts:** none by design — logs are facts and the server accepts a log for any planned/started session, even if
  the plan changed meanwhile (T22). Skip/reschedule are idempotent via `clientRequestId`.
- **Version:** app sends `X-Fitness-App-Version`; on 426 the service worker update is applied between sessions
  (*Neue Version – neu laden*), never during a run.

### 6.4 Authentication on the home network

1. In plan-man (*Training → Plan → Training-App*), already logged in via Authelia + fingerprint, *Gerät koppeln*
   creates a one-time **pairing code** (8 characters, 10 min, stored hashed) and shows it as QR code with the URL
   `https://training.altenburger.io/#pair=K7F29QXM` plus the code in text.
2. The app (scanned or typed) calls `POST /api/fitness/devices/pair {pairingCode, deviceName}` and gets a
   **device token** (256 random bits, base64url) — stored only in IndexedDB; plan-man stores its SHA-256.
3. Every API call sends `Authorization: Bearer <token>`. New `SecurityFilterChain` **@Order(0)** with
   `securityMatcher("/api/fitness/**")`: stateless, `DeviceTokenAuthenticationFilter` → principal = the device's
   user, authority `ROLE_FITNESS_DEVICE`; `/api/fitness/devices/pair` permitted; nothing else in plan-man accepts the
   token. `last_seen_at` updated at most once per hour.
4. Devices are listed in plan-man with *Widerrufen*; revocation is immediate.

Network protection on top: the router is `internal-only` (LAN + Headscale), `strip-remote-headers` removes any
`Remote-User`, the pairing path gets `ratelimit-auth`. `/media/fitness/*` is unauthenticated (images are public-domain
or own exercise photos, URLs are unguessable hashes, LAN/VPN only) so `<img>` works without headers.
CSP for the app: `default-src 'self'; img-src 'self' blob:; connect-src 'self'; style-src 'self'; script-src 'self'`.

Why not Authelia for the app: its forward-auth session (2 h idle / 12 h) expires while the phone is offline; the
302 to the login page breaks `fetch` and service-worker sync silently; and the app would need a browser login flow
inside a standalone PWA. The token is scoped to the fitness API only, so a lost phone exposes training data only.

### 6.5 UX (German UI, Freeletics-like)

| Screen | Content |
|---|---|
| **Heute** | Title (*Plan A · Ganzkörper*), ≈ 29 min, 6 Übungen; week progress (1/3); football chip; **Setup-Liste**; exercise list with thumbnail, sets × reps, load; big **Start**; *Verschieben / Überspringen*; sync status |
| **Aufwärmen** | 3 min, 4 moves, countdown, *Überspringen* |
| **Übung** | Start/end images alternating every 1 s; 2–3 cues; *Satz 2 von 3*; target reps + load (*16 kg*, *Grün · 2 Schritte*, anchor badge *Anker oben*); superset label (A1/A2); big **Satz erledigt** |
| **Satz eintragen** (bottom sheet) | Prefilled; reps ±; load ± only between real dumbbell steps / band levels / distance; RIR quick pick **0 · 1 · 2 · 3+**; *Speichern* |
| **Pause** | Big countdown (timestamp-based), **+30 s**, *Überspringen*, preview *Als Nächstes*; vibration + sound at 0 |
| **Umbau** | Changeover hint between supersets (*Hantel 1 auf 10 kg · Band wechseln: Grün → Gelb*), *Bereit* |
| **Fertig** | Duration, sets, volume, **neue Rekorde**; feedback: **Anstrengung 1–10**, **Muskelkater** (keiner/leicht/mittel/stark), **Schmerzen** with body location + side + severity; open flags asked (*Noch Schmerzen: Schulter rechts?*); sync status |
| **Einstufung** | Intro; per exercise ramp sets with the next load from the jump table; push-up max counter; plank stopwatch; result list *Startwerte* |
| **Koppeln** | QR/link opens with code prefilled; or type the code |
| **Quellen** | Image sources and licenses |

Technical: Screen Wake Lock during a run (re-acquired on `visibilitychange`); `navigator.vibrate([300,120,300])`
plus a WebAudio beep (AudioContext unlocked by the *Start* tap); touch targets ≥ 56 px; dark theme only (black,
white type, one accent); `lang="de"`. Limitation: if the app is backgrounded, the beep fires when it returns (timers
are timestamp-based, so the countdown is still correct); with the wake lock this is the exception.

---

## 7. Exercise images

### 7.1 Sources and storage

- **Primary:** free-exercise-db (`github.com/yuhonas/free-exercise-db`, Unlicense / public domain), pinned commit
  `c1909770434fa72c855a81faf0b5a65d6372da56`; images `exercises/<id>/0.jpg` (start) and `1.jpg` (end), 850 × 567 JPEG.
- **Fallback:** wger (exercise images CC BY-SA 4.0, attribution per image: author + link + license) — only where
  free-exercise-db has nothing.
- **Own photos:** two phone photos (start/end) uploaded in plan-man (*Übungen → Bilder*), resized in the browser to
  1024 px, license *eigene Aufnahme*.
- **Storage:** files on `/opt/appl/plan-man/data/fitness-media/<sha256>.jpg` (new read-write volume, backed up with
  `/opt/appl`), metadata in `fitness_media`. Seed images are committed to plan-man (`src/main/resources/fitness-seed/`,
  ≈ 70 files, ≈ 5 MB) and copied to the volume on startup if missing (`MediaSeeder`, idempotent by hash) — no
  third-party download at runtime, and the app never loads images from third-party servers.
- **Sources page:** plan-man *Übungen → Quellen* and the app's *Quellen* (`GET /api/fitness/sources`).

### 7.2 Mapping table (my exercise → image source)

Legend: ✅ matching image · ≈ usable template (different implement or setup; cue/anchor label in the app explains) ·
❌ gap. All free-exercise-db IDs below were checked against the pinned commit.

| Exercise (DE) | Pattern | Equipment | Image source (ID) | License | Match | Workaround |
|---|---|---|---|---|---|---|
| Goblet Squat | KNEE | 1 DB | fedb `Goblet_Squat` | Unlicense | ≈ kettlebell | Cue *Hantel senkrecht vor der Brust*; own photo later |
| Bulgarian Split Squat | KNEE | 2 DB, chair/sofa | fedb `Split_Squat_with_Dumbbells` (rear foot elevated) | Unlicense | ✅ | — |
| Reverse Lunge | KNEE | 2 DB | fedb `Dumbbell_Rear_Lunge` | Unlicense | ✅ | — |
| Step-up (Treppe) | KNEE | 2 DB, stair | fedb `Dumbbell_Step_Ups` | Unlicense | ≈ box | Setup *unterste Treppenstufe* |
| Squat to chair | KNEE (regression) | 1 DB, chair | fedb `Dumbbell_Squat_To_A_Bench` | Unlicense | ≈ bench | — |
| Split Squat (statisch) | KNEE (regression) | 2 DB | — | — | ❌ | Use `Dumbbell_Rear_Lunge` images with cue *Füße bleiben stehen*; own photo |
| Romanian Deadlift | HIP | 2 DB | fedb `Stiff-Legged_Dumbbell_Deadlift` | Unlicense | ✅ (cue: knees soft) | — |
| Single-leg RDL | HIP | 1 DB | fedb `Kettlebell_One-Legged_Deadlift` | Unlicense | ≈ kettlebell | — |
| Hip Thrust (Sofakante) | HIP | 1 DB, sofa | fedb `Barbell_Hip_Thrust` | Unlicense | ≈ barbell + bench | Cue *Schulterblätter auf der Sofakante, Hantel auf der Hüfte*; own photo recommended |
| Glute Bridge / Single-leg | HIP (regression/variation) | floor | fedb `Butt_Lift_Bridge`, `Single_Leg_Glute_Bridge` | Unlicense | ✅ | — |
| Floor Press | H_PUSH | 2 DB | fedb `Dumbbell_Floor_Press` | Unlicense | ✅ | — |
| Push-up | H_PUSH | floor | fedb `Pushups` | Unlicense | ✅ | — |
| Incline Push-up (Sofa) | H_PUSH (regression) | sofa | fedb `Incline_Push-Up` | Unlicense | ✅ | — |
| Feet-elevated Push-up | H_PUSH (progression) | stair | fedb `Push-Ups_With_Feet_Elevated` | Unlicense | ✅ | — |
| Band Chest Press | H_PUSH | band, anchor middle | fedb `Standing_Cable_Chest_Press` | Unlicense | ≈ cable | App shows *Anker Mitte, Rücken zur Tür* |
| One-arm DB Row | H_PULL | 1 DB, chair | fedb `One-Arm_Dumbbell_Row` | Unlicense | ≈ bench | Hand on chair seat |
| Bent-over Row | H_PULL | 2 DB | fedb `Bent_Over_Two-Dumbbell_Row` | Unlicense | ✅ | — |
| Band Row | H_PULL | band, anchor middle | fedb `Seated_Cable_Rows` | Unlicense | ≈ cable, seated | Standing variant: own photo; or keep seated on floor with anchor bottom |
| Kneeling Band Lat Pulldown | V_PULL | band, anchor top | fedb `Kneeling_High_Pulley_Row` | Unlicense | ≈ cable rope | Cue *Ellbogen zur Hüfte ziehen*; own photo recommended |
| Kneeling single-arm pulldown | V_PULL | band, anchor top | fedb `Kneeling_Single-Arm_High_Pulley_Row` | Unlicense | ≈ cable | — |
| Straight-arm Pulldown | V_PULL | band, anchor top | fedb `Straight-Arm_Pulldown` | Unlicense | ≈ cable | — |
| DB Shoulder Press | V_PUSH | 2 DB | fedb `Dumbbell_Shoulder_Press` | Unlicense | ✅ (seated on chair or standing) | — |
| Single-arm Shoulder Press | V_PUSH | 1 DB | fedb `Dumbbell_One-Arm_Shoulder_Press` | Unlicense | ✅ | — |
| Pike Push-up | V_PUSH (bodyweight) | floor | — | — | ❌ | wger candidate (verify in phase 1a, CC BY-SA); else own photo |
| Face Pull | PREHAB | band, anchor top | fedb `Face_Pull` | Unlicense | ≈ cable rope | Anchor label |
| External Rotation (Band) | PREHAB | band, anchor middle | fedb `External_Rotation_with_Band` | Unlicense | ✅ | Anchor label *Ellbogenhöhe* |
| External Rotation (side-lying DB) | PREHAB | 1 DB | fedb `External_Rotation` | Unlicense | ✅ | — |
| Band Pull-apart | PREHAB / warm-up | band | fedb `Band_Pull_Apart` | Unlicense | ✅ | — |
| Pallof Press | CORE | band, anchor middle | fedb `Pallof_Press` | Unlicense | ≈ cable | Anchor label |
| Plank | CORE | floor | fedb `Plank` | Unlicense | ✅ | — |
| Side Plank | CORE | floor | fedb `Side_Bridge` | Unlicense | ✅ | — |
| Dead Bug | CORE | floor | fedb `Dead_Bug` | Unlicense | ✅ | — |
| Bird Dog | CORE | floor | — | — | ❌ | wger candidate (verify), else own photo |
| Bodyweight Squat | WARMUP | — | fedb `Bodyweight_Squat` | Unlicense | ✅ | — |
| Arm Circles | WARMUP | — | fedb `Arm_Circles` | Unlicense | ✅ | — |
| World's Greatest Stretch | WARMUP | — | fedb `Worlds_Greatest_Stretch` | Unlicense | ✅ | — |
| Calf Raise (Treppe) | accessory | 1–2 DB, stair | fedb `Standing_Dumbbell_Calf_Raise` | Unlicense | ✅ | — |

**Gaps:** 3 real gaps (static split squat, pike push-up, bird dog) and 4 templates that should get own photos
(hip thrust on sofa, standing band row, kneeling band lat pulldown, goblet squat with dumbbell). Best workaround
overall: **own start/end photos** for these 7 (≈ 15 min with a phone + tripod); until then the templates/fallbacks
above. wger entries are only noted as candidates; they get checked (image present, license, author) in phase 1a.

---

## 8. LLM review (monthly)

### 8.1 Flow

1. **Job** `FitnessReviewJob`: cron `0 45 5 * * *` (daily, after the weekly review at 05:30); creates the review for
   the previous month on the 1st and retries a `FAILED` one daily for 7 days. `JobStatus` `fitness_review`.
2. **Aggregation** (`fitness.analytics`): month, current block, per-exercise trend, volume per muscle per week vs
   bounds, adherence, effort/soreness, pain flags, football weeks, equipment, eligible catalog, engine bounds,
   current templates (JSON, ≈ 8–15 k tokens).
3. **Call:** `AnthropicGateway.structured("claude-opus-5-5", "fitness-review", SYSTEM, content, FitnessReviewDraft.class,
   Effort.MEDIUM, 16000, 3 min)`. Cost ≈ $0.10–0.20/month.
4. **Validation** by the engine (`ReviewValidator`) → `validation_json` (errors per field, warnings).
5. **Notification** *Trainings-Review Februar bereit* → plan-man *Training → Review*: read, edit (form, live
   re-validation), **Freigeben** (only without errors) or **Verwerfen**. History of past reviews.
6. **Apply** on approval: new `fitness_block` (`origin REVIEW`) starting after the current block's deload (or *ab
   nächster Einheit*), templates/slots from the proposal, volume deltas applied, new exercises start `calibrating`
   (start load via variation `load_factor` or e1RM of the related exercise).
7. **Without LLM** (no key, billing, outage, discarded): at block end the engine creates the next block itself:
   same templates, stall-driven variation switches, volume rules (§ 4.8).

### 8.2 Prompt draft

```text
SYSTEM
You are a strength coach reviewing one month of home training for a single beginner lifter
(goal: muscle and strength, shoulder health; trains at home with adjustable dumbbells, tube bands with a
door anchor, chair, sofa edge, stair step, floor). You review data; you do not chat.

Rules you must follow:
- Use only exercise IDs from `catalog` (all of them are available with the current equipment).
- Keep the template structure: 2 templates (A, B), each 3 supersets of 2 exercises, each template contains
  exactly one PREHAB exercise; A and B together cover KNEE, HIP, H_PUSH, H_PULL, V_PUSH, V_PULL, PREHAB, CORE.
- Stay within `bounds` (sets per slot, rep ranges, weekly sets per muscle group, block length 4–6 weeks with the
  deload in the last week, session time limit).
- Never increase load on an exercise affected by an open pain flag; prefer a variation that relieves the location.
- Do not prescribe loads: the rule engine sets loads from the progression state. You choose exercises, sets,
  rep ranges, RIR targets and weekly volume changes.
- Prefer few changes: change an exercise only for a stall, a pain flag, boredom after ≥ 2 blocks, or a clear
  imbalance. Explain each change in one sentence.
- Write all free text in German (Austrian usage is fine), short and concrete, addressed with "du".
- If the data is too thin (fewer than 6 sessions), keep the current plan and say so.

USER
<month_data>{ … aggregated JSON … }</month_data>
Return the review as JSON matching the schema.
```

### 8.3 Output schema (Java record → JSON schema via the SDK; shown as JSON Schema)

```json
{
  "type": "object",
  "required": ["assessment", "nextBlock", "volumeChanges", "exerciseChanges", "rationale", "confidence"],
  "properties": {
    "assessment": {
      "type": "object",
      "required": ["summary", "highlights", "concerns"],
      "properties": {
        "summary":    { "type": "string", "maxLength": 700 },
        "highlights": { "type": "array", "items": { "type": "string" }, "maxItems": 5 },
        "concerns":   { "type": "array", "items": { "type": "string" }, "maxItems": 5 }
      }
    },
    "nextBlock": {
      "type": "object",
      "required": ["weeks", "templates"],
      "properties": {
        "weeks": { "type": "integer", "minimum": 4, "maximum": 6 },
        "templates": {
          "type": "array", "minItems": 2, "maxItems": 2,
          "items": {
            "type": "object",
            "required": ["code", "slots"],
            "properties": {
              "code": { "enum": ["A", "B"] },
              "slots": {
                "type": "array", "minItems": 6, "maxItems": 6,
                "items": {
                  "type": "object",
                  "required": ["supersetGroup", "pattern", "exerciseId", "sets", "repMin", "repMax", "rirTarget"],
                  "properties": {
                    "supersetGroup": { "type": "integer", "minimum": 1, "maximum": 3 },
                    "pattern": { "enum": ["KNEE", "HIP", "H_PUSH", "H_PULL", "V_PUSH", "V_PULL", "PREHAB", "CORE"] },
                    "exerciseId": { "type": "string" },
                    "sets": { "type": "integer", "minimum": 1, "maximum": 4 },
                    "repMin": { "type": "integer", "minimum": 5, "maximum": 25 },
                    "repMax": { "type": "integer", "minimum": 6, "maximum": 30 },
                    "rirTarget": { "type": "integer", "minimum": 0, "maximum": 4 }
                  }
                }
              }
            }
          }
        }
      }
    },
    "volumeChanges": {
      "type": "array",
      "items": {
        "type": "object",
        "required": ["muscleGroup", "weeklySetsDelta", "reason"],
        "properties": {
          "muscleGroup": { "enum": ["CHEST","LATS","UPPER_BACK","FRONT_DELTS","SIDE_REAR_DELTS","ROTATOR_CUFF","TRICEPS","BICEPS","QUADS","GLUTES","HAMSTRINGS","CALVES","CORE"] },
          "weeklySetsDelta": { "type": "integer", "minimum": -2, "maximum": 2 },
          "reason": { "type": "string" }
        }
      }
    },
    "exerciseChanges": {
      "type": "array",
      "items": {
        "type": "object",
        "required": ["templateCode", "fromExerciseId", "toExerciseId", "reason"],
        "properties": {
          "templateCode": { "enum": ["A", "B"] },
          "fromExerciseId": { "type": "string" },
          "toExerciseId": { "type": "string" },
          "reason": { "type": "string" }
        }
      }
    },
    "rationale": { "type": "string", "maxLength": 1500 },
    "confidence": { "enum": ["low", "medium", "high"] }
  }
}
```

### 8.4 Validation by the rule engine

| Check | Error / warning |
|---|---|
| Every `exerciseId` exists, is active and all its required capabilities are owned and active | error |
| Exercise pattern = slot pattern; each template has 3 supersets × 2, exactly one PREHAB; A ∪ B covers all 8 patterns | error |
| Sets, rep ranges, RIR within bounds; `repMin < repMax` | error |
| Weekly sets per muscle group after applying `volumeChanges` within [min, max] | error |
| Estimated session duration ≤ `session_minutes + 2` | error |
| Exercise loads a location with an open pain flag (severity ≥ 2) and does not relieve it | error |
| `exerciseChanges` consistent with the templates | warning (templates win) |
| More than 3 exercise changes in one block | warning |
| `confidence: low` | warning, shown prominently |

The edit form uses the same validator (server-side on each change, `fetch` + fragment). *Freigeben* is disabled while
errors remain. The approved (possibly edited) JSON is stored in `edited_json`; the raw model output is kept.

---

## 9. Deployment

### 9.1 plan-man changes

- `docker-compose.yml`: volume `./data/fitness-media:/data/fitness-media`, env `PLANMAN_FITNESS_MEDIA_DIR`;
  second router for the app host:
  ```yaml
  - "traefik.http.routers.planman-fitness.rule=Host(`training.altenburger.io`) && (PathPrefix(`/api/fitness/`) || PathPrefix(`/media/fitness/`))"
  - "traefik.http.routers.planman-fitness.entrypoints=websecure"
  - "traefik.http.routers.planman-fitness.tls.certresolver=myresolver"
  - "traefik.http.routers.planman-fitness.middlewares=internal-only@file,strip-remote-headers@file,sts-header@file"
  - "traefik.http.routers.planman-fitness.service=planman"
  - "traefik.http.routers.planman-fitness-pair.rule=Host(`training.altenburger.io`) && Path(`/api/fitness/devices/pair`)"
  - "traefik.http.routers.planman-fitness-pair.middlewares=internal-only@file,strip-remote-headers@file,ratelimit-auth@file,sts-header@file"
  - "traefik.http.routers.planman-fitness-pair.service=planman"
  ```
- `application.properties`: `planman.fitness.review-cron`, `planman.fitness.review-model=claude-opus-5-5`,
  `planman.fitness.media-dir`, `planman.fitness.min-app-version`.
- Jenkinsfile fix (§ 1.3) in phase 0.

### 9.2 fitness-app stack (`/opt/appl/fitness-app/`)

```yaml
# Training app (doc/fitness in plan-man): static PWA. Source: Forgejo michael/fitness-app; the Jenkins job
# fitness-app builds dist/ into ./site and recreates the container. API + media are routed to plan-man.
services:
  fitness-app:
    image: nginxinc/nginx-unprivileged:<version>-alpine@sha256:<digest>   # Renovate keeps it current
    container_name: fitness-app
    user: "101:101"
    read_only: true
    tmpfs: [/tmp]
    security_opt: [no-new-privileges:true]
    cap_drop: [ALL]
    mem_limit: 64m
    volumes:
      - ./site:/usr/share/nginx/html:ro
      - ./nginx.conf:/etc/nginx/conf.d/default.conf:ro
    labels:
      - "traefik.enable=true"
      - "traefik.http.services.fitness-app.loadbalancer.server.port=8080"
      - "traefik.http.routers.fitness-app.rule=Host(`training.altenburger.io`)"
      - "traefik.http.routers.fitness-app.entrypoints=websecure"
      - "traefik.http.routers.fitness-app.tls.certresolver=myresolver"
      - "traefik.http.routers.fitness-app.middlewares=internal-only@file,strip-remote-headers@file,sts-header@file"
    healthcheck:
      test: ["CMD", "wget", "-qO-", "http://127.0.0.1:8080/healthz"]
    restart: unless-stopped
    networks: [dockernet]
```

`nginx.conf`: SPA fallback to `index.html`, `Cache-Control: no-cache` for `index.html`, `sw.js`,
`manifest.webmanifest`; `immutable` for `/assets/*`; CSP + `Permissions-Policy: screen-wake-lock=(self)`; `/healthz`.
`./site/` is git-ignored in `/opt/appl` (like `plan-man/docker/plan-man.jar`).

The longer router rules of plan-man's `planman-fitness*` routers win over the app's `Host()` rule (Traefik priority by
rule length), like `kids-dashboard-api`.

### 9.3 Jenkins (Forgejo `michael/fitness-app`)

```groovy
pipeline {
  agent any
  triggers { pollSCM('*/5 * * * *') }
  options { disableConcurrentBuilds(); timeout(time: 20, unit: 'MINUTES') }
  stages {
    stage('Test and build') {
      steps {
        sh 'docker run --rm -v "$PWD":/src -v fitness-app-npm:/root/.npm -w /src node:22-alpine sh -c "npm ci && npm test && npm run build"'
      }
    }
    stage('Deploy') {
      when { branch 'main' }
      steps {
        sh '''for i in $(seq 1 60); do [ -e /opt/appl/.git/git-pull-in-progress ] || break; sleep 10; done
              [ ! -e /opt/appl/.git/git-pull-in-progress ]'''
        sh 'rsync -a --delete dist/ /opt/appl/fitness-app/site/'
        sh 'docker compose -f /opt/appl/fitness-app/docker-compose.yml -p fitness-app up -d'
        sh '/opt/appl/fitness-app/.healthcheck'
      }
    }
  }
}
```

The node image is pinned by digest in the Jenkinsfile (Renovate). Static files are swapped atomically enough for
nginx (`rsync --delete`, then the service worker update flow handles clients).

### 9.4 Homelab chores (part of phase 1e)

Pi-hole custom DNS `training.altenburger.io`; `ARCHITECTURE.md` (diagram node + Service Inventory) and `README.md`
per `/opt/appl/.claude/CLAUDE.md`; Prometheus blackbox probe for `https://training.altenburger.io/healthz`; Grafana
job-health alert covers `fitness_review`; plans: `plans/fitness.md` row in `master-plan.md` with the dated 30-day check.

### 9.5 Backups

| Data | Where | Covered by |
|---|---|---|
| All fitness tables | MariaDB `plan-man` | existing dumps → restic |
| Images | `/opt/appl/plan-man/data/fitness-media` | Backrest (`/opt/appl` source) |
| Seed images | plan-man repo | git |
| App | Forgejo repo + `/opt/appl/fitness-app/site` (rebuildable) | Forgejo dump |
| Not yet synced logs | phone IndexedDB only | accepted risk; sync status visible |

---

## 10. Phases, milestones, effort

Effort in person-days (pd) of focused build sessions; rough.

| Phase | Content | Effort | Milestone |
|---|---|---|---|
| **0 — Prep** | Jenkinsfile fix (deploy only `master`, run `check`); buy equipment; enter band values; own photos for gaps (can wait); ArchUnit dependency | 0.5 pd | Branch pushes no longer deploy |
| **1a — Catalog & equipment** | Changelog 1_43, entities, seed CSVs, media seeder + endpoint, plan-man *Ausrüstung* and *Übungen* pages, sources page | 3 pd | Catalog editable, images served |
| **1b — Engine core** | Load models, scheduler (rolling queue, football, pause), generator + ordering + time cap, double progression, basic pain rule (severity → regress/drop), assessment evaluation; golden tests T1–T4, T7–T14, T17–T23 | 3.5 pd | All engine tests green |
| **1c — API + devices** | Changelog 1_44/1_46, controllers per `openapi.yaml`, contract test, device pairing + security chain, `SessionCompleted` → `workout`, football port, Traefik routers | 2 pd | `curl` with a device token plays the API |
| **1d — Training app** | Svelte PWA: pairing, *Heute*, player (warm-up, exercise, log sheet, rest, changeover), finish + feedback, assessment, offline (IndexedDB, media cache, outbox, background sync), wake lock, vibration/sound | 4 pd | Full session offline on the phone, synced afterwards |
| **1e — Deploy & plan-man *Plan* page** | Forgejo repo, Jenkins job, compose stack, DNS, probe, docs (ARCHITECTURE, README, plans), *Plan* tab (week, football toggle, upcoming sessions, devices), reminder rule | 1.5 pd | **M1: assessment done, first block generated, sessions logged for 2 weeks** |
| **2 — Analytics, stall, deload** | *Fortschritt* tab (e1RM trends, volume per muscle/week vs bounds, adherence, PRs), stall ladder + ceiling + technique, volume adjustment, planned + early deload, full pain-flag follow-up; tests T5, T6, T15, T16 | 4 pd | **M2: first deload played, stall handled automatically** |
| **3 — LLM review** | Changelog 1_45, aggregation, gateway call, validator, *Review* tab (view/edit/approve/discard/history), apply → next block, notifications; tests T24, T25 + validator suite | 2.5 pd | **M3: first monthly review approved and applied** |
| **Check** | 30-day usage check after M1: **pass** = ≥ 2 logged sessions/week in 3 of 4 weeks (paused weeks excluded). Fail → remove app stack, keep data, entry in DISMISSED.md. Then remove the Freeletics chip (D2b) | — | dated item in `master-plan.md` |

Total ≈ 21 pd. Phases 1a–1e are the MVP; use it for 2 weeks before phase 2.

---

## 11. Risks and open points

| Risk / open point | Mitigation |
|---|---|
| **Band values are nominal** (tube tension depends on stretch; colours, handles, anchors unknown until delivery) | Progression is driven by reps/RIR, not kg; values and ladder editable; distance steps absorb gaps; check D8 placeholders on delivery |
| **RIR estimates of a beginner** are unreliable | Conservative RIR targets in weeks 1–2; assessment ramp capped at 4 sets; miss rule needs 2 sessions before a load-down |
| **30-minute cap limits volume** | Supersets; rounds before new exercises; volume bounds sized for 30 min; review may propose swaps, not longer sessions |
| **Big relative jumps at light dumbbell steps** (2.5 → 3.5 kg = +40 %) | Reps after a step-up computed from e1RM, not reset blindly; band/bodyweight alternatives for very light movements (prehab) |
| **Door anchor safety** | Setup cue: anchor on the hinge side, door closes away from you, door locked; check carabiners |
| **Image quality / templates** (cable vs band, kettlebell vs dumbbell) | Cues + anchor label; own photos for 7 exercises |
| **Jenkins deploys on any branch push** (§ 1.3) | Phase 0 before anything is pushed |
| **Jenkins skips tests for plan-man** | Phase 0: `check` in the pipeline; until then run `./gradlew check` locally before pushing |
| **No full-context test in plan-man** (bean wiring) | `@Autowired` on two-constructor beans; watch `docker logs plan-man` after deploy; consider one `@SpringBootTest` smoke test with Testcontainers MariaDB (like kids-dashboard) |
| **Health data sent to Anthropic** (pain flags, effort) | Same category as the existing weekly review; only aggregates, no names |
| **Timer while the app is in the background** | Wake lock; timestamp-based timers; beep on return; documented limitation |
| **Lost phone** | Revoke the device in plan-man; token is fitness-only |
| **Logs only on the phone until sync** | Visible sync status; prefetch + outbox; plan-man reachable via Headscale anywhere |
| **Usage** (DISMISSED pattern: unused stacks get removed) | 30-day check; the app replaces Freeletics, so there is a real daily-use path |
| **`AnthropicGateway` lives in `service.health`** | Acceptable dependency; optional later refactor to a shared `ai` package |
| Open: which stair step / chair for Bulgarian split squat and step-ups (height) | Asked during assessment setup (*Ausrüstung → Haushalt*) |
| Open: mat available? | Assumed yes (*Boden/Matte*) |
