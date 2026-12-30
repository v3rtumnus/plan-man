# Fitness module (plan-man) + training app — implementation plan

Status: final (2026-12-13); phase 0 done and deployed (2026-12-13); phase 1a deployed (2026-12-14, see *Phase 1a:
as built*); phase 1b deployed (2026-12-14, see *Phase 1b: as built*); football prehab addendum built on branch
`fitness-plan` and deployed (2026-12-14, see *Phase 1b addendum*); phase 1c deployed (2026-12-16, see
*Phase 1c: as built*); phases 1d and 1e deployed (2026-12-18, Jenkins #76; see *Phase 1d: as built so far* and *Phase 1e: as
built so far*); phase 2a built 2026-12-20 (see *Phase 2a: as built*); phase 2b-1 progress parts built 2026-12-30 (see
*Phase 2b-1: as built so far*); next: M1, the rest of 2b-1, then phase 2b-2 after the gate D23.

| File | Content |
|---|---|
| `doc/fitness/IMPLEMENTATION_PLAN.md` | this plan |
| `src/main/resources/static/fitness/openapi.yaml` | API contract app ↔ plan-man (OpenAPI 3.1), checked by the contract test |
| `doc/fitness/prototypes/index.html` | entry point of the clickable prototypes (training app, plan-man pages, sources) |

---

## Implementation plan

Effort in person-days (pd), rough. One phase per session, each ends with a review before the next starts.

| Phase | Content | Effort | Milestone |
|---|---|---|---|
| **0 — Prep** | Jenkinsfile fix (deploy only `master`, run `check`); ArchUnit dependency; order the equipment (user) | 0.5 pd | Only `master` deploys; tests gate the deploy |
| **1a — Catalog & equipment** | Changelog 1_43, entities, seed CSVs (37 exercises, tracks, unlock rules), media seeder + endpoint, **figure renderer** (Java port of `prototypes/tools/figures.mjs`, SVG into `fitness_media`, golden-file test per figure), plan-man *Programm* (A/B + tracks with progress bars) and *Einstellungen* (equipment, bands) pages, sources page | 4 pd | Catalog editable, every exercise has both images |
| **1b — Engine core** | Load models (incl. hold timer progression), scheduler (rolling queue, football, pause), generator + ordering + time cap, double progression, unlock rules + track progress, basic pain rule (severity → regress/drop), assessment evaluation; golden tests T1–T4, T7–T14, T17–T23, T26, T27, T31 | 3.5 pd | All engine tests green |
| **1c — API + devices** | Changelog 1_46/1_48, controllers per `openapi.yaml`, contract test, device pairing + security chain, `SessionCompleted` → `workout`, football port, Traefik routers | 2 pd | `curl` with a device token plays the API |
| **1d — Training app** | Svelte PWA: pairing, *Heute*, player (warm-up, exercise, log sheet, rest, changeover), finish + feedback, assessment, offline (IndexedDB, media cache, outbox, background sync), wake lock, vibration/sound; **animated exercise figures** (§ 7.4: 3D spike first, then all 45 exercises) | 5.5–6.5 pd | Full session offline on the phone, synced afterwards |
| **1e — Deploy & plan-man *Woche* page** | Forgejo repo, Jenkins job, compose stack, DNS, probe, docs (ARCHITECTURE, README, plans), sidebar section *Training*, *Woche* (week, football toggle, next session, recent adjustments), devices + schedule on *Einstellungen*, reminder rule | 1.5 pd | **M1: assessment done, first block generated, sessions logged for 2 weeks** |
| **2a — Deload, stall, block rollover** (built 2026-12-20, no usage data needed) | Planned deload in the last block week, next block by the rules (same plans) after it, stall ladder below the ceiling (range → harder variation → technique → review topic), records during deloads; *Programm*: plan A/B cards and per-track status with progress bars; tests T6, T15, T31 | 1 pd | Live before week 6 of block 1 |
| **2b-1 — Progress, loaded end rungs** (no usage data needed) | *Fortschritt* page (steps per exercise, *Trainingslevel*, strength per movement with a curve per exercise, milestones, weeks and streak), personal records in the log result; app result card (new steps, records, level); loaded end rungs (single-leg hip thrust with a dumbbell, Bulgarian split squat and single-leg RDL with 2 dumbbells) | 1.5 pd | Live during block 1 |
| **2b-2 — Volume, early deload** (gate D23 in the homelab master plan, ~2027-01-10) | Volume per muscle/week vs bounds and its adjustment, early deload, full pain-flag follow-up; thresholds checked against the first logs; tests T5, T16 | 1.5 pd | **M2: first deload played, stall handled automatically** |
| **3 — LLM review** | Changelog 1_47 (review + review changes), block aggregation, gateway call, per-change + combined validator, *Review* page (tick change by change, own edits as changes, discard, history), apply → next block, deload-week trigger, notifications; tests T24, T25, T28–T30 + validator suite | 3 pd | **M3: first block review approved and applied** |
| **Check** | 30-day usage check after M1: **pass** = ≥ 2 logged sessions/week in 3 of 4 weeks (paused weeks excluded). Fail → remove app stack, keep data, entry in DISMISSED.md. (The Freeletics parts went in D20.) | — | dated item in `master-plan.md` |

Total ≈ 24–25 pd. Phases 1a–1e are the MVP; use it for 2 weeks before phase 2.

### Phase 1a: as built (2026-12-14)

Differences from this plan, decided while building:

- **Equipment rows** are created in Java on first use (`EquipmentService`), not by a changeset for `michael`:
  BRAINGAIN 24 kg (15 steps), TheraBand 3 m Grün 2.3 / Blau 3.2 / Schwarz 4.4 kg, mat, chair, sofa edge, stair
  step active; door anchor, pull-up bar, suspension trainer inactive (D15). Works for any user without a migration.
- **Extra columns**: `fitness_equipment.sort`, `.grip_labels_de` (*normal / kurz / sehr kurz*, editable);
  `fitness_band_level.sort` instead of `rank` (`RANK` is a window function name; `sort` as elsewhere); `fitness_band_level_member.strands`
  (1 = single, 2 = doubled); surrogate `id` on `fitness_dumbbell_step` and `fitness_variation`.
- **Long text** (`cues_de`, `figure_json`, `unlock_rule_json`) is `CLOB` in the changelog (LONGTEXT on MariaDB).
- **Bulgarian split squat unlock** follows T27 (11.5 kg, one dumbbell, 12 reps, RIR ≥ 1), not the prototype.
- **Band colour edits** re-rendered only the band figures (`BandsChanged` → `MediaSeeder`); gone with the 2D figures
  in 1d.
- **Not built yet**: *+ Übung* and own photo upload (later, when wanted). The A/B cards and track progress bars came
  with phase 2a.
- `free-exercise-db` *Split_Squats* is a jumping split squat in the photos; kept, replace with an own photo if it
  bothers.

### Phase 1b: as built (2026-12-14)

Package `fitness.engine`: pure Java (ArchUnit: `java..` and Lombok's class-retention `@Generated` only), facade
`Engine.upcoming(input, today)` / `Engine.applyLog(input, served, log)`; no persistence, nothing calls it yet (1c).
Golden tests run on the real seed CSVs (`EngineFixture`), not JSON fixtures. Differences from this plan:

- **Covered**: T1–T4, T7–T14, T17–T20, T22, T23, T26, T27, T31, plus T5 (ceiling → technique → harder variation,
  built early because the hold path needs the same switch). **T21** (idempotent log) moves to 1c, it is an API
  property. T12 "flag in review input" and T14 "notification" become engine events here; delivery is 1c/1e.
- **Ordering**: the lead superset (lowest main group) stays first; then the cheapest order by re-dials, place changes
  and a penalty per main superset placed after a secondary one. Pure cost would put the shoulder press or floor press
  first, contrary to T19 and the § 4.5 example.
- **Non-preferred days** are suggested only if they don't cost a preferred day (next preferred day still ≥ 2 days
  later), or if the preferred days left in the week can't reach the target; never once the week target is reached.
  This is how T9 (*Fällt aus* → Monday) and the § 4.3 pseudo-code fit together.
- **Push-up test rules** (incline → push-up → feet elevated, pike) are checked only in the session that ran the test,
  else every log would announce them again.
- **Default plans** fall back to the hardest eligible lower rung when equipment is missing; if that breaks the pairing
  rule, the first exercise of the superset goes further down (no chair: Bulgarian → split squat next to the row).
- **Exercises without state** start at the step nearest 8 kg (one dumbbell) or 5 kg (two; ties go lighter), lowest band at grip 1,
  calibrating with a notice. Pain swaps to an alternative use its own state if it has one, else the original load
  scaled by the edge's load factor, then one step lighter.
- **Current rungs** of tracks without a template slot (`PULLDOWN`, `PUSH_UP`) are an input map `trackRungs`
  (stored in 1c). The pulldown rung is warm-up only; it does not progress from logs yet (warm-up isn't logged).
- **Enums** `MovementPattern`, `ExerciseLoadModel`, `Laterality`, `BandHold`, `VariationKind` moved from
  `catalog.entity` to `engine` (the engine must not see JPA).
- **Not yet**: stall ladder below the ceiling (T6), deload, volume, PRs (phase 2); the pain flag's planned
  follow-up beyond "still painful?" (phase 2).

### Phase 1b addendum: football prehab (2026-12-14, D17)

Literature check of the A/B format before 1c (full-body vs split, frequency, per-session volume, supersets, RIR, bands,
concurrent training): the format holds. Gaps found: no football injury prevention, and chest/triceps at 3 sets a week
when only 2 sessions happen (left to the block review). Built:

- **Changelog 1_45** with its own CSVs in `fitness/1_45/` (1_44 is the meal-capture change of the same day; the
  1_43 seed files are checksummed by `loadData` and must not change). Tracks *Fußball · Beinbeuger* (`NORDIC`: half
  range with a chair to catch, 4–8 → Nordic curl 3–6 → with pull-back, 2–5) and *Fußball · Adduktoren* (`ADDUCTOR`:
  knee on the sofa 15–30 s → foot on the sofa 15–30 s → dynamic adduction 4–10 per side). Muscle group `ADDUCTORS`.
  Alternative edges: Nordic → glute bridge (relieves KNEE), Copenhagen → side plank (relieves HIP).
- **Plans:** A superset 3 = hip thrust + Copenhagen plank (short); B superset 2 = shoulder press + Nordic curl (half
  range), so each plan keeps exactly one PREHAB exercise. The band external rotation is a warm-up item while no plan
  has it (warm-up 3½ min). *Einstufung A* tests the Copenhagen hold instead of the plank.
- **Ceiling for bodyweight and holds:** the harder rung comes first, the technique ladder only when there is none;
  dumbbells and bands keep technique first (T5). A Nordic curl cannot pause at the bottom. The last Nordic rung still
  falls back to the technique ladder (slow lowering is a real cue there).
- **Pain by muscle:** HIP also matches exercises whose main muscle is HAMSTRINGS or ADDUCTORS, KNEE matches
  HAMSTRINGS (kneeling), whatever the pattern. Exercises with a main leg muscle count as legs the day before football
  (−1 round, RIR 3, no progression).
- **Figures:** 6 own figures and a `chair` prop in both renderers.

### Phase 1c: as built (2026-12-16)

API, devices and the planning/logging tables. `curl` with a device token plays a session end to end (smoke test on
a scratch MariaDB 13.1.2 with the prod schema, changelog rows and catalog: pair → `/me` → next session → start →
log 201 → same log 200 → week → upcoming; workout booked).

- **Changelog 1_46** (15 tables + `workout.fitness_session_id`, unique) and **1_48** (`fitness_device`,
  `fitness_pairing_code`). Additions to § 3: `fitness_profile` (push-up max), `fitness_track_state` (current rung per
  track), `fitness_unlocked_rung`; session columns `fixed_date`, `started_at`, `done_on`, `client_request_id`,
  `skip_reason`; log `result_json` (a repeated post gets the stored answer, T21); pain flag `since_date`; personal
  record `amount` + `load_text` (`value` is an H2 keyword; no entity before phase 2). The `workout` change has a
  `tableExists` precondition (MARK_RAN) because the fitness H2 tests build only the fitness tables.
- **Planning** (`fitness.planning`): the engine runs on every read that needs the queue; sessions are upserted by
  sequence number, `planVersion` rises only when the plan JSON changes, a started session keeps its plan. Skip and
  reschedule work on the next session only (422: past date, > 60 days, or no rest day after the last session).
  A football week equal to the default deletes its row.
- **Devices** (`fitness.device`): 8-character codes (no 0/O/1/I), 10 minutes, one use; 32-byte token, only SHA-256
  stored; last seen written at most hourly or on a new app version. Own security chain `@Order(0)` for
  `/api/fitness/**`: stateless, pairing open, everything else `ROLE_FITNESS_DEVICE`; 401/403 as problem+json. The plan-man
  login does not open the API, the token opens nothing else.
- **Pairing UI** is a card *Training-App* on *Einstellungen* (code, link `…/#pair=CODE`, device list, *Widerrufen*),
  not a separate page; the QR code was added in 1d.
- **Version check**: `X-Fitness-App-Version` missing → 400, older than `planman.fitness.min-app-version` → 426.
- **Health bridge** (`service.health.FitnessHealthBridge`): `SessionCompleted` → one STRENGTH workout per session
  (effort ≤ 4 LIGHT, 5–7 MEDIUM, ≥ 8 HARD; kcal from body weight); push-up test → `PUSH_UPS` measurement source
  `FITNESS` unless the day has one; football and pause calendars for the engine. New `WorkoutType.STRENGTH`
  (*Krafttraining*).
- **Contract**: `openapi.yaml` moved to `src/main/resources/static/fitness/`; `networknt` validator instead of the
  Atlassian one (Jackson 3, OpenAPI 3.1). `FitnessApiControllerTest` checks every response it produces and that
  all 13 operations are mapped; `FitnessApiFlowTest` plays assessment → block → regular sessions on H2.
- Reps and seconds of UNILATERAL and ALTERNATING exercises are per side (10 = 10 left + 10 right); the contract says so.
- Not done here: Traefik routers and the Pi-hole entry for `training.altenburger.io` (§ 9.1) go live with the app
  in 1e; the API is not reachable from outside plan-man until then.

### Phase 1d: as built so far (2026-12-17)

- **App** (`~/src/fitness-app`, git, no remote until 1e): Svelte 5 + Vite 8 + TypeScript, vite-plugin-pwa
  (injectManifest, own `sw.ts`, classic-script service worker), `idb`. Dependencies pinned, at least 14 days old,
  installed with `--ignore-scripts`. Bundle 36 kB gzip, service worker 10 kB.
- **Player** is a pure state machine (`src/lib/player/machine.ts`, unit-tested): warm-up, exercise, log sheet, rest,
  changeover, finish; rest timers and warm-up items run from timestamps, so a reload or a locked phone keeps the
  time. The running session sits in IndexedDB after every step. Holds: countdown (MAX_HOLD stopwatch), UNILATERAL
  holds once per side, the weaker side is logged. Load steps only between real dumbbell steps, band levels, grips.
- **Offline**: app shell precached, media cache-first (`media-v1`, 400 entries, 180 days), queue of 3 sessions,
  week and open pain flags in IndexedDB; the log goes to an outbox (backoff 5 s doubling to 10 min, permanent 4xx
  kept for *Erneut senden*) and is flushed on start, `online`, visibility, every 60 s and by Background Sync.
  The first service worker install claims the page at once (offline right after pairing); updates wait for
  *Neu laden* and never interrupt a session.
- **CSP** lives in `deploy/nginx.conf` (§ 9.2) and `vite preview` sends the same header, so the e2e test runs under
  it. No inline `style` attributes (utility classes, `style:` directives).
- **e2e** (`e2e/offline-session.spec.ts`, Playwright 1.65.2): pair, wait for the media cache, go offline, reload,
  play the whole session (warm-up, sets, ramp log, holds, rests, changeover), finish, go online, see it synced.
  Green against a scratch plan-man (MariaDB copy of the prod schema and seed, no user data) for both assessment
  sessions and two regular sessions. It runs inside the preview container's network: the service worker needs a
  secure context (`localhost`).
- **plan-man** for 1d: QR code of the pairing link on the *Training-App* card (`io.nayuki:qrcodegen` 1.8.0, inline
  SVG, `PairingQr`). **Per-user lock**: the app's first requests come in parallel and two of them both created the
  schedule settings (duplicate key, 500). `PlanningService.lockUser` (`SELECT … FROM user_profile … FOR UPDATE`) is
  now the first statement of every write path (`FitnessAppService` methods, `context()`, `settings()`); taken later
  it deadlocked against the shared locks of foreign-key inserts. `FitnessApiFlowTest.parallelFirstRequestsOfOneUser`.
- **Animated figures** (§ 7.4, the user picked 3D on 2026-12-17): renderer in `tools/figures3d/` (Blender 4.5 LTS
  headless in Docker, MakeHuman CC0 body and clothes via MPFB2, IK-posed, Cycles CPU, see its README). All 45
  exercises: 40 animations (WebM VP9, 720 × 480, 30–150 kB) with start and end still, 5 holds as one still. A full
  render takes 5–6 h on 4 CPUs (4 s a frame with the fast denoiser), run detached and resumable. Output committed in
  `fitness-seed/animations/`.
- **plan-man for the figures**: changelog 1_49 (`fitness_media.kind` STILL/ANIMATION; `fitness_exercise`
  `figure_start_id`, `figure_end_id`, `animation_id`, `figure_review` PENDING/ACCEPTED/UNCLEAR; `figure_json`
  dropped). `MediaSeeder` stores the figure set; a changed file sets the review back to PENDING. *Programm → Übung*
  plays the animation with **Passt / Unklar**; *Programm* marks unchecked ones (*3D prüfen*). Until *Passt* the app
  gets the old images; after it the figure stills and the animation, and the stills replace an own 2D figure (photos
  stay as the second view). An exercise without any image gets the figure stills at once (new installs). Java
  `FigureRenderer`, the 2D pose JSONs, `BandsChanged` and `figureColours` are gone. API contract 0.2.0:
  `images[].position` gains `ANIMATION` (at most 3 entries); `/media/fitness/` serves `.webm` with range requests.
- **App for the figures**: `Media.svelte` plays the `ANIMATION` entry (muted loop, start still as poster, tap pauses);
  with `prefers-reduced-motion` start and end side by side. The service worker slices cached videos for range
  requests (`workbox-range-requests`; Safari plays only 206 responses).
- **Clip review (2026-12-18)**, every clip checked frame by frame: all band clips had a still band, because an
  animation render does not pass the `frame_change_post` band update to Cycles. `render.py` now renders frame by
  frame (`frame_set` + still per frame, resumable). Step-up: the foot cut through the step edge (IK targets move in
  straight lines between keys), now separate lift and trail poses. Band overhead pulldown ended behind the head, now
  in front of the upper chest as the cue says. A black stripe on the door frame (coplanar faces, top bar
  shortened). Incline push-up, bent-over row and Pallof press camera and pose fixes. 11 clips re-rendered.

### Phase 1e: as built so far (2026-12-17)

- ***Woche*** (`/training/week`, `TrainingWeekController`; `/training` opens it): the seven days from the API's week
  (done, suggested, football with the played/cancelled answer, day before football hatched, Pause), *x von y*,
  previous/next week. *Fußball diese Woche* switch and weekday (the same per-week override as the app). Next session
  with notices, exercises (sets, load), *In der App starten*, **Verschieben** (date) and **Überspringen** (reason
  OTHER), then the next three. ***Letzte Anpassungen***: the last 8 `fitness_engine_event` messages.
- ***Zeitplan*** card on *Einstellungen*: sessions per week 2–4 (minimum follows as 2), 25–45 min, usual football
  day or none, preferred days, reminder on/off and time. A changed usual football day leaves per-week overrides
  alone.
- **Reminder *Training heute*** (D10): rule type `HEALTH_TRAINING` (changelog 1_50, notification_rule row). It runs
  in the hourly job: people with reminders on, no Pause, the next session suggested for today, after the reminder
  time. It counts towards the two health pushes a day (`HEALTH_` prefix). Once the session is done the open
  notification is marked read. Fitness exposes it through the port `fitness.events.TrainingReminders`; the
  evaluator lives in `service.health`. The tap opens *Woche*.

- **Homelab (2026-12-18, live):** stack `/opt/appl/fitness-app` (nginx-unprivileged, `./site` gitignored),
  Forgejo `michael/fitness-app` (public on the internal Forgejo, like `kidslaptop`), Jenkins job `fitness-app`
  (polls `main`; Jenkins has no Node, so `npm ci --ignore-scripts`, `check`, `test` and `build` run in a
  digest-pinned `node:22-alpine` container that mounts the host path of the workspace; then `dist/` is copied
  into `site/` and stale files removed). plan-man routers `planman-fitness` and `planman-fitness-pair` as in
  § 9.1, the pair router with `priority=1000` (its rule is shorter, so without it pairing would bypass
  `ratelimit-auth`). Pi-hole `dns.hosts` entry, blackbox probe `fitness-app:8080/healthz`, `tls-expiry`
  target. The `fitness_review` job alert (§ 9.4) comes with phase 3. Renovate watches only the homelab repo:
  the Node digest in the app's Jenkinsfile is updated by hand.

### Phase 1d follow-up: as built (D18)

- Changelog 1_51 with its own seed folder `fitness/1_51`: exercise and track rows are upserted (`loadUpdateData`; columns
  missing from the CSV, such as the figure review and the image links, stay), the requirements of the listed
  exercises are deleted and loaded again as a set, muscles and variations are added. `EngineFixture` merges later seed
  folders the same way (a later row replaces the earlier rows with the same key).
- Renderer: `chair_edge()` places the chair where the sofa edge was (seat 4 cm higher, 44 cm wide: hands closer
  together on the incline push-up); `Follow` moves a prop with a point every frame (the towel under the heels).
  Re-rendered: the 7 chair exercises and the 3 sliding leg curls. A changed clip sets the exercise's review back to
  unchecked (*3D prüfen*): until *Passt* the app shows the plain images (`image_start`, `image_end`) and no
  animation.

### Coach review follow-up: as built (D19)

- Changelog 1_52 (`fitness/1_52`): goblet squat and RDL 8–15 reps. Changelog 1_53 (`fitness/1_53`): track `CALF`
  (*Verletzungsschutz · Waden*), 11 exercises (ids 49–59: leg swing; three calf raises on `STAIR_STEP`; pogo jump,
  lateral bound, squat jump, high knees, side steps, mountain climber, burpee with the new pattern `PLYO`, shown on
  *Programm* as *Sprünge & Intervalle*), requirements, muscles (`CALVES` is new; ankle pain covers it), variations.
  Knee, hip and ankle pain cover `PLYO`.
- Engine: `Assessment` (ramp, EB order, per-test set count), `TemplateRules` (B group 4: calves), `SessionGenerator`
  (`warmup(in, rampUp, jumps)`, warm-up duration from its items, `FOOTBALL_YESTERDAY`, `jumps` (group 0, slot ids
  901…, block and exercise label *Sprünge*, not counted in the superset numbers and place changes), `replacement`,
  circuit blocks with 30 s pause and 60 s round rest), `Engine.applyLog` (an exercise outside every plan and not a
  pain alternative stores no state), `Scheduler` (`replacementDue`, the queue with the replacement first,
  `History.replacementDays`), `Engine` (no progression for `REPLACEMENT`), `PlanningService` (history without the
  replacement, *Verschieben* refused), `Catalog.sides()` (a timed alternating exercise is one interval).
- API 0.3.0: session kind `REPLACEMENT`, notice kinds `FOOTBALL_YESTERDAY` and `REPLACEMENT`, block type `CIRCUIT`
  (up to 6 exercises), pattern `PLYO`, warm-up items with `laterality` and `loadTextDe`.
- App: circuit intervals start and end by themselves (`isInterval`, `intervalStart`, `intervalDone`); the warm-up shows
  *je Seite* and the load.
- Health: workout type `INTERVALS` for the replacement.
- Renderer: `wall()`, `rail()`, `ball_foot()` (a foot turned about its ball on the stair edge), `run_arms()`; 11 new
  clips. They start unchecked (*3D prüfen*).

### Abs in Plan A: as built (D19b)

- Changelog 1_54 (`fitness/1_54`): track `CORE_FRONT` (*Rumpf · Bauch*), exercises 60–62 (reverse crunch, hollow hold,
  hollow rocks) on the mat with their unlock rules and variations; the floor press setup text (sit, dumbbells on the
  thighs, roll back; at the end lower them to the chest and put them down beside the body).
- Engine: `TemplateRules` (A group 4: `CORE_FRONT`), `PainLocation.LOWER_BACK` covers the track, a secondary single
  block rests `REST_SECONDARY`, `SessionGenerator.calibrationCheck` for the new-exercise notice and the variation switch
  event.
- Renderer: `tabletop_legs()`, `hollow()`; 3 new clips, unchecked until the user's *Passt*.

### Review fixes: as built (D20)

- Engine: `Progression` keeps the stored load when the served exercise had no progression (pain flag, re-entry);
  `Scheduler` queues EA + EB after > 21 days off (EB alone after EA); `Engine.applyLog` calls
  `Assessment.recalibrate` on EB when plans exist; `Assessment` adds the notice *Nach der Pause: Startgewichte
  werden neu gemessen.*
- Changelog 1_55: `fitness_session_plan` (earlier versions of a planned session, written by `PlanningService.refresh`),
  `fitness_session_log.booked_at` (backfilled where a workout exists), `weekly_review.training_sessions`
  (`freeletics_sessions` stays with default 0, unmapped).
- API: `FitnessAppService.log` judges against `PlanningService.played(session, planVersion)`, rejects a finish more
  than 10 min ahead, books at most `max(30, 2 × estimate)` minutes. `WorkoutBookingDispatcher` calls the health
  port `WorkoutBooking` after commit and retries unbooked logs every 15 min for 7 days.
- Health: `TrainingSchedule` port (`TrainingScheduleService`, repositories only, so no bean cycle with
  `PlanningService`) for the football question, the football nudge and the weekly target; *Training* shows football,
  links to the app and the *Woche* page, and lists the booked sessions; `ActivityEstimator` and the `activity` AI
  metrics are gone; `WorkoutType` is `FOOTBALL`, `STRENGTH`, `INTERVALS`.
- App: the log sheet has no RIR (rep sets) or reserve (holds) preselected on an exercise's first set; later sets
  start from the last answer; *Speichern* needs the answer.

### Population comparison: as built (D21)

- Changelog 1_56: `fitness_profile.birth_date`, `sex`, `sit_to_stand`, `sit_to_stand_tested_on`; `fitness_norm`
  (`test`, `sex`, `age_from`, `age_to`, `category` or `percentile`, `min_value`) seeded from `fitness/1_56/norm.csv`:
  `PUSH_UPS` = CSEP-PATH health benefit ratings (least reps per category; men standard push-ups, the women's rows are
  knee push-ups), `SIT_TO_STAND` = Strassmann 2013, Table 2 (reps at the 2.5th, 25th, 50th, 75th and 97.5th
  percentile). Exercise 63 `sit-to-stand` (*Aufstehen vom Stuhl (1 min)*, chair, no track, own 3D figure).
- Engine: `EngineInput.comparison` holds the dates of the last tests; null (no tests) while birth date or sex is
  missing. `SessionGenerator.comparisonTests` puts one *Vergleichstest* block per test after the jumps of a regular
  session when a test is 28 days old or never ran; a test 21 days old joins, so both stay together. Not on re-entry.
  Each test is a `MAX_REPS` assessment protocol (sit-to-stand with `targetSeconds` 60); `Engine.applyLog` records
  the reps (`pushUpTested`, `sitToStandTested`) without exercise state. A push-up result also updates `pushUpMax`
  (track unlocks) and goes to `body_measurement` as before; a skipped test stays due.
- plan-man: `NormService` places a result in its group: push-ups by category (none for women, the test is the
  standard push-up), sit-to-stand by percentile, linear between the published ones. *Einstellungen* has birth date
  and sex; *Programm* shows the last results with group, rating, source and the next due date; the log result adds
  a line *Vergleich: …*; *Quellen* lists both papers.
- App: a `MAX_REPS` set with `targetSeconds` shows *max. Wdh. in 60 s*, a *1 Minute starten* button and a countdown
  with a signal at the end; the reps are entered in the log sheet.

### Phase 2a: as built (2026-12-20)

- Engine: `TrainingBlock.at(date)` rolls a block over by date (same length, numbered on, starting the day after the
  old one ended); `deload(date)` is the last week of that block. `Engine.upcoming` turns a regular slot in the deload
  week into `DELOAD`; `SessionGenerator` serves it with one round less (prehab keeps 2), the same load, reps at
  `rep_min` (holds at `seconds_min`), RIR 4, no progression, and the notice *Deload-Woche: … Block n beginnt am …*.
  Easy start (2 rounds, RIR 3) applies to weeks 1–2 of block 1 only.
- Progression: a non-progressive exposure (deload, re-entry, pain flag) still records a better e1RM, without touching
  the stall count. After `STALL_EXPOSURES` (3) exposures without 1 % e1RM progress, and only in a session that changed
  nothing else, the stall ladder takes one step and resets the count: (1) dumbbell exercises outside prehab switch
  the rep range once per block (catalog range ↔ 12–15 for ranges up to 12 reps, ↔ 6–10 above), load from the e1RM
  (`STALL_RANGE`, `fitness_exercise_state.range_switched_block`, changelog 1_57); (2) a harder variation that fits
  every superset (`VARIATION_SWITCH`, calibrating); (3) the technique ladder (`STALL_TECHNIQUE`); (4)
  `STALL_NO_OPTION` for the block review. Bodyweight exercises have no e1RM and progress through the ceiling rules.
- plan-man: `PlanningService.context` rolls the stored block over once its deload week is over: block n+1
  (`origin RULES`) with copies of plans A and B, the old block `DONE`, event `NEW_BLOCK` (*Block n beginnt: …*).
  Volume rules and the LLM review (phase 2b, 3) are not part of it yet.
- *Programm*: block and week line, plan A/B cards (superset label, rounds × range, current dose, technique badge) and,
  on each track, the engine's status (*aktuell* with dose, *gemeistert*, *bereit*) with the progress bar of the
  current rung (`PlanningService.program`).

### Phase 2b-1: as built so far (2026-12-30)

- Engine: `Ladder` puts a dose on the exercise's ladder: one step per rep within the catalog range, the next load
  (dumbbell step, band grip, band level) starts the range again, holds step by 5 s, bodyweight has one load.
  `Ladder.top` is the heaviest load of the equipment at the top of the range. `Strength` exposes the engine's e1RM
  (Epley with RIR) and the best set.
- Records: `FitnessAppService.records` fills `LogResult.personalRecords` when the engine raised an exercise's
  `best_e1rm` (after the assessment's value or an earlier session's), with the best set (*Floor Press: Bestwert
  2 × 11,5 kg × 9 Wdh.*). `fitness_personal_record` stays unused.
- *Fortschritt* (`/training/progress`, tab and sidebar entry, `ProgressService`, `TrainingProgressController`):
  1. *Trainingslevel*: the sum of steps of every exercise played, from its first regular prescription
     (`plan_json` of `REGULAR` sessions; deload and re-entry prescribe less on purpose) to its current state, and the
     gain of the last 7 days.
  2. *Serie*: ISO weeks in a row with at least `min_per_week` done sessions; weeks with a pause day, a skip for
     `SICK`/`PAIN` or the deload week, the running week and the first week (it starts mid-week) do not break it.
  3. *Nächster Schritt je Übung*: every exercise of the current plans with its next step (below), steps gained and
     the steps left to `Ladder.top`.
  4. *Kraft seit dem Start*: best e1RM per day and exercise from the set logs of regular sessions (no assessment
     ramp, which estimates high), first against last day, averaged per movement (knee, hip, pull, push); bars full at
     the largest gain, at least +20 %. A Chart.js curve per exercise.
  5. *Wochen*: the last 12 weeks, day by day: session, football played, pause, sick/pain skip.
  6. *Meilensteine*: the last 20 engine events of the types `PROGRESS_LOAD` (*jetzt <load>*), `VARIATION_SWITCH`,
     `UNLOCKED`, stall steps, blocks and comparison tests (with the D21 rating).
- Next step (`NextStep`, engine): per exercise one pip per rep of the current range (holds per 5 s) with the target,
  what the top of the range leads to by `Progression`'s rules (next dumbbell or band step; at the ceiling the
  technique ladder for loaded exercises, the harder variation first for bodyweight and holds), and the successful
  sessions until then at +1 rep (+5 s) and at +2 reps (+10 s) with 3+ reps (20 s) in reserve; none while calibrating.
  *Fortschritt* shows it per exercise of the plans (the ladder line below it).
- Log result (`LogResult.nextSteps`, `LogResult.level`; not after an assessment): the next step of every progressing
  exercise of the session from the states after the log, the *Trainingslevel* after it and the ladder steps the
  session added. The app's result card shows records, level and the pip rows; plain new targets (*nächstes Mal
  N Wdh.*) drop out of the engine messages there.

### First use (end of phase 1e)

1. Equipment delivered: enter band colours and values, check the dumbbell steps and *Zu Hause* (*Einstellungen*).
2. Pair the phone (*Einstellungen → Gerät koppeln*, scan the QR code).
3. **Einstufung A**, then **Einstufung B** on the next suggested day (§ 4.9), ≈ 30 min each.
4. plan-man creates block 1 (2 easy weeks: 2 rounds, 3 reps in reserve); regular sessions start on the next suggested
   day. After more than 21 days without training plan-man queues Einstufung A and B again (D20).

---

## 0. Decisions

| # | Topic | Decision |
|---|---|---|
| D1 | LLM for the block review | **Claude Opus 5.5 through plan-man's existing `AnthropicGateway`** (structured output, cost metrics, billing/outage handling); there is no separate AI gateway. |
| D2a | Freeletics | The module **replaces Freeletics Coach**. |
| D2b | Health section | A finished session writes a `workout` row (new type `STRENGTH`, *Krafttraining*): duration from the log, intensity from effort, so the calorie bonus and the weekly Opus review keep working. The Freeletics parts were removed in D20. |
| D2c | Football | The existing *Fußball heute? Gespielt / Fällt aus* answer is the actual; a per-week toggle *Fußball diese Woche* (default: on, Tuesday) is the plan. |
| D2d | Push-up test | Moves into the module (assessment; the re-test every 4 weeks comes with D21), still written to `body_measurement` (`PUSH_UPS`). |
| D3 | Scheduling | **Rolling queue** (next session is always the next A/B; dates are suggestions). Target **3/week**, **2 = on track**. |
| D4 | Session length | **≈ 30 min** including a 3-min warm-up (skippable). **Supersets** of non-competing exercises with the same setup. |
| D5 | App URL + login | `training.altenburger.io`, LAN + Headscale only (`internal-only`), static container; Traefik routes `/api/fitness/*` and `/media/fitness/*` on that host to plan-man (same origin, no CORS). **Device pairing** (QR from plan-man) → long-lived, revocable, hashed device token; no Authelia in front of the app. |
| D6 | App repo | Forgejo `michael/fitness-app` (like `kidslaptop`); Jenkins polls Forgejo. |
| D7 | Plan files | `doc/fitness/` in plan-man (`doc/`, like the existing plans), branch `fitness-plan`; prototypes also as a private claude.ai page. |
| D8 | Equipment | To be bought: BRAINGAIN 24 kg adjustable pair; **TheraBand 3 m, green, blue, black** (latex; 2.3 / 3.2 / 4.4 kg at 100 % stretch according to the shop). Colours and kg values are **placeholders until delivery** (§ 4.3). No door anchor (D15). |
| D9 | plan-man UI | **Own sidebar section *Training*** (not a sub-tab of *Gesundheit*), one tab row: **Woche · Programm · Fortschritt · Review · Einstellungen**. Short labels, no explanatory text; settings (schedule, equipment, bands, devices, assessment) on *Einstellungen*. |
| D10 | Reminders | Push on suggested training days at a chosen time (*Heute: Plan B · 29 min*), off during *Pause*, counts towards the two-health-pushes-a-day cap. |
| D11 | Exercise images | Every exercise has a start and an end image. free-exercise-db photo only if **movement and equipment** match; otherwise an **own figure** generated by plan-man from a pose definition (shows the real dumbbell, band colour and where the band is held, sofa); own photo optional. wger dropped. |
| D12 | Holds | Timed holds (plank, side plank) log **seconds held + reserve in seconds** (0 / ~10 / 20+ s), not reps in reserve. |
| D13 | Catalog growth | Exercises are arranged in **tracks** (easy → hard) grouped by movement, e.g. *Knie · beidbeinig* and *Knie · einbeinig*; **at most one current exercise per track**, each plan slot belongs to one track; unlock rules per rung; the current rung shows a progress bar towards the next rung. Seed: 37 exercises, 3 locked (2 need a pull-up bar, 1 a door anchor). |
| D14 | Review | **One review per training block**, created when the block's deload week starts (not monthly). The model returns a **list of individual changes**; plan-man applies only the ones ticked. Own edits become extra changes. Only rungs that are current, ready, mastered or alternatives may be proposed. |
| D15 | Bands without anchor | **No door anchor.** Every band exercise is held by the body: band under or around the feet, around the back, or between the hands. Exercises that need an anchor (Pallof press) stay in the catalog, locked behind capability `DOOR_ANCHOR`. A band load is level + grip step (§ 4.3). |
| D16 | Pulling | **One-arm dumbbell row (on the chair) is the main pull in Plan A and Plan B.** Bands are too light for a main pull; they do prehab (face pull, external rotation), the warm-up (pull-apart, overhead pulldown) and lighter rungs. A real vertical pull waits for a pull-up bar (chin-up rungs locked, unlocked by adding the capability). |
| D17 | Football prehab | **Nordic curl in Plan B (its prehab slot, next to the shoulder press) and Copenhagen plank in Plan A (core slot, next to the hip thrust)**, added 2026-12-14 after a literature check: the Nordic hamstring exercise has the strongest injury-prevention evidence in football (up to 51 % fewer hamstring injuries with good adherence), the Copenhagen adductor programme reduces groin injuries (lower-quality evidence). Each has a 3-rung track; the band external rotation moves to the warm-up. Both count as leg work the day before football. |
| D18 | Chair, hamstrings | Decided 2026-12-19 after first use of the equipment. **Seven sofa exercises use the chair** (Bulgarian split squat, single-leg box squat, incline push-up, pike push-up feet elevated, the three Copenhagen rungs; chair against the wall): the user finds the chair easier. The hip thrusts stay on the sofa (a chair tips or slides backwards under the shoulders and is too high). **The Nordic curl does not work on the user's sofa:** three sliding leg curls (heels on a towel on a smooth floor: lowering only, full, single-leg) are ranks 1–3 of the hamstring track; the Nordic curls are ranks 4–6, switched off, and can be switched on again under *Programm → Übung*. Plan B starts on the first slider rung. The two prevention tracks are grouped as *Verletzungsschutz* instead of *Fußball*. The 3D figures stay barefoot; their feet (soles not flat, toes never bent) get fixed only when all clips are re-rendered for another reason. |
| D19 | Coach review | Decided 2026-12-20 after a coach-style review of plan and assessment. **Goblet squat and RDL 8–15 reps** (one dumbbell step is 12–18 %: in 10–12 a load step overshoots the range). **Assessment ramp:** sets of `rep_min` reps (short, so the ramp does not tire before the working weight), ladder of 10 steps (8 → 24 kg), up to 5 sets, `RIR ≥ 6 → +3 steps`; push-up test first in *Einstufung B* (before the shoulder press tires the arms); external rotation 1 set. **Calves:** track *Waden* (stair step: both legs → one leg → one leg with a dumbbell), a small extra superset in Plan B (B is the shorter plan). **Warm-up for the legs:** squats, leg swings, the band items and a warm-up set of the first exercise (its working load, 5 reps); arm circles and the hip flexor stretch dropped. **Jump block** at the start of A and B (the user's wish: football must not be the only jump and landing training): A squat jumps, B lateral bounds, each landing held, 2 rounds at `rep_min`, 45 s rest, no progression. At 30 minutes the time cap then takes the third round of both main supersets of Plan B (35 minutes keep them). **Day after football:** the hamstring and adductor work (tracks NORDIC, ADDUCTOR) one round less, RIR ≥ 3, no progression. **Football replacement** (*Ersatz Fußball*): offered on the football day when football does not take place (*Fällt aus* or the week switched off): jumps with held landings and a circuit of 30 s intervals, ≈ 25 min, outside the A/B rotation, no progression, booked as an `INTERVALS` workout. |
| D19b | Abs in Plan A | Decided 2026-12-20 after the user's first session: Plan A had no front core work (B has the dead bug, A's Copenhagen plank covers the obliques). Track *Bauch* (`CORE_FRONT`): reverse crunch (8–15) → hollow hold (20–40 s) → hollow rocks (10–20), a single block of 2 rounds in A; lower back pain covers the track. Sit-ups left out (spinal flexion under load, little carry-over). The floor press setup tells how to get the dumbbells into position. The new-exercise notice names what to check by load model (*Gewicht*, *Band*, *Wiederholungen*, *Haltezeit*). |
| D20 | Review fixes | Decided 2026-12-20 after the review of the health and training parts. A lighter dose (pain flag, re-entry) keeps the stored load; a log is judged against the plan version the app played; finishes in the future are rejected and the booked workout is capped at twice the estimate (≥ 30 min); failed workout bookings are retried; the football weekday and the weekly target come from the training schedule; **more than 21 days off → Einstufung A and B again** (B recalibrates the untested plan exercises one step lighter); the log sheet preselects no RIR (and no hold reserve) on the first set of an exercise; health's *Training* keeps football and the app's sessions only (Freeletics, walks, cycling, *Sonstiges* removed). |
| D21 | Population comparison | Decided 2026-12-20: no trusted norms exist for single dumbbell or band exercises, so two standard tests are compared by age group and sex: push-ups to failure (CSEP-PATH 2019, Canadian adults 15–69, 5 categories) and the 1-minute sit-to-stand on the chair (Strassmann et al. 2013, 6,926 Swiss adults, percentiles by 5-year group, 20–79). Every 4 weeks a *Vergleichstest* block in a regular session; birth date and sex on *Einstellungen*; results on *Programm* and *Fortschritt* and in the app after the session. No hand grip test (needs a dynamometer). Built as described in *Population comparison: as built (D21)*. |
| D22 | Far too easy | Decided 2026-12-23 after the first assessment (RDL ramp with sore thighs): reps in reserve up to "5+" in regular sets; every set at the target with "5+" → one dumbbell step up, reps from the e1RM (at least `rep_min`). Bands and bodyweight keep their steps. |

Relation to earlier decisions (`/opt/appl/plans/DISMISSED.md`, `plans/health.md`):

- *Hantelgewichte* (dropped 2026-11-08) was dropped because "the weights live in Freeletics"; with D2a they live in
  plan-man. DISMISSED.md gets a note when this is built.
- *Opus by API for plan generation* (dropped 2026-11-07) was about free-form plan chats. The block review is
  schema-bound, validated by the engine and only a proposal, like the weekly review.
- `plans/health.md` § 6 (screw-collar dumbbells, Freeletics 2×/week) is superseded by this plan once live.

---

## 1. Repo analysis (current state)

### 1.1 plan-man

| Area | Current state | Consequence for the module |
|---|---|---|
| Stack | Spring Boot 4.0.1, Java 25 toolchain (runtime image `amazoncorretto:27-alpine-jdk`), Gradle, Lombok, JPA/Hibernate, MariaDB | Same stack; no new runtime |
| Structure | Layered by type: `controller/ui`, `controller/api`, `service/<area>`, `entity/<area>`, flat `dao/`, `dto/<area>`; health lives in `*.health` sub-packages | Fitness gets **one feature package** with its own layers inside (§ 2.2) |
| Persistence | Liquibase XML changelogs `db.changelog_1_N.xml`, latest **1_42** | Fitness starts at **1_43** |
| Tests | JUnit 5, H2 with `create-drop` and Liquibase **off**, `@WebMvcTest` slices, WireMock; **no `@SpringBootTest`**; JaCoCo 90 % line gate in `check` | Schema-pin test per table (H2 hides column-name mismatches such as `modelB` → `modelb`); `@Autowired` on beans with two constructors (a missing one crash-looped a deploy on 2026-11-10); rule engine as pure Java with golden scenario tests |
| UI | Thymeleaf, Bootstrap 5 **NiceAdmin**, jQuery, Chart.js, small plain JS files, German texts; phone bottom bar; health tab row (`fragments/health-tabs`) | Fitness pages reuse header/sidebar/bottom bar/tab row; charts with Chart.js like `health-charts.js` |
| Auth | Authelia forward-auth → `Remote-User` trusted only with `X-Plan-Man-Proxy-Auth` secret (`SecurityConfig` chain 1); form login fallback (chain 2); `/api/digest` uses a bearer token checked in the controller; `conf/CurrentUser` reads the user | New **chain 0** for `/api/fitness/**` with device bearer tokens (§ 6.4) |
| Users | `UserProfile` (username PK); health rows reference `USER_PROFILE_ID` | Every fitness row that belongs to a person has `USER_PROFILE_ID` → multi-profile stays possible |
| AI | `service/health/AnthropicGateway`: official `com.anthropic:anthropic-java` 3.6.0, structured output into Java records, billing vs outage errors, `planman_ai_*` metrics; Sonnet for meals, Opus (effort `medium`, 3-min timeout) for the weekly review | The block review uses the same gateway with purpose `fitness-review` |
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

### 1.3 Build and deploy

The Jenkins job `plan-man` is a **multibranch** project without a scan trigger: it last indexed branches on
2026-01-25, so only `master` has a job (it polls every 5 min). Pushing other branches does nothing. But the
`Jenkinsfile` clones `master` explicitly and runs `compose down` / `up`, so a manual *Scan Repository* would create a
job per branch and each would **build and deploy `master`** (≈ 30 s outage). Jenkins runs `bootJar` only, never
`check`.

Phase 0 fixes this: `when { branch 'master' }` on the deploy stage, the implicit `checkout scm` instead of the
hard-coded `git` step, and `./gradlew check bootJar` so a red test blocks the deploy (like `kidslaptop`). It also waits
for the homelab deploy lock, runs `.healthcheck` after the deploy (a crash loop turns the build red) and builds no pull
requests (the build runs on the homelab host).

Done 2026-12-13 (build #70: `check` green, deployed, healthcheck OK). A branch job runs its own branch's
`Jenkinsfile`, so the 14 old branches with the old file were deleted on GitHub the same day; only `master` and
`fitness-plan` remain. A branch scan is now safe (`fitness-plan` would build and test, not deploy).

---

## 2. Target architecture

### 2.1 Overview

```mermaid
flowchart LR
    subgraph Phone["Android phone (LAN or Headscale)"]
        PWA["Training app (PWA)<br/>Svelte · IndexedDB · Service Worker"]
    end
    subgraph Browser["Browser (Authelia + passkey)"]
        PMUI["plan-man UI<br/>Training section"]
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
    HEALTH -- "TrainingSchedule port" --> ENG
    REV --> NOTI
```

**Data flow**

1. **Plan:** the engine materialises the next 3 sessions (rolling queue) from the active block's templates and
   the per-exercise progression state.
2. **Play:** the app fetches `GET /sessions/upcoming?count=3`, prefetches the images, plays a session fully offline.
3. **Log:** on finish the app queues the log (IndexedDB outbox) and posts it with a `clientLogId`. plan-man stores
   it idempotently, runs the engine (progression, stall, pain, deload), regenerates the upcoming sessions,
   publishes `SessionCompleted` (→ health `workout` row), and answers with PRs + next session.
4. **Review:** when a block's deload week starts, the review job aggregates the block, calls Opus via the gateway, validates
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
| `fitness.review` | Block aggregation, Opus call, validation, approval, history | `analytics`, `planning`, `engine`, `AnthropicGateway`, `NotificationService` |
| `fitness.device` | Pairing codes, device tokens, security filter chain for `/api/fitness/**` | `UserProfile` |
| `fitness.api` | REST controllers + DTOs implementing `openapi.yaml`, media endpoint | all of the above (application layer) |
| `fitness.web` | Thymeleaf controllers for the plan-man pages | all of the above (application layer) |
| `fitness.events` | Published events (`SessionCompleted`, `PushUpTestRecorded`) and ports (`FootballCalendar`, `HealthPauseCalendar`, `WorkoutBooking`, `TrainingSchedule`) | — |

Rules, enforced by an **ArchUnit** test (`testImplementation 'com.tngtech.archunit:archunit-junit5'`):

- Nothing outside `fitness` depends on `fitness.*` except `fitness.events` (the health module listens to events and
  implements the ports).
- `fitness.engine` depends on nothing but the JDK.
- Allowed outbound dependencies of `fitness`: `conf.CurrentUser`, `entity.UserProfile`, `service.health.AnthropicGateway`,
  `service.notification.NotificationService`, `JobStatusService`.

Not Spring Modulith: it treats every top-level package (`controller`, `service`, …) as a module and fails on the
existing layered code.

Entities and repositories of the module live **inside** `fitness.*` (not in the global `entity/`, `dao/`), Liquibase
changelogs stay in the shared `db/changelog/` (one master changelog), tables are prefixed `fitness_`.

### 2.3 Integration with the health module

| Direction | Mechanism | Effect |
|---|---|---|
| fitness → health | `SessionCompleted(user, date, durationMin, effort, sessionId, intervals)` after commit through the port `WorkoutBooking` (`WorkoutBookingDispatcher`; `booked_at` marks success, failures are retried every 15 min for 7 days; D20) | `FitnessHealthBridge` writes a `workout` row type `STRENGTH` (*Krafttraining*), MET from effort (≤4 → 3.5, 5–7 → 5, ≥8 → 6); the football replacement (`intervals`) as type `INTERVALS` (*Intervalltraining*, MET 5 / 7 / 9); idempotent on `sessionId` |
| fitness → health | `PushUpTestRecorded(user, date, reps)` | `body_measurement` row `PUSH_UPS`, source `FITNESS` |
| health → fitness | port `FootballCalendar`: `actualFootball(date)` from *Gespielt / Fällt aus*; plan from `fitness_football_week` | scheduler avoids leg-heavy work the day before football |
| fitness → health | port `TrainingSchedule`: football planned on a day, sessions per week (D20) | health's football question and nudge, the weekly line on *Training* |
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
    FITNESS_EQUIPMENT ||--o{ FITNESS_BAND : "has bands"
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
    FITNESS_BLOCK ||--o| FITNESS_REVIEW : "reviewed in deload week"
    FITNESS_REVIEW ||--o{ FITNESS_REVIEW_CHANGE : "changes"
    FITNESS_TRACK ||--o{ FITNESS_EXERCISE : "rungs"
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
| `fitness_equipment` | `id`, `user_profile_id`, `name`, `load_model` (`DUMBBELL_STEPS` · `BAND_LEVELS` · `NONE`), `active`, `note` | BRAINGAIN, TheraBand, chair, sofa, stair, floor; later suspension trainer / pull-up bar with `load_model NONE` |
| `fitness_equipment_capability` | `equipment_id`, `capability_code` | |
| `fitness_dumbbell_step` | `equipment_id`, `kg` DECIMAL(5,2), `active` | 2.5 / 3.5 / 4.5 / 5.5 / 6.5 / 8 / 9 / 10 / 11.5 / 13.5 / 16 / 18 / 20.5 / 22.5 / 24 |
| `fitness_band` | `id`, `equipment_id`, `colour_hex`, `label_de`, `nominal_kg`, `sort` | 3 bands (single or doubled); values editable after delivery |
| `fitness_band_level` | `id`, `user_profile_id`, `rank`, `label_de`, `total_kg`, `active` | Generated ladder of distinct combinations (§ 4.3) |
| `fitness_band_level_member` | `level_id`, `band_id` | |
| `fitness_exercise` | `id`, `slug` (stable, English), `name_de`, `pattern` (`KNEE` · `HIP` · `H_PUSH` · `H_PULL` · `V_PULL` · `V_PUSH` · `PREHAB` · `CORE` · `WARMUP`), `load_model` (`DUMBBELL` · `BAND` · `BODYWEIGHT` · `TIMED`), `dumbbells` (0/1/2), `laterality` (`BILATERAL` · `UNILATERAL` · `ALTERNATING`), `band_hold` (`UNDER_FEET` · `AROUND_FEET` · `AROUND_BACK` · `HANDS` · `DOOR_ANCHOR` · null; shown as the badge *Band um die Füße* etc.), `difficulty` 1–5, `rep_min`, `rep_max`, `seconds_min`, `seconds_max`, `tempo`, `cues_de` (JSON array, 2–3), `setup_de`, `image_start_id`, `image_end_id`, `figure_start_id`, `figure_end_id`, `animation_id`, `figure_review` (3D figure and the user's check, § 7.4; 1_49 replaced `figure_json`), `track_code`, `track_rank` (position easy → hard), `unlock_rule_json` (§ 4.6.2), `active`, `user_profile_id` (null = shared) | Exercise names/cues German (shown to the user), identifiers English |
| `fitness_track` | `code` PK (`KNEE_BILATERAL`, `KNEE_UNILATERAL`, `HIP_BRIDGE`, `HIP_HINGE`, `PUSH_DB`, `PUSH_UP`, `OHP_DB`, `OHP_BW`, `ROW`, `PULLDOWN`, `SHOULDER_REAR`, `SHOULDER_ROTATION`, `CORE_PLANK`, `CORE_ANTI_ROTATION`), `movement` (display group *Knie*, *Hüfte*, …), `label_de`, `sort` | Alternatives (step-up, band chest press, band pull-apart) have `track_code` null and an `ALTERNATIVE` edge |
| `fitness_exercise_requirement` | `exercise_id`, `capability_code` | Exercise eligible ⇔ all capabilities owned and active |
| `fitness_exercise_muscle` | `exercise_id`, `muscle_group` (`CHEST`, `LATS`, `UPPER_BACK`, `FRONT_DELTS`, `SIDE_REAR_DELTS`, `ROTATOR_CUFF`, `TRICEPS`, `BICEPS`, `QUADS`, `GLUTES`, `HAMSTRINGS`, `ADDUCTORS`, `CALVES`, `CORE`), `factor` (1.0 primary, 0.5 secondary) | Weekly volume = Σ hard sets × factor |
| `fitness_variation` | `from_exercise_id`, `to_exercise_id`, `kind` (`HARDER` · `EASIER` · `ALTERNATIVE`), `load_factor` (start load of `to` ≈ factor × load of `from`), `relieves` (body locations it spares, JSON) | Drives stall, ceiling, pain regressions |
| `fitness_media` | `id` (UUID), `sha256`, `content_type`, `kind` (`STILL` · `ANIMATION`, 1_49), `width`, `height`, `file_name`, `source` (`FREE_EXERCISE_DB` · `OWN_FIGURE` · `OWN_PHOTO`), `source_ref`, `license`, `author`, `source_url`, `created_at` | Files on the media volume, served by hash; **no BLOBs in the DB** (memory: insurance BLOB OOM) |

**Planning and logging (changelog 1_46)**

| Table | Columns (main) | Notes |
|---|---|---|
| `fitness_schedule_settings` | `user_profile_id` PK, `target_per_week` (3), `min_per_week` (2), `preferred_days` (`WED,FRI,SUN`), `session_minutes` (30), `football_enabled`, `football_weekday` (TUE), `reminder_time`, `reminders_enabled` | |
| `fitness_football_week` | `user_profile_id`, `iso_week` (`2027-W09`), `planned` bool, `weekday` | Row only when it differs from the default |
| `fitness_block` | `id`, `user_profile_id`, `number`, `starts_on`, `weeks` (4–6), `deload_week`, `status` (`PLANNED` · `ACTIVE` · `DONE`), `origin` (`ASSESSMENT` · `RULES` · `REVIEW`), `review_id` | One block ≈ one mesocycle ending in a deload |
| `fitness_template` | `id`, `block_id`, `code` (`A`/`B`), `name_de` | |
| `fitness_template_slot` | `id`, `template_id`, `position`, `superset_group`, `pattern`, `track_code`, `priority` (main/secondary/fixed), `exercise_id`, `sets`, `rep_min`, `rep_max`, `rir_target`, `rest_seconds` | The plan |
| `fitness_exercise_state` | `user_profile_id`, `exercise_id`, `dumbbell_kg`, `band_level_id`, `band_grip` (1–3), `variation_label`, `target_reps`, `target_seconds`, `rep_min`, `rep_max`, `technique` (`NORMAL` · `SLOW_ECCENTRIC` · `PAUSE` · `ONE_AND_HALF`), `best_e1rm`, `stall_count`, `miss_count`, `exposures`, `last_progress_on`, `calibrating` | The engine's memory per exercise |
| `fitness_session` | `id`, `user_profile_id`, `block_id`, `sequence_no`, `template_code`, `kind` (`REGULAR` · `DELOAD` · `ASSESSMENT` · `REENTRY`), `status` (`PLANNED` · `STARTED` · `DONE` · `SKIPPED`), `suggested_date`, `plan_version`, `plan_json` (resolved session as served), `modifiers` (JSON, e.g. `FOOTBALL_TOMORROW`, `PAIN_SHOULDER_R`), `engine_version`, `generated_at` | Planned sessions are regenerated until `STARTED`; `plan_json` is the frozen snapshot |
| `fitness_session_log` | `id`, `session_id`, `user_profile_id`, `client_log_id` UNIQUE(user, client_log_id), `device_id`, `started_at`, `finished_at`, `duration_min`, `effort` 1–10, `soreness` 0–3, `note`, `app_version`, `received_at`, `payload_json` | Logs are facts: always accepted if well-formed |
| `fitness_set_log` | `id`, `log_id`, `slot_id`, `exercise_id`, `set_no`, `reps`, `seconds`, `dumbbell_kg`, `band_level_id`, `band_grip`, `rir` (0–5, 5 = "5+"; ramp sets 0–6; reps sets only), `reserve_seconds` (0 / 10 / 20; holds only), `skipped`, `assessment_step`, `completed_at` | |
| `fitness_pain_flag` | `id`, `log_id`, `user_profile_id`, `location` (`SHOULDER`, `ELBOW`, `WRIST`, `NECK`, `UPPER_BACK`, `LOWER_BACK`, `HIP`, `KNEE`, `ANKLE`, `OTHER`), `side` (`LEFT` · `RIGHT` · `BOTH` · `NONE`), `severity` 1–3, `exercise_id`, `note`, `pain_free_sessions`, `resolved_on` | |
| `fitness_personal_record` | `id`, `user_profile_id`, `exercise_id`, `kind` (`E1RM` · `REPS_AT_LOAD` · `LOAD` · `SECONDS` · `MAX_REPS`), `value`, `load`, `set_log_id`, `achieved_on` | Unused: records come from `fitness_exercise_state.best_e1rm` (phase 2b-1) |
| `fitness_engine_event` | `id`, `user_profile_id`, `at`, `type` (`PROGRESS_REPS`, `PROGRESS_LOAD`, `STALL`, `VARIATION_SWITCH`, `DELOAD`, `PAIN_REGRESS`, `PAIN_RESOLVED`, `VOLUME_CHANGE`, `REENTRY`, …), `exercise_id`, `session_id`, `details_json`, `message_de` | Audit trail "why did this change", shown in plan-man |

**Review (changelog 1_47)**

| Table | Columns (main) |
|---|---|
| `fitness_review` | `id`, `user_profile_id`, `block_id` (the reviewed block), `status` (`PENDING` · `DRAFT` · `FAILED` · `APPROVED` · `DISCARDED`), `input_json`, `output_json` (raw model answer), `model`, `input_tokens`, `output_tokens`, `cost_usd`, `attempts`, `last_error`, `created_at`, `decided_at`, `applied_block_id`, `applied_from` (`BLOCK_START` · `NEXT_SESSION`) |
| `fitness_review_change` | `id`, `review_id`, `position`, `origin` (`MODEL` · `USER`), `kind` (`EXERCISE` · `TECHNIQUE` · `REPS` · `ROUNDS` · `VOLUME` · `BLOCK_WEEKS`), `template_code`, `slot_position`, `payload_json` (new values), `reason_de`, `accepted`, `validation_json` |

**Devices (changelog 1_48)**

| Table | Columns (main) |
|---|---|
| `fitness_device` | `id`, `user_profile_id`, `name`, `token_sha256` UNIQUE, `created_at`, `last_seen_at`, `last_app_version`, `revoked_at` |
| `fitness_pairing_code` | `id`, `user_profile_id`, `code_sha256`, `expires_at` (10 min), `used_at` |

Seed data (exercise catalog, capabilities, variation graph, muscle factors) comes as Liquibase `loadData` CSVs
in `db/changelog/fitness/`; equipment rows for a user are created on first use (`EquipmentService`, editable later).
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

### 4.2 Weekly structure

3 full-body sessions, A/B alternating, ≥ 1 rest day, no heavy legs before football, default Wed/Fri/Sun (each
pattern ~1.5×/week; Monday, the day before football, stays free). Two changes to the brief:

1. **30 minutes instead of 40–45 (D4):** 8 slots × 2–3 straight sets do not fit. Each session gets **6 exercises in
   3 supersets**; A + B cover every pattern except the vertical pull, which stays in the warm-up until a pull-up bar
   exists (D16). Prehab, core and the row are in both; the prehab of B is the Nordic curl, and Plan A's core slot is
   the Copenhagen plank (football prehab, D17).
2. **Rolling queue instead of fixed weekdays (D3):** sessions are not lost when a day is missed; Wed/Fri/Sun are
   only the preferred suggestion days.

| Superset | Plan A | Plan B |
|---|---|---|
| 1 (main, 3 rounds) | **Knee:** Goblet Squat *(Hantel 1)* ↔ **H-pull:** one-arm row *(Hantel 2)* | **Hip:** Romanian deadlift *(both)* ↔ **Core:** dead bug |
| 2 (main, 3 rounds) | **H-push:** floor press *(both)* ↔ **Prehab:** seated band face pull | **V-push:** shoulder press *(both)* ↔ **Prehab:** Nordic curl, half range (heels under the sofa) |
| 3 (secondary, 2 rounds) | **Hip:** hip thrust on the sofa edge *(Hantel 1)* ↔ **Core:** Copenhagen plank, short lever | **Knee:** Bulgarian split squat, one dumbbell at the chest *(Hantel 1)* ↔ **H-pull:** one-arm row *(Hantel 2)* |
| 4 (secondary, 2 rounds) | **Abs:** reverse crunch (D19b) | **Calves:** calf raise on the stair step (D19) |

Both plans start with a **jump block** after the warm-up (D19): A squat jumps with a held landing (5), B lateral
bounds with a held landing (4 per side); 2 rounds, 45 s rest, a fixed dose without progression. One round before
football, in a deload and on re-entry; left out while a knee, hip or ankle pain flag is open. It is generated, not a
template slot: the user cannot swap it, and its log stores no exercise state.

**Pairing rule (no re-dial within a round):** two one-dumbbell exercises use Hantel 1 and Hantel 2; a two-dumbbell
exercise is paired only with a band or bodyweight exercise. Template validation rejects anything else (T31). That is why
the Bulgarian split squat is done with one dumbbell held at the chest.

Re-dials between supersets with these pairs: Plan A 3 (both dumbbells before superset 2, Hantel 1 before superset 3),
Plan B 4 (both before superset 2 and before superset 3), fewer when two weights happen to match. The generator
counts them (§ 4.5).

Time budget (beginner start: 2–3 rounds; the row and the Bulgarian split squat are per side): warm-up ≈ 4 min +
jumps ≈ 2 min + superset 1 ≈ 9–10 min + superset 2 ≈ 8 min + superset 3 ≈ 5–7 min + changeovers ≈ 1–2 min →
**≈ 34 min** for A with its ab block, ≈ 35 min for B with its calf block (3 rounds of the main supersets); at 30
minutes the time cap leaves the second main superset of A and both of B at 2 rounds. Single blocks of secondary priority
(calves, abs) rest 60 s between rounds.
Per week (A/B/A or B/A/B) this gives ≈ 4–8 hard sets per main muscle group (back ≈ 7–8 from the row in both plans) —
group — adequate for a beginner; growth comes from load first, sets second (§ 4.8).

### 4.3 Load models

**Dumbbells (`DUMBBELL_STEPS`):** the load is always one of the active steps of `fitness_dumbbell_step`.
`stepUp(kg)` = next larger active step, `stepDown(kg)` = next smaller; never interpolated (11.5 → 13.5, not 12.5).
`dumbbells = 1` (goblet squat, hip thrust) uses one dumbbell; the setup list says which.

**Bands (`BAND_LEVELS`):** a band load = (`band_level`, `grip` 1–3); where the band is held is fixed per exercise
(`band_hold`, D15).

- **Ladder generation:** each active band is unused, single or **doubled** (folded in half, two strands), at most two
  bands held together; total = Σ strands × nominal kg; sorted by total; a combination becomes a new level only if it
  is ≥ 15 % above the previous level; of two closer ones the one with fewer strands wins. Placeholder ladder with
  2.3 / 3.2 / 4.4 kg → 2.3 (green), 3.2 (blue), 4.4 (black), 5.5 (green + blue), 6.4 (2× blue), 7.6 (blue + black),
  8.8 (2× black), 10.8 (2× blue + black), 13.4 (2× green + 2× black): 9 levels. The user can deactivate impractical
  combos.
- **Grip steps:** 1 = *Griff normal*, 2 = *Griff kurz* (band once around the hand, or feet wider apart),
  3 = *Griff sehr kurz*; roughly +10 % tension per step. Labels editable.
- **Progression order:** reps → grip 1 → 2 → 3 → next band level at grip 1 (reps reset).
- **Hold:** fixed per exercise (`band_hold`): `UNDER_FEET` (stand on it), `AROUND_FEET` (seated, looped around both
  soles), `AROUND_BACK` (chest press), `HANDS` (pull-apart, overhead pulldown, external rotation). Shown as a badge
  in the app, not part of the changeover hints.

**Bodyweight (`BODYWEIGHT`):** progression along the variation graph (incline push-up on sofa → push-up →
feet-elevated push-up on stair → tempo/pause push-up), reps within the range first.

**Timed (`TIMED`):** the app runs a hold timer to the target; the set log holds `seconds` (actually held) and
`reserve_seconds` (0 / 10 / 20 = "0 s", "~10 s", "20 s+"). Progression: all sets reached the target and reserve ≥ 10 s →
target +5 s (+10 s if reserve 20 s+); target reached with 0 s reserve → hold; below target twice → −5 s. At
`seconds_max` → harder variation (plank → side plank → …). e1RM is not computed for holds; PRs are `SECONDS`.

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
- **Day after football** (football played or planned yesterday): modifier `FOOTBALL_YESTERDAY`: the exercises of the
  tracks NORDIC and ADDUCTOR get −1 round (min 1), `rir_target ≥ 3`, no progression; notice *„Fußball gestern:
  Beinbeuger und Adduktoren heute leicht."* (D19).
- **Football cancelled** (*Fällt aus* or toggle off): the next recompute drops the restriction; suggestions move.
- **Football replacement** (D19): on the planned football weekday (default or the week's override) when football does
  not take place (*Fällt aus*, or the week switched off), and not paused, the queue starts with *Ersatz Fußball*
  (kind `REPLACEMENT`, code `F`, today) and the regular sessions follow with dates from tomorrow. A replacement done
  or skipped that day is not offered again. It counts only for the sequence number: not for the A/B alternation, the
  rest day, the weekly count or re-entry. *Verschieben* refuses it (today only). Known edge: a session moved to that
  day by *Verschieben* loses the fixed date when the replacement takes its sequence number.
- **Missed days:** nothing is "missed" except in adherence. **> 10 days** since the last session → next session is
  `REENTRY` (loads one step down, RIR 3, no progression evaluation; the stored load stays). **> 21 days** → the
  next sessions are *Einstufung A* and *B* (D20); a skipped re-assessment is not offered again (re-entry instead).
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
    within a superset: keep DB exercise first, band/bodyweight second (rest after the pair); pairing rule § 4.2
    estimate = warmup + Σ rounds × (work(a) + transition + work(b) + rest) + changeovers
    while estimate > settings.session_minutes + 2:
        drop one round from the lowest-priority superset still above 2 rounds (prehab never below 2)
    setupList = dumbbells for the first superset + every band the session uses (see below)
    changeovers = diff(stateAfter(block i), stateNeeded(block i+1)) as hint lines
```

**Warm-up** (D19): bodyweight squats (10), leg swings (10 per side), band pull-apart, the current pulldown rung, the
external rotation rung (unless a plan has it), and last a warm-up set of the first exercise if it uses dumbbells (its
working load, 5 reps, no setup change). The assessment and the football replacement add pogo jumps (15) and lateral
bounds with a held landing (5 per side) before it; plans A and B have their jump block instead. Items the
equipment or an open pain flag rules out are left out. Duration: 2 s per rep (per side) + 10 s per item, ≈ 5 min.

**Football replacement** (D19, *Ersatz Fußball · Sprünge & Intervalle*): the warm-up without the warm-up set; a
superset of squat jumps and lateral bounds, each landing held 2 s (3 rounds); a circuit of high knees, side steps,
mountain climbers and burpees, 30 s work and 30 s pause each, 60 s after a round, 3 rounds. Exercises an open pain
flag rules out are left out with a notice. No progression. In the app a circuit block (`CIRCUIT`) plays itself: each
interval starts, counts down and is logged with its seconds, *Weiter* ends it early.

Changeover cost: dumbbell re-dial 1 per dumbbell · position change (floor ↔ standing ↔ sofa) 0.5.
The **setup list** sets the dumbbells for the first superset and names **every band the session uses, warm-up
included** (*Bänder: Grün, Blau*; a doubled band as *Blau (doppelt)*), so all bands come out of the bag at the start and
there are no band-change hints; the exercise screen shows band and grip. The time estimate counts 15 s per re-dial
(checked on delivery). Thanks to the pairing rule (§ 4.2) re-dials happen only between supersets, never within a round.

Example (Plan A, session 22): setup *Hantel 1 16 kg · Hantel 2 13,5 kg · Bänder: Grün, Blau · Matte, Stuhl, Sofa*.
Hints: before superset 2 *„Beide Hanteln auf 10 kg stellen"*; before superset 3 *„Hantel 1 zurück auf 16 kg · Matte
vor das Sofa"*.

### 4.6 Progression (double progression)

```text
function evaluate(exerciseState s, setLogs sets, session):
    if session.kind in (DELOAD, REENTRY) or modifiers make it non-progressive: recordPRs(); return s
    work = sets not skipped
    topReached = all(r.reps >= s.rep_max for r in work)
    minRir = min(r.rir for r in work)
    allAtTarget = all(r.reps >= s.target_reps for r in work)
    e1rm = max(epley(r.load, r.reps + r.rir) for r in work)      # load × (1 + (reps+rir)/30); bands use total_kg × grip factor
    if topReached and minRir >= 1:
        s.load = stepUp(s)                                       # DB step, band grip/level, variation
        s.target_reps = clamp(repsFor(e1rm, s.load, rirTarget), s.rep_min, s.rep_max)
        if s.load unchanged (ceiling): applyCeiling(s)           # § 4.6.1
        event(PROGRESS_LOAD)
    elif allAtTarget and minRir >= 5 and s.load is a dumbbell with a step up:   # "5+" logged on every set
        s.load = stepUp(s)                                       # one step, not up the range 2 reps at a time
        s.target_reps = clamp(repsFor(e1rm, s.load, rirTarget), s.rep_min, s.rep_max); event(PROGRESS_LOAD)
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

The log sheet offers reps in reserve 0–5 ("5+") in regular sets, 0–6 in the assessment ramp. The "5+" step (D22)
catches start loads the assessment set too low, e.g. when sore muscles ended the ramp early.

**Beginner start values:** sets 2–3 (start 2 rounds in weeks 1–2, 3 from week 3), reps 8–12 (upper body DB),
10–15 (legs, bands), 12–20 (prehab), RIR target 3 in weeks 1–2, then 2, main lifts 1–2 from block 2.

#### 4.6.1 Stall and ceiling

```text
function handleStall(s):            # ladder, one step per stall, reset stall_count after each step
    1. if s.rep range not yet switched in this block: switch 8–12 ↔ 12–15 (or 10–15 ↔ 6–10); event(STALL_RANGE)
    2. elif harder variation exists (HARDER edge) and its requirements are owned:
           switch exercise; start load = stepNearest(load × edge.load_factor); calibrating = true; event(VARIATION_SWITCH)
    3. else technique ladder: NORMAL → SLOW_ECCENTRIC (3 s down) → PAUSE (2 s) → ONE_AND_HALF; event(TECHNIQUE)
    4. else flag for the block review ("stall without option")

function applyCeiling(s):           # dumbbell at the top step (24 kg) and top of range reached
    if technique < ONE_AND_HALF: technique = next; target_reps = rep_min; event(CEILING_TECHNIQUE)
    else: VARIATION_SWITCH along HARDER (e.g. Goblet Squat → Bulgarian split squat, RDL → single-leg RDL,
          floor press → single-arm floor press, shoulder press → single-arm, hip thrust → single-leg hip thrust)
```

#### 4.6.2 Catalog growth: tracks and unlocks

Exercises are grouped by **movement** (*Knie*, *Hüfte*, *Drücken*, *Drücken über Kopf*, *Ziehen*, *Schulter*,
*Rumpf*) and within a movement into **tracks**: one progression line, easy → hard (`track_code`, `track_rank`).
Example: *Knie · beidbeinig*: bodyweight squat → goblet squat; *Knie · einbeinig*: split squat → reverse lunge →
Bulgarian split squat → single-leg box squat; *Ziehen · Rudern*: seated band row → one-arm dumbbell row; *Ziehen · Latzug*: overhead band pulldown (warm-up) →
single-arm band pulldown (other hand holds the band overhead) →
chin-up → pull-up (the last two need `PULLUP_BAR`); *Rumpf · Stabilität*: bird dog → dead bug → Pallof press (needs
`DOOR_ANCHOR`). Exercises outside any track are **alternatives** (step-up, band chest press, band pull-apart, bent-over two-dumbbell row) reachable
by `ALTERNATIVE` edges.

- **One current rung per track:** every template slot belongs to one track (`fitness_template_slot.track_code`), a
  track has at most one slot per template, and slots of the same track in A and B (the row) serve the same current
  exercise, so a track never shows two current exercises. The push-up track is driven by the push-up test (D2d), the
  pulldown track by the warm-up, until a pull-up bar exists.
- **Rung changes keep the pairing:** the engine switches a rung on stall/ceiling only if the new exercise still fits
  the superset's pairing rule (§ 4.2); otherwise it stays on the technique ladder and the change is left to the block
  review, where it is validated with the whole plan.
- **Rung status** (derived, not stored): `MASTERED` (below the current rung), `CURRENT`, `READY` (unlock rule holds),
  `NEXT` (the next rung, rule not met yet), `LATER`, `LOCKED` (missing capability).
- **Unlock rule** (`unlock_rule_json`) on each rung above the first, evaluated after each session, e.g.
  `{"from":"goblet-squat","load_kg":20.5,"reps":12,"rir_min":1}`, `{"from":"push-up-test","max_reps":25}`,
  `{"capability":"PULLUP_BAR"}`. When it holds, the rung becomes `READY` (event `UNLOCKED`).
- **Progress bar** on the current rung (plan-man *Programm*): exercise progress towards the next rung's rule, in load
  steps (`noch 4 Stufen bis 2 × 11,5 kg × 12`) or test reps (`18 von 25 im Test`); on the last rung of a track towards
  the top load (`bis 24 kg`); full and green when the next rung is `READY`. Ladder progress is the position of the
  current rung in the track. The engine computes both (`TrackProgress` read model).
- **Who switches:** the engine switches only on stall/ceiling (§ 4.6.1); the last rung of a track may have a `HARDER`
  edge into another track (goblet squat → Bulgarian split squat). A `READY` rung is otherwise offered in the block
  review, so variety changes at most once per block and always by approval.
- **Mastered** rungs stay available as regressions for pain flags and deloads.
- **More exercises:** new rows (plan-man *Programm → + Übung* or a seed CSV), new equipment adds capabilities
  (§ 3.2) and unlocks rungs without code. Seed: 37 exercises in 14 tracks plus alternatives and 2 warm-up moves (1_43), 6 more in the 2 football
  tracks (1_45, D17); growth beyond that is expected through equipment (pull-up bar, suspension trainer) and harder
  bodyweight rungs (archer push-up) added later.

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
    open and resolved flags are part of the block review input and shown on Fortschritt
```

### 4.8 Volume and deload

- **Volume per muscle group per week** = Σ hard sets × muscle factor. Bounds per group: **min 4, max 12** (beginner,
  30-min sessions; editable in settings within 2–16). Start ≈ 5–6.
- **Adjustment** once per block (and by an approved review): a group goes **+1 set** (one more round in the superset
  that trains it most) if all its exercises progressed in the last 2 weeks, mean soreness ≤ 1 and mean effort ≤ 7 —
  only if the session estimate stays within the time cap; **−1 set** if ≥ 2 of its exercises stalled, soreness ≥ 2 in
  2 consecutive sessions or mean effort ≥ 9. Never outside the bounds.
- **Planned deload:** last week of each block (block = 4–6 weeks, default 6: 5 build + 1 deload). Deload sessions:
  rounds −1 (min 2 for prehab, min 1 otherwise), same load, reps at `rep_min`, RIR 4; no progression evaluation
  (built in phase 2a; then the next block starts by the rules).
- **Early deload** (fatigue): ≥ 2 of — mean effort ≥ 8.5 over the last 3 sessions; ≥ 2 exercises with a load-down in
  2 weeks; soreness ≥ 2 in 2 consecutive sessions; 2 pain flags in 7 days. The next session becomes `DELOAD` and the
  current week becomes the deload week; the block then ends.

### 4.9 Assessment

Session kind `ASSESSMENT`: the **first two sessions ever**, before block 1; re-assessment on request or after
> 21 days off. All tests in one session would take about an hour, so the assessment is split like the plan, each
part ≈ 30 min:

| Session | Ramp tests (paired like the supersets) | Max test |
|---|---|---|
| *Einstufung A* | Goblet Squat ↔ one-arm row; floor press ↔ seated band face pull | Copenhagen plank hold (short lever) |
| *Einstufung B* | push-ups first (max test); then Romanian deadlift; shoulder press ↔ band external rotation (1 set) | — |

Exercises not tested (hip thrust, Bulgarian split squat, dead bug, Nordic curl) start `calibrating` from a related
result (`load_factor`: hip thrust from the RDL, Bulgarian from the goblet squat); dead bug starts at 8 per side, the
Nordic curl at 4. The external rotation is still tested in B: it sets the band for the warm-up.
- **Ramp, decided in plan-man, played by the app:** the session payload carries per exercise a **ladder** of loads
  and a **jump table** (`rir → steps`): e.g. Goblet Squat ladder of 10 steps 8 · 9 · 10 · 11.5 · 13.5 · 16 · 18 ·
  20.5 · 22.5 · 24 kg, jump table `RIR ≥ 6 → +3 steps`, `RIR 4–5 → +1 step`, `RIR ≤ 3 → done`, max 5 ramp sets of
  `rep_min` reps each, 90 s rest (D19). The external rotation is 1 set at the lightest band. The app only looks the
  next load up in the table; the table comes from the engine, so the app holds no training logic.
- **Evaluation (plan-man, on log):** for each exercise the e1RM of the best ramp set → starting load = largest step
  giving `rep_min..rep_min+2` reps at RIR 3; push-ups max < 8 → incline push-up, 8–20 → push-up 6–12…, > 20 →
  feet-elevated; Copenhagen hold → starting seconds (⅔ of the hold). Writes `PushUpTestRecorded`.
- **First plan:** after *Einstufung B* is logged: block 1 (`origin ASSESSMENT`), templates A/B from the default slot
  layout (§ 4.2) with the eligible exercises, weeks 1–2 at RIR 3 and 2 rounds. The app prototype plays a shortened
  single assessment (5 tests) as an example.
- **Re-assessment (D20):** after > 21 days off. *Einstufung B* then gives the plan exercises no test measured
  (e.g. hip thrust, a harder variation) one load step less and `calibrating`; their notice reads *Nach der Pause:
  … prüfen*. The plans and the block stay.
- **Re-test (D21):** every 4 weeks a push-up max set and the 1-minute sit-to-stand in a regular session, compared
  with population norms (see *Population comparison: as built (D21)*).

### 4.10 Test scenarios (golden tests, JSON fixtures: given state + logs → expected plan/events)

| # | Scenario | Given | Expected |
|---|---|---|---|
| T1 | Reps up | Floor press 10 kg, target 10, range 8–12; logged 10/10/10 RIR 2 | target 11 (PROGRESS_REPS) |
| T2 | Load up on real step | Goblet 16 kg, 12/12/12 RIR 2, range 10–12 | 18 kg, target ≈ 10 (from e1RM), PROGRESS_LOAD |
| T3 | Uneven steps | Shoulder press 11.5 kg top of range RIR 1 | 13.5 kg (never 12.5) |
| T4 | Top reached at RIR 0 | 12/12/12, last set RIR 0 | hold load and target |
| T5 | Stall at 24 kg | Goblet 24 kg, 15/15/15 RIR 1, 3 sessions | SLOW_ECCENTRIC → PAUSE → 1½ reps → switch to Bulgarian split squat, start 10 kg per hand (24 × 0.4 = 9.6 → nearest step 10), calibrating |
| T6 | Stall below max | RDL 16 kg, e1RM flat 3 exposures | range 8–12 → 12–15; next stall → single-leg RDL |
| T7 | Band progression | Face pull green, grip 1, 20/20 RIR 2, range 15–20 | grip 2 → 3 → next level (blue) grip 1, reps 15 |
| T8 | Band ladder | Bands 2.3/3.2/4.4, doubling allowed, ≤ 2 bands | 2.3, 3.2, 4.4, 5.5, 6.4 (2× blue), 7.6, 8.8, 10.8, 13.4; each ≥ 15 % above the previous |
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
| T19 | Changeover order | Plan B: RDL 2 × 13.5, shoulder press 2 × 8, Bulgarian 11.5 + row 13.5 | order RDL → press → Bulgarian/row (4 re-dials); RDL → Bulgarian/row → press would need 3 but puts the secondary superset before a main one, so main-first wins |
| T20 | Assessment | Floor press ramp 6.5×12 RIR 6, 9×12 RIR 4, 10×12 RIR 2 | start 10 kg, range 8–12, target 9–10 |
| T21 | Idempotent log | Same `clientLogId` twice | one log; 2nd answer 200 `duplicate: true`, same body |
| T22 | Offline log for a regenerated session | Session regenerated (planVersion 2), log references planVersion 1 | accepted; evaluation uses the logged values |
| T23 | New equipment | Pull-up bar added (capability PULLUP_BAR) | pull-up exercises become eligible (catalog, review), no code change |
| T24 | Review validation | Proposal uses `pullup` without PULLUP_BAR, sets beyond max | rejected with field errors; approve disabled |
| T25 | LLM down | Gateway throws UNAVAILABLE | review FAILED, retried daily until the block ends, block rolls over by rules |
| T26 | Hold progression | Plank target 45 s, `seconds_max` 60; logged 45/45 s reserve 10 s; next time reserve 20 s; then 0 s; then 40/38 s twice | 50 s → 60 s → hold → 55 s; at 60 s with reserve ≥ 10 s → side plank (VARIATION_SWITCH) |
| T27 | Unlock | Bulgarian split squat logged 2 × 11.5 kg × 12, RIR 1 | single-leg box squat `READY`, event UNLOCKED, plan unchanged; progress bar full |
| T28 | Review rung eligibility | Changes to *Klimmzug* (LOCKED), *Pike Push-up* (NEXT), *Seitstütz* (READY), *Kniebeuge* (MASTERED) | first two rejected (*gesperrt* / *noch nicht freigeschaltet*), last two valid |
| T29 | Partial approval | 4 model changes, 3 ticked, 1 own change (rounds 3 → 4) | next block = current templates + the 3 + the own change; the combined plan is validated (time cap); unticked change stored `accepted = false` |
| T30 | Review timing | Block 2 of 4 weeks; deload week starts Monday | review created Monday 05:45; not decided by block end → block 3 starts by rules, review still applicable *ab nächster Einheit* |
| T31 | Pairing rule | Template edit pairs Bulgarian split squat with two dumbbells and the one-arm row; separately: row stalls at 24 kg, next rung is the bent-over two-dumbbell row | edit rejected (*Hanteln passen nicht zusammen*); stall → technique ladder (pause), no automatic switch |

Plus property tests: generated sessions never exceed `session_minutes + 2`, loads are always real steps/levels,
every session has a PREHAB slot, A + B together cover all patterns except V_PULL (until `PULLUP_BAR`), a track has at
most one slot per template, no superset breaks the pairing rule.

---

## 5. API

The contract is **`src/main/resources/static/fitness/openapi.yaml`** (OpenAPI 3.1). Summary:

| Method + path | Purpose |
|---|---|
| `POST /api/fitness/devices/pair` | Exchange a one-time pairing code for a device token (no auth, rate-limited) |
| `GET /api/fitness/me` | Profile, settings, app config (`minAppVersion`), device info |
| `GET /api/fitness/sessions/next` | The next session, fully resolved (exercises, sets, target reps, load as real step or band combo + grip step and hold, rest, cues, image URLs, setup list, changeover hints, assessment ladders) |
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
`openapi.yaml` (`com.networknt:json-schema-validator`, OpenAPI 3.1 dialect); the app generates its TypeScript types
from the same file (`openapi-typescript`). The yaml is copied into the app repo by a script, pinned by hash.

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

1. In plan-man (*Training → Einstellungen → Gerät koppeln*), already logged in via Authelia + fingerprint, *Gerät koppeln*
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

Not Authelia: its session (2 h idle / 12 h) expires while the phone is offline, and the 302 to the login page breaks
`fetch` and background sync silently. The token only opens the fitness API.

### 6.5 UX (German UI, Freeletics-like)

| Screen | Content |
|---|---|
| **Heute** | Title (*Plan A · Ganzkörper*), ≈ 29 min, 6 Übungen; week progress (1/3); football chip; **Setup-Liste**; exercise list with thumbnail, sets × reps, load; big **Start**; *Verschieben / Überspringen*; sync status |
| **Aufwärmen** | 3 min, 5 moves, countdown, *Überspringen* |
| **Übung** | Start/end images alternating every 1 s; 2–3 cues; *Satz 2 von 3*; target reps + load (*16 kg*, *Grün · Griff kurz*, hold badge *Band um die Füße*); superset label (A1/A2); big **Satz erledigt**. Holds: **Halten starten** (countdown to the target; *Abbrechen* logs the seconds held) |
| **Satz eintragen** (bottom sheet) | Prefilled; reps ±; load ± only between real dumbbell steps / band levels / grip steps; *Wie viele Wiederholungen wären noch gegangen?* **0 · 1 · 2 · 3+**. Holds: seconds held ±5 and *Wie lange hättest du noch halten können?* **0 s · ~10 s · 20 s+**; *Speichern* |
| **Pause** | Big countdown (timestamp-based), **+30 s**, *Überspringen*, preview *Als Nächstes*; vibration + sound at 0 |
| **Umbau** | Changeover hint between supersets (*Beide Hanteln auf 10 kg stellen*), *Bereit* |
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

Rule: **every exercise, warm-up moves included, has a start and an end image before it can be used in a plan** (catalog validation; the
engine never schedules an exercise without both). Images show the movement **with the equipment you actually use**.

### 7.1 Sources and storage

- **free-exercise-db** (`github.com/yuhonas/free-exercise-db`, Unlicense / public domain), pinned commit
  `c1909770434fa72c855a81faf0b5a65d6372da56`; `exercises/<id>/0.jpg` (start), `1.jpg` (end). Used **only if movement and
  equipment match** (a bench instead of a chair or a box instead of a stair step is fine; cable instead of band,
  barbell or kettlebell instead of dumbbell is not).
- **Own figures** (`OWN_FIGURE`): a 3D figure for every exercise (§ 7.4), rendered outside plan-man by
  `tools/figures3d/` and committed: start and end still (720 × 480 JPEG) and an animation of one rep (WebM). Until
  1d they were 2D SVGs rendered by plan-man from pose JSON (prototype: `prototypes/tools/figures.mjs`).
- **Own photo** (`OWN_PHOTO`, optional): upload start/end in plan-man (*Programm → Übung → Eigenes Foto*), resized
  to 1024 px; replaces the photo or figure.
- **wger: dropped.** Checked 2026-12-13: the candidates (bird dog, pike push-up, dumbbell hip thrust, band face pull)
  are mostly one combined image instead of start/end, styles vary from AI renderings to commercial-looking 3D
  illustrations, and the origin of several is unclear despite the CC BY-SA tag.
- **Storage:** files on `/opt/appl/plan-man/data/fitness-media/<sha256>.<ext>` (read-write volume, backed up with
  `/opt/appl`), metadata in `fitness_media`. Seed photos are committed to plan-man (`src/main/resources/fitness-seed/`,
  ≈ 50 files, ≈ 3 MB), like the figures (`fitness-seed/animations/`, 125 files), and copied to the volume on startup
  if missing (`MediaSeeder`, idempotent by hash). Nothing is downloaded at runtime; the app never loads third-party
  URLs.
- **Sources page:** plan-man and the app (`GET /api/fitness/sources`).

### 7.2 Mapping (39 exercises incl. warm-up, all covered)

| Movement | Exercise (DE) | Image |
|---|---|---|
| Knie | Kniebeuge · Split Squat · Ausfallschritt rückwärts · Einbeinige Kniebeuge zum Sofa · Step-up | fedb `Bodyweight_Squat`, `Split_Squats`, `Dumbbell_Rear_Lunge`, `Single-Leg_High_Box_Squat`, `Dumbbell_Step_Ups` |
| Knie | Goblet Squat · Bulgarian Split Squat (one dumbbell at the chest) | own figures `goblet-squat` (fedb image shows a kettlebell), `bulgarian-goblet` (fedb shows two dumbbells) |
| Hüfte | Glute Bridge · Rumänisches Kreuzheben | fedb `Butt_Lift_Bridge`, `Stiff-Legged_Dumbbell_Deadlift` |
| Hüfte | Hip Thrust an der Sofakante · Einbeiniger Hip Thrust · Einbeiniges Kreuzheben | own figures `hip-thrust-sofa`, `single-leg-hip-thrust`, `single-leg-rdl` |
| Drücken | Liegestütze erhöht · Liegestütze · Füße erhöht · Floor Press | fedb `Incline_Push-Up`, `Pushups`, `Push-Ups_With_Feet_Elevated`, `Dumbbell_Floor_Press` |
| Drücken | Brustdrücken (Band) | own figure `band-chest-press` |
| Drücken über Kopf | Schulterdrücken sitzend · einarmig | fedb `Dumbbell_Shoulder_Press`, `Standing_Palm-In_One-Arm_Dumbbell_Press` |
| Drücken über Kopf | Pike Push-up · Füße erhöht | own figures `pike-push-up`, `pike-push-up-elevated` |
| Ziehen | Rudern einarmig (Stuhl) · Rudern vorgebeugt · Klimmzug Untergriff · Klimmzug | fedb `One-Arm_Dumbbell_Row`, `Bent_Over_Two-Dumbbell_Row`, `Chin-Up`, `Pullups` |
| Ziehen | Rudern sitzend (Band) · Latzug über Kopf (Band) · Einarmiger Latzug (Band) | own figures `band-row-seated`, `band-overhead-pulldown`, `single-arm-band-pulldown` |
| Schulter | Band Pull-Apart · Reverse Flys | fedb `Band_Pull_Apart`, `Reverse_Flyes` |
| Schulter | Face Pull sitzend (Band) · Außenrotation (Band) | own figures `face-pull-seated`, `band-external-rotation` (fedb `External_Rotation_with_Band` ties the band to a post) |
| Rumpf | Unterarmstütz · Seitstütz · Dead Bug | fedb `Plank`, `Side_Bridge`, `Dead_Bug` |
| Rumpf | Bird Dog · Pallof Press (Band, needs a door anchor) | own figures `bird-dog`, `pallof-press` |
| Fußball | Nordic Curl halbe Strecke · Nordic Curl · mit Hochziehen | own figures `nordic-curl-partial`, `nordic-curl`, `nordic-curl-full` (sofa, chair) |
| Fußball | Copenhagen Plank kurz · Copenhagen Plank · Copenhagen Adduktion | own figures `copenhagen-plank-short`, `copenhagen-plank`, `copenhagen-adduction` |
| Aufwärmen | Armkreisen · Hüftbeuger-Dehnung (plus Kniebeuge, Band Pull-Apart and Latzug über Kopf from above) | fedb `Arm_Circles`, `Kneeling_Hip_Flexor` |

45 exercises (incl. warm-up moves): 24 photos, 21 own figures, 0 gaps. Variants that differ only in technique (pause, 1½ reps, slow eccentric) reuse the
images of their exercise.

### 7.4 Animated figures (phase 1d)

Start/end images leave some exercises unclear: both split squat photos show the bottom position, and a stick figure
does not show where it faces. Every exercise gets a short looping animation of one rep instead; the still frames
stay for plan-man pages, as the poster frame and for *reduced motion*.

Prototype (2026-12-16): `prototypes/tools/anim.mjs` blends the existing two poses joint angle by joint angle (eased,
start → end → start), mirrors near/far limbs for ALTERNATING exercises (bird dog, dead bug: start → one side → start
→ other side) and draws a **mannequin** (skin, shirt, shorts, shoes, hair and nose show the facing direction, far
limbs paler). Result on a contact sheet: clear for movements in the side plane (split squats, RDL, Nordic curl,
bird dog, face pull, rows, presses); **not clear for movements in depth** (Pallof press: the band pulls sideways;
external rotation, band pull-apart, reverse flys, arm circles): those need a front or top view.

Steps in 1d:

1. **3D spike, time-boxed to 0.5 pd:** headless Blender (Docker) with a CC0 rigged human, posed by IK targets
   (pelvis, hands, feet, like the 2D poses) plus simple props; split squat and Pallof press from a ¾ camera, rendered
   to a 3 s WebM loop + poster. Shown next to the 2D mannequin on one page; the user picks. 3D wins if it looks
   clearly more real and handles depth movements by camera angle alone; 2D wins on size, speed and band colours.
2. **One renderer outside Java:** the chosen tool (Node for 2D, Blender for 3D) runs as a build-time script in
   plan-man; its output is committed under `fitness-seed/` and copied by `MediaSeeder` like the photos. The Java figure
   renderer goes. Band colour: 2D SVGs use a placeholder colour that plan-man replaces with the configured one when
   serving; 3D renders one file per band colour in use.
3. **All 45 exercises animated:** 24 new pose sets for the photo exercises (split squat is in the prototype), a third
   keyframe where the path is not a straight blend, a front or top view for the depth movements. Tempo: 2 s down,
   1 s up, holds static with the start pose shown.
4. **Format:** 2D = animated SVG (SMIL `animate` on `d`, ~16 sampled frames, every part a path with fixed structure,
   a few KB); 3D = WebM (VP9, 480 × 320, ~100–200 kB) + poster. The app inlines the SVG or plays the video muted
   in a loop; tap pauses; `prefers-reduced-motion` shows start and end frames.
5. **Clarity check by the user:** plan-man *Programm → Übung* shows the animation with *passt / unklar*; until
   accepted the exercise keeps its current images. The free-exercise-db photos stay available as a second view.
6. `fitness_media` gets `kind` (STILL, ANIMATION); the API's `images` gain an `animation` entry (contract change,
   minor version).

**Decision (2026-12-17): 3D.** The user picked 3D after the spike. Posing rules from the spike review:

- Every hand gets an explicit orientation (Copy Rotation from its IK target); left to IK, the wrist roll looks wrong.
- Hands match the load: dumbbell exercises hold a dumbbell prop (size from the plan's load), band exercises a fist
  around the band, bodyweight exercises open hands placed where the cue says (on the hips, on the floor, crossed).
  Fists close joint by joint (about 60/95/55°, thumb over the fingers), not with one angle for all joints.
- Joints that must stay still (elbows at the sides in rotations, knees in hinges) are computed exactly from the bone
  lengths and the IK target sits at the real forearm or shin length; otherwise IK moves the "fixed" joint.
- Camera per exercise: the moving part has to move across the picture, not towards the camera. Rotations and
  pull-aparts are seen from the front, a little above and to the side; hinges, squats and lunges from the side.
- Supports must read as what the text says: a forearm on the floor that points at the camera is foreshortened and
  looks like a straight arm (side plank and Copenhagen planks until 2026-12-27). Every figure is checked against its
  setup text and cues (knee on the chair or not, free leg bent or straight, grip, head position).

**As built (2026-12-17)**, differences from steps 2–6:

- **One band colour** (neutral orange) instead of one file per colour: the user has 3 bands and 8 levels including
  combinations, which would multiply the clips; the band level stays a chip next to the load in the app.
- **720 × 480** instead of 480 × 320 (sharp on the phone at 30–150 kB). Holds are one still, no video.
- Alternating exercises (bird dog, dead bug, reverse lunge, step-up) show one side in the end still; the clip plays
  both sides. Paths that are not a straight blend get extra keys in the exercise function (step-up, Nordic curl
  catch, arm circles).
- The 2D prototype script `prototypes/tools/anim.mjs` is removed (its input, the pose JSONs, went with the Java
  renderer).

---

## 8. LLM review (per block)

### 8.1 Flow

1. **Job** `FitnessReviewJob`: cron `0 45 5 * * *` (daily, after the weekly review at 05:30). When the active block
   enters its deload week (planned or early, § 4.8) it creates the review for that block; a `FAILED` one is retried
   daily until the block ends. `JobStatus` `fitness_review`. By then the build weeks are complete, and there is a week
   left to decide.
2. **Aggregation** (`fitness.analytics`): the block's build weeks, per-exercise trend, volume per muscle per week vs
   bounds, adherence, effort/soreness, pain flags, football weeks, equipment, tracks with rung status (§ 4.6.2),
   engine bounds, current templates (JSON, ≈ 8–15 k tokens).
3. **Call:** `AnthropicGateway.structured("claude-opus-5-5", "fitness-review", SYSTEM, content, FitnessReviewDraft.class,
   Effort.MEDIUM, 16000, 3 min)`. Cost ≈ $0.10–0.20 per block (≈ every 5 weeks).
4. **Validation** by the engine (`ReviewValidator`): each change on its own, then the plan that results from the
   current templates plus all ticked changes → `validation_json` per change.
5. **Notification** *Trainings-Review Block 2 bereit* → plan-man *Training → Review*: one checkbox per change
   (all ticked by default), re-validated on every toggle; edits in the collapsed *Ganzen Plan bearbeiten* table are
   stored as extra changes (`origin USER`); **n übernehmen** (only without errors) or **Verwerfen**. History of past
   reviews (*2 von 3 übernommen*).
6. **Apply** on approval: new `fitness_block` (`origin REVIEW`) = current templates + accepted changes in order,
   starting after the deload week; approved after the block ended → applied *ab nächster Einheit* to the block the
   rules started. New exercises start `calibrating` (start load via variation `load_factor` or e1RM of the related
   exercise).
7. **Without LLM** (no key, billing, outage, discarded): at block end the engine creates the next block itself:
   same templates, stall-driven variation switches, volume rules (§ 4.8).

### 8.2 Prompt draft

```text
SYSTEM
You are a strength coach reviewing one training block (4-6 weeks) of home training for a single beginner lifter
(goal: muscle and strength, shoulder health; trains at home with adjustable dumbbells, light flat bands held under the
feet or between the hands (no anchor), chair, sofa edge, stair step, floor). You review data; you do not chat.

Rules you must follow:
- Return a list of individual changes to the current templates. Each change must make sense on its own:
  the user accepts or rejects each one separately. Return an empty list if the plan should stay.
- A new exercise must come from `tracks` with status CURRENT, READY or MASTERED, or be an ALTERNATIVE;
  never NEXT, LATER or LOCKED. Keep each slot in its track unless you switch to an alternative.
- Keep the template structure: 2 templates (A, B), each 3 supersets of 2 exercises, each template contains
  exactly one PREHAB exercise; A and B together cover KNEE, HIP, H_PUSH, H_PULL, V_PUSH, V_PULL, PREHAB, CORE.
- Stay within `bounds` (sets per slot, rep ranges, weekly sets per muscle group, block length 4–6 weeks with the
  deload in the last week, session time limit).
- Never increase load on an exercise affected by an open pain flag; prefer a variation that relieves the location.
- Do not prescribe loads: the rule engine sets loads from the progression state. You choose exercises, sets,
  rep ranges, RIR targets and weekly volume changes.
- Prefer few changes (at most 6): change an exercise only for a stall, a pain flag, a READY rung, boredom after
  ≥ 2 blocks, or a clear imbalance. Give each change one short reason.
- Write all free text in German (Austrian usage is fine), short and concrete, addressed with "du".
- If the data is too thin (fewer than 6 sessions), keep the current plan and say so.

USER
<block_data>{ … aggregated JSON … }</block_data>
Return the review as JSON matching the schema.
```

### 8.3 Output schema (Java record → JSON schema via the SDK; shown as JSON Schema)

A flat change object with a `kind` and the fields that kind needs (the validator rejects missing or extra fields per
kind); this keeps the schema simple for structured output and lets plan-man apply any subset.

```json
{
  "type": "object",
  "required": ["assessment", "changes", "confidence"],
  "properties": {
    "assessment": {
      "type": "object",
      "required": ["summary", "highlights", "concerns"],
      "properties": {
        "summary":    { "type": "string", "maxLength": 400 },
        "highlights": { "type": "array", "items": { "type": "string" }, "maxItems": 3 },
        "concerns":   { "type": "array", "items": { "type": "string" }, "maxItems": 3 }
      }
    },
    "changes": {
      "type": "array", "maxItems": 6,
      "items": {
        "type": "object",
        "required": ["kind", "reason"],
        "properties": {
          "kind": { "enum": ["EXERCISE", "TECHNIQUE", "REPS", "ROUNDS", "VOLUME", "BLOCK_WEEKS"] },
          "templateCode": { "enum": ["A", "B"] },
          "slotPosition": { "type": "integer", "minimum": 1, "maximum": 6 },
          "toExerciseId": { "type": "string" },
          "technique": { "enum": ["NORMAL", "SLOW_ECCENTRIC", "PAUSE", "ONE_AND_HALF"] },
          "repMin": { "type": "integer", "minimum": 5, "maximum": 25 },
          "repMax": { "type": "integer", "minimum": 6, "maximum": 30 },
          "sets": { "type": "integer", "minimum": 1, "maximum": 4 },
          "rirTarget": { "type": "integer", "minimum": 0, "maximum": 4 },
          "muscleGroup": { "enum": ["CHEST","LATS","UPPER_BACK","FRONT_DELTS","SIDE_REAR_DELTS","ROTATOR_CUFF","TRICEPS","BICEPS","QUADS","GLUTES","HAMSTRINGS","ADDUCTORS","CALVES","CORE"] },
          "weeklySetsDelta": { "type": "integer", "minimum": -2, "maximum": 2 },
          "weeks": { "type": "integer", "minimum": 4, "maximum": 6 },
          "reason": { "type": "string", "maxLength": 120 }
        }
      }
    },
    "confidence": { "enum": ["low", "medium", "high"] }
  }
}
```

| `kind` | Required fields | Example (shown in German) |
|---|---|---|
| `EXERCISE` | `templateCode`, `slotPosition`, `toExerciseId` (+ optional `repMin`/`repMax`) | *Hip Thrust → Einbeiniger Hip Thrust, 10–12 Wdh.* |
| `TECHNIQUE` | `templateCode`, `slotPosition`, `technique` (+ optional reps) | *Floor Press → mit Pause, 6–10 Wdh.* |
| `REPS` | `templateCode`, `slotPosition`, `repMin`, `repMax` (+ optional `rirTarget`) | *Rudern (Band): 10–12 Wdh.* |
| `ROUNDS` | `templateCode`, `slotPosition`, `sets` | *Kniender Latzug: 3 → 4 Runden* |
| `VOLUME` | `muscleGroup`, `weeklySetsDelta` | *Gesäß: +1 Satz pro Woche* |
| `BLOCK_WEEKS` | `weeks` | *Block 3: 5 Wochen* |

### 8.4 Validation by the rule engine

| Check | Scope | Error / warning |
|---|---|---|
| Fields match the `kind`; slot exists | change | error |
| `toExerciseId` exists, is active, its capabilities are owned | change | error (*gesperrt, Klimmzugstange fehlt*) |
| `toExerciseId` is in the slot's track with status CURRENT, READY or MASTERED, or an ALTERNATIVE of the current exercise | change | error (*noch nicht freigeschaltet*) |
| Exercise pattern = slot pattern | change | error |
| Sets, rep ranges, RIR within bounds; `repMin < repMax` | change | error |
| New exercise loads a location with an open pain flag (severity ≥ 2) and does not relieve it | change | error |
| Two ticked changes set the same field of the same slot | combined | error (*widerspricht Änderung 2*) |
| Each template 3 supersets × 2, exactly one PREHAB; A ∪ B covers all patterns except V_PULL (until `PULLUP_BAR`); at most one slot per track and template; pairing rule (§ 4.2) | combined | error |
| Weekly sets per muscle group within [min, max] | combined | error |
| Estimated session duration ≤ `session_minutes + 2` | combined | error |
| More than 3 exercise changes in one block | combined | warning |
| `confidence: low` | review | warning, shown prominently |

Validation runs server-side on every toggle or edit (`fetch` + fragment). *n übernehmen* is disabled while errors
remain. The raw model output stays in `output_json`; what was applied is the set of changes with `accepted = true`.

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
  - "traefik.http.routers.planman-fitness-pair.entrypoints=websecure"
  - "traefik.http.routers.planman-fitness-pair.tls.certresolver=myresolver"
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

The node image is pinned by digest in the Jenkinsfile (Renovate).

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

## 10. Risks and open points

| Risk / open point | Mitigation |
|---|---|
| **Band values are nominal** (latex tension depends on stretch and wears off; shop values at 100 % stretch) | Progression is driven by reps/RIR, not kg; values and ladder editable; grip steps absorb gaps; check D8 placeholders on delivery |
| **RIR estimates of a beginner** are unreliable | Conservative RIR targets in weeks 1–2; assessment ramp capped at 4 sets; miss rule needs 2 sessions before a load-down |
| **30-minute cap limits volume** | Supersets; rounds before new exercises; volume bounds sized for 30 min; review may propose swaps, not longer sessions |
| **Big relative jumps at light dumbbell steps** (2.5 → 3.5 kg = +40 %) | Reps after a step-up computed from e1RM, not reset blindly; band/bodyweight alternatives for very light movements (prehab) |
| **Band slips off the feet or snaps** | Setup cue: shoes on, band centred under or around both soles; check the band for nicks at each block start; replace a band with visible nicks |
| **Own figures look too simple to learn technique** | Start/end pose + 2–3 cues; photos where an exact match exists; own photo can replace any image; pose definitions are data, so a figure is fixed without a release |
| **No full-context test in plan-man** (bean wiring) | `@Autowired` on two-constructor beans; watch `docker logs plan-man` after deploy; consider one `@SpringBootTest` smoke test with Testcontainers MariaDB (like kids-dashboard) |
| **Health data sent to Anthropic** (pain flags, effort) | Same category as the existing weekly review; only aggregates, no names |
| **Timer while the app is in the background** | Wake lock; timestamp-based timers; beep on return; documented limitation |
| **Lost phone** | Revoke the device in plan-man; token is fitness-only |
| **Logs only on the phone until sync** | Visible sync status; prefetch + outbox; plan-man reachable via Headscale anywhere |
| **Usage** (DISMISSED pattern: unused stacks get removed) | 30-day check; the app replaces Freeletics, so there is a real daily-use path |
| **`AnthropicGateway` lives in `service.health`** | Acceptable dependency; optional later refactor to a shared `ai` package |
| Open: which stair step / chair for Bulgarian split squat and step-ups (height) | Asked during assessment setup (*Einstellungen → Zu Hause*) |
| Open: mat available? | Assumed yes (*Boden/Matte*) |
