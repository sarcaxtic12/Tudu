# SPEC.md — Tudu Functional & Technical Specification (v1 + Tactile Engine Overhaul)

> **Scope:** Authoritative contract for Tudu v1 (`com.hyder.tudu`), including the completed Phases 1–6 Obsidian Charcoal & Full-Stack UI/UX Upgrade, v0.5 Polish, and the **Tactile UI/UX Engine Overhaul** (`mobile/tactile/`). **Year Wrapped (v2)** is explicitly out of scope for v1 (see [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md)).

---

## 1. Cross-Cutting Domain Invariants

1. **Client-Generated RFC 9562 UUIDv7 Primary Keys:** Every domain entity uses a monotonic UUIDv7 (`TEXT` 36-char on server JSON API, 16-byte `BLOB` in Android Room SQLite) so offline creation requires zero ID rewriting and composite keyset pagination breaks ties deterministically.
2. **Tri-Partite Temporal Contract:** Every activity record stores:
   - `occurred_at_utc` (INTEGER epoch ms)
   - `tz_iana` (TEXT, e.g. `'America/Toronto'`)
   - `logical_date` (TEXT `'YYYY-MM-DD'`, computed using configurable logical day cutoff, default `04:00` local time).
3. **Exact Integer Money (ISO 4217):** Zero floating-point math. All amounts store `amount_minor` (`INTEGER` signed minor units; CAD cents) + `currency_code` (`CHAR(3)`, default `'CAD'`) + `home_amount_minor` (CAD snapshot).
4. **Irreversible v1 Capture Columns (Future-Proofing for v2 Wrapped):**
   - `tasks`: `initial_due_local_date` (immutable once set), `reschedule_count`, `estimated_sec`, `first_started_at_utc`.
   - `focus_segments`: `task_id`, `overtime_sec`, `termination_reason` (`completed_on_time | completed_early | completed_overtime | abandoned | skipped`), plus child table `focus_pauses`.
   - `budget_allocations`: `initial_assigned_minor` (frozen at month start) alongside `current_assigned_minor`, plus `envelope_kind` and `rollover_policy`.
5. **Single-Transaction Server Atomicity:** Every server write executes inside `BEGIN IMMEDIATE` and atomically writes: (a) Tier 1 operational row, (b) Tier 2 append-only `domain_events` row (`schema_version = 1`), and (c) `sync_changelog` row (`server_seq INTEGER PRIMARY KEY AUTOINCREMENT`).
6. **Pinned `user_settings` Singleton:** Both server SQLite (Migration v2) and Room (Migration v3) store the singleton `user_settings` row (`id = 'default'`) containing `profile_json`, `preferences_json`, `spend_settings_json`, `app_settings_json`, `base_tags_json`, `custom_tags_json`, and `avatar_data_uri` (validated to `<= 160_000` characters / `<= 160 KB` on sync push and workspace import). `user_settings` is a **pinned entity** — never evicted by Android's 95-day cleanup.

---

## 2. Tab 1 — Tasks (Priority Execution & Calibration Archive)

### 2.1 Data & Fields
- **Fields:** `title`, **3-tier priority** (`1=High`, `2=Medium`, `3=None`; legacy `4` migrated to `3` in Server Migration v2 & Room Migration v3), `due_local_date`, `due_time_local` (Migration v2/v3), `reminder_at_utc`, `reminder_preset` (default `'off'`), `reminder_custom_value`, `reminder_custom_unit`, `estimated_sec`, `notes`, `subtasks` (ordered checklist items), `tags` (JSON array with default base tags `["Assignment","Exam","Final","Study","Work","Prayer"]` plus user `custom_tags`), `recurrence_rule_id` + expanded RRULE config.
- **Unscheduled Defaults & Pickers:** New tasks default to **no due date / no time / no reminder** (`dueDateLocal = null`, `dueTimeLocal = null`, `reminderPreset = OFF`) via universal `TaskDraft.toTask(...)`. Toggling the schedule/reminder button off cleanly clears date, time, and reminder fields. Date and time selection uses universal `TuduDatePickerField`/`TuduDatePickerModal` (directional month slide + `0.97f` depth scale + fade + spring-gliding day selection indicator) and `TuduTimePickerField`/`TuduTimePickerModal` rendered inside the root-scoped `TuduModalOverlayHost`.
- **Wrapped Chip Rows:** Base/custom tag chip flows use `TuduChipFlowRow` with `compactVerticalApron` to avoid double vertical apron spacing.
- **12 `ReminderPreset` Options:** `OFF`, `AT_DUE_TIME`, `5m`, `10m`, `15m`, `30m`, `1h`, `2h`, `1d 9am`, `2d 9am`, `1w`, and `CUSTOM`.
- **Expanded Recurrence Rules (`RecurrenceFrequency` / `RecurrenceEndMode`):**
  - `RecurrenceFrequency`: `NONE`, `DAILY`, `WEEKDAYS`, `WEEKLY` (with optional `BYDAY` day-of-week set), `MONTHLY` (month-end clamping), `YEARLY` (leap-day clamping).
  - `RecurrenceEndMode`: `FOREVER`, `UNTIL_DATE`, supporting optional `startDate` / `endDate`.
- **High-Priority Pinning:** High-priority (`priority = 1`) open tasks auto-pin to the top of Tab 1 with a steel-silver (`#C4D0E0` dark / `#566370` light) accent treatment and pin glyph (visually capped at 3 before a `+N more pinned` expander).
- **Pill-Shaped Task Rows & Two-Tap Subtasks:** Task rows use full-pill geometry (`CircleShape`) with two-tap expansion revealing indented `TuduSubtaskConnectorRow` (`↳`) subtask pills.
- **Recurring Rollover:** Missed recurring tasks automatically roll over to the next logical day marked **Overdue** without losing their `recurrence_rule_id` linkage.
- **Logical-Day Midnight Archive:** Completed tasks stay visible and crossed out until the logical day cutoff (default `04:00` local, configurable in Settings), then auto-archive into a collapsed Archive pill at the bottom of Tab 1.
- **Estimated vs. Actual Calibration:** Expanding the Archive pill reveals completed tasks executed in Tab 2 with a paired horizontal bar comparing `estimated_sec` vs. `actual_active_sec` (Reference-Class Forecasting feedback).
- **Tab 1 ↔ Tab 2 Bridge:** Every task row supports swipe-left or detail action **"Run in Segmenter →"**; executing a linked block sets `tasks.first_started_at_utc` on first run and rolls actual focus seconds back to the task's calibration summary.

---

## 3. Tab 2 — Focus / Work Segmenter

### 3.1 Scheduling & Timeline Engine
- **Daily Work Window:** User configures `window_start` and `window_end` (e.g., `09:00–17:30`).
- **Modes:** **Round-Robin** (default interleaved task switching) + **Focus Mode** toggle (contiguous blocks) + drag-handle reorder with live downstream timestamp ripple.
- **Hybrid Logarithmic Block Scaling:** Work block card heights scale sub-linearly so 5–15m blocks remain tappable (>=48dp) and 120m blocks stay scannable:
  `H_work(m) = clamp(68 + 36 * ln(m / 15 + 1), 68, 156)` dp.
- **Focus Break Bank & Per-Break Custom Duration Overrides:** Auto-placed Break Connector Pills between work blocks support both global defaults and per-break custom duration overrides (`5m | 10m | 15m | custom | Skip`). A **Break Bank** tracks unused/banked break time across the active session when breaks are shortened or skipped, surfacing banked minutes cleanly inside the timeline and Block-End Decision Sheet.
- **Edge-Case Rules:**
  - **Overflow:** When scheduled tasks exceed `window_end`, prompt: `Extend End` | `Scale Down` | `Defer`.
  - **Late Start:** Configurable silent tolerance threshold in Settings (default `5m`). Beyond threshold, prompt to shift window, trim breaks, or scale blocks.
  - **Pause Tracking:** Every pause records `(paused_at_utc, resumed_at_utc, reason_tag)` in `focus_pauses`. Pauses `> 5m` prompt `Shift Schedule` vs. `Trim Breaks`.
  - **Small Tail Merging:** Trailing slivers `<= 10m` automatically merge into the preceding work block.
  - **Mid-Session Editing:** Remaining unstarted blocks can be reordered, resized, or edited while a block is active.
  - **Early Completion:** Tapping Done before `00:00` records `termination_reason = 'completed_early'` and opens a time-reclaim prompt (`Start Next Early` | `Bank Buffer` | `Keep Schedule`).

### 3.2 Live Timer, Overtime & Block-End Decision Sheet
- **OS Surface (Android 16/17):** `specialUse` Foreground Service + `Notification.ProgressStyle` Live Updates (`setRequestPromotedOngoing(true)`, `setChronometerCountDown(true)`, max **3** notification actions: `Take Break`, `+5m`, `Keep Going`). Uses `SCHEDULE_EXACT_ALARM` with graceful fallback to Foreground Service ticker + `setAndAllowWhileIdle()`.
- **Active Focus Timer Mini-Bar:** Off-tab floating pill above the dock with block title, tabular `MM:SS` readout, and a `36dp` circular Canvas progress ring (`slateFocus` / `alertAccent` on overtime) wrapping the Pause/Play control.
- **Silent Auto-Overtime at `00:00`:** Never stops or discards time. Immediately flips to a live count-up overtime stopwatch (`+00:01...`) in mauve-ash (`alertAccent` `#C2A6BC` dark / `#6C2847` light), updates Live Update chronometer to count-up (`setChronometerCountDown(false)`), and raises the bottom-anchored Liquid Glass **Block-End Decision Sheet**.
- **Block-End Decision Sheet (Compact 3-Row Layout):**
  1. Read-only header: block title + live tabular `+MM:SS overtime` pill + `Up next: <break/task>`.
  2. Two frosted dropdown pills side-by-side:
     - `Extend v`: popover with `+5m | +10m | +15m | Keep Going` + `Shift day | Trim next` toggle.
     - `Adjust v`: popover with `Skip break` | `Resize next` | `End early`.
  3. One primary full-width monochrome CTA pill (`Complete & Take Xm Break` or `Complete & Start Next`).
  - Decisions commit immediately with a non-blocking 4-second Undo pill above the dock.
- **Daily Session Summary:** Persisted to server history at end-of-day (total active focus, overtime, breaks adhered/skipped, estimated vs. actual delta).

---

## 4. Tab 3 — Spend (CAD Integer Cents, Notification Capture & Stats)

### 4.1 Budget Math, Rollover & Excluded Pile
- **Period & Active Days:** Weekly or Monthly budgets pro-rated across user-configured active days per week (`active_days_mask`, default `62` Mon–Fri 5-day vs. Sun–Sat 7-day).
- **Rollover Rules:**
  - Unspent daily allowance rolls forward to the next active day, optionally capped by `rollover_ceiling_minor`.
  - Daily overspend respects `overspend_handling` (`deduct_next_day` | `reset_at_cutoff`).
  - Off-day spend deducts from the overall monthly pool without distorting active-day daily allocation.
  - End-of-month surplus/deficit prompts custom rollover or banking to **Annual Savings** (tracked for v2 Year Wrapped).
- **Monthly Overrun Prompt:** When cumulative monthly spend exceeds the monthly budget, prompt to raise the monthly budget or lock it (remaining spend logs as over-budget in stats).
- **Excluded Large Purchase Pile:** Auto-flags transactions exceeding a configurable Settings threshold (e.g., `$150` CAD or `>40%` of monthly budget) plus manual 1-tap toggle (`Exclude from Daily Pace` / `Restore to Budget`) on any transaction. Stored cleanly outside operating daily burn while remaining visible in annual cash flow and Stats `Show Excluded` toggle.

### 4.2 Spend Settings (`14` Synced Fields) & Ingest Rules
Stored inside `user_settings.spend_settings_json` and enforced server-side in `spendRoutes.ts` / `budgetEngine.ts`:
1. `primary_currency` (default `'CAD'`)
2. `daily_allowance_minor` (integer minor units, default `0`)
3. `monthly_cap_minor` (integer minor units, default `0`)
4. `active_days_mask` (bitmask, default `62` Mon–Fri)
5. `rollover_enabled` (default `true`)
6. `rollover_ceiling_minor` (nullable integer minor units, default `null`)
7. `overspend_handling` (`'deduct_next_day' | 'reset_at_cutoff'`, default `'deduct_next_day'`)
8. `auto_detect_card_holds` (default `true`; when `false`, `PROVISIONAL_HOLD` is treated as `PURCHASE`)
9. `require_pending_approval` (default `true`; when `false`, high-confidence `>= 0.85` non-large new purchases post directly as `POSTED`)
10. `hold_auto_release_hours` (`48 | 72 | 168`, default `72`)
11. `auto_tag_by_merchant` (default `true`; when `false`, skips auto-categorizer and marks `UNCATEGORIZED`)
12. `round_up_spare_change` (default `false`; surfaces computed `virtual_round_up_minor` in stats/UI without mutating real ledger amounts)
13. `allowance_threshold_pct` (`0 | 80 | 90`, default `80`)
14. `weekly_spend_digest` (default `false`)

### 4.3 Android 17 Notification Engine & Pending Inbox
- **On-Device `NotificationListenerService` (Stateless):**
  - Strictly allowlisted packages: CIBC (`com.cibc.android.mobi`), Google Wallet (`com.google.android.apps.walletnfcrel`), and tight GMS fallback (`com.google.android.gms` requiring both currency token and card-network/`••••\d{4}` pattern). Ignore `com.google.android.apps.nbu.paisa.user`.
  - Read all 7 slots via `extras.getCharSequence(key)?.toString()` (prevents `SpannableString` null-cast trap).
  - Immediately drop `(sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0`.
  - Detect Android 15–17 OTP redaction dynamically (`android:string/redacted_notification_message` + fallback text check) and increment `redacted_counter` without requesting `RECEIVE_SENSITIVE_NOTIFICATIONS` by default.
  - Include an in-app **Android Setup Checklist** screen + **Raw Notification Capture Log** in Settings.
  - Write verbatim payload to local Room outbox (`raw_notification_outbox`) and flush to `labserver` over HTTPS.
- **Top-Bar Pending Inbox:** Every captured/reconciled transaction (unless auto-posted by `require_pending_approval = false`) enters the top-bar `N Pending` Inbox sheet before committing to the active ledger, featuring a 1-tap **`Approve All`** pill, inline category/split edit, and Merge/Keep Both/Dismiss diff cards for ambiguous matches.

### 4.4 Server-Side Parsing, Deduplication & 3-Tier Categorization
- **Bilingual Non-Purchase Filter (Gates 0–8, EN/FR):** Drop OS-redacted messages, OTP/OTVC, login/security alerts, fraud prompts, declined/NSF, bill reminders, Interac e-Transfers/account transfers, and `$0.00`/`$1.00` card verification holds. Isolate refunds/credits as `entry_type = 'REFUND_CREDIT'`. Suppress gas pump pre-auth release credits as `PREAUTH_RELEASE`.
- **12-Step Canadian Merchant Normalization:** Unicode NFKD ASCII folding, OC Transpo SRID canonicalization, POS prefix stripping (preserving `DD *`, `UBER *`, `IC*`), dynamic order-hash/phone/store-number/QPS/city-province/legal-suffix stripping, lowercase & punctuation normalization, and canonical Canadian brand alias lookup.
- **Discriminator-Guarded Similarity:** Protected discriminator tokens (`gas`, `fuel`, `wholesale`, `pharmacy`, `eats`, `trip`, `rides`, `prime`, `express`, `grocery`, `market`, `mobile`, `wireless`, `internet`, `home`, `liquor`, `optical`, `tire`, `auto`, `parking`, `transit`, `hotel`). Disagreement forces `S_merch = 0.15` and blocks auto-merge.
- **1-to-1 Bipartite CIBC-over-Wallet Deduplication:** Cross-source only (`WALLET ↔ CIBC`), same-source idempotency window `<= 90s`, overnight replay guard, FIFO tie-breaking, asymmetric time decay (`-3m` to `72h`, plus `72–120h` late-bank review), auto-merge at `S_standard >= 0.85` with `EXACT_AMT`, review queue at `0.62–0.85`, specialized state machines for gas holds, transit taps, tips, FX, and CIBC CSV reconciliation.
- **3-Tier Categorization Cascade (11 Core Categories + `NON_SPEND`):**
  - *Tier 1:* `user_merchant_rules` exact override (confidence `1.00`).
  - *Tier 1.5:* `llm_merchant_cache` (180-day TTL).
  - *Tier 2:* Canadian merchant dictionary (`0.95`) + bilingual venue regexes (`0.85–0.92`) + fuzzy `token_sort_ratio >= 92.0` (`0.85`).
  - *Tier 3:* Paid-Tier **`gemini-3.5-flash-lite`** via `@google/genai` with strict JSON schema (`thinking_level: "minimal"`, PII scrubbed; grounded retry on `< 0.65`).

### 4.5 Spend Stats View (Zero Pie/Donut Charts)
Ordered top-to-bottom in `bgSurface1` cards using CVD-safe colors + icons/45° hatching:
1. **Rollover & Banked Savings Hero:** Net rollover CAD + directional glyph + Banked YTD pill + `virtual_round_up_minor` readout when enabled + linear bullet track with Today's Pace notch and 45°-hatched overrun tail.
2. **Cumulative Daily Spend Pace:** Cumulative CAD line vs. dashed ideal diagonal + fixed top anti-occlusion scrub header.
3. **Category Breakdown:** 10dp 100% horizontal segmented pill strip + top 5 sorted horizontal bars (with Show All expander).
4. **Top Merchants Leaderboard:** Top 5 merchants with visit count pill, CAD total, and proportional micro-bar.
5. **6-Month Comparison Columns:** 6 vertical columns vs. horizontal dashed monthly cap line + `Show Excluded` toggle appending hatched caps.

---

## 5. Tab 4 — Menu Hub (`Profile | Account | Self-Hosted Setup | Server Controls | Preferences | Settings`)

The 4th tab (`TuduTab.MENU`) centralizes all personal, sync, theme, and domain settings using `TuduGroupedCard` and `TuduSettingsRow` (adapting to `MenuDensityStyle`: `GROUPED_CARDS`, `COMPACT_LIST`, `MINIMAL`), with a dynamic version footer (`Tudu vX.Y.Z` from `AppBuildInfo`) at the bottom of Menu:
- **Profile:** Avatar (compressed data URI `<= 160 KB`), display name, and personal profile metadata synced via `user_settings.profile_json`.
- **Account:** Local Storage (with safe on-demand **Clear Cache**), Backup & Restore (workspace export/import via `GET /api/v1/workspace/export`, `POST /api/v1/workspace/import`, and manual **Backup** trigger via `POST /api/v1/admin/backup`), and Danger Zone (`TuduDestructivePill`, e.g., Spend reset).
- **Self-Hosted Setup:** Server URL, Keystore-backed Bearer token, Test Connection, Sync Now, and Resync All.
- **Server Controls** *(visible only when connected)*: Live/24h host telemetry with Meridian-style silent auto-polling (`1s | 5s | 10s | Custom`, default `1s`, no `Manual`) in `MenuViewModel`, backed by a 5-minute `SAMPLE_MIN_INTERVAL_MS` throttle (`recordSampleIfDue`) in `server/src/services/hostHealthService.ts` protecting the 24h average ring buffer; fan speed control; allowlisted systemd services (chip flows using `TuduChipFlowRow` + `compactVerticalApron`); top processes; and typed-confirmation power controls (`RESTART` / `REBOOT` / `SHUTDOWN`).
- **Preferences:** Theme polarity (`Dark Charcoal`, `Light Porcelain`, `System`), **Glass Clarity** (`Regular | Tinted | Solid` — enforcing Light Porcelain APCA `|Lc| >= 75` / WCAG `>= 4.5:1` scrim floors `0.82` / `0.86` adaptive / `0.90` / `0.98`), High-Contrast toggle, Reduced Motion / Reduced Transparency, `MenuDensityStyle`, logical day cutoff, base/custom task tags, and notification preferences.
- **Settings:** Domain-specific controls including Focus window/breaks/late-start grace window, **Spend Settings (`14` synced fields)**, Android Setup Checklist, Raw Notification Capture Log, and **Check for updates** (triggers manual check against `GET /api/v1/app/latest-release` and opens the in-app update popup when a newer APK is staged on `labserver`).

---

## 6. Server HTTP API Contract (`127.0.0.1:4200` / Funnel `:10000`)

All `/api/*` routes except `GET /api/health` require `Authorization: Bearer <TUDU_API_TOKEN>` (fail-closed `401 Unauthorized`).

| Method & Path | Purpose |
|---|---|
| `GET /api/health` | Public minimal liveness check: `{ ok: true, version: "X.Y.Z" }` |
| `POST /api/v1/sync/push` | Idempotent batch push of client `sync_outbox` mutations (supports `task`, `focus_segment`, `focus_pause`, `envelope`, `budget_allocation`, `transaction`, `user_settings`; validates `avatar_data_uri <= 160_000` chars) |
| `GET /api/v1/sync/pull` | Monotonic `server_seq > :cursor` delta pull filtered by `floor_date` / `retention_floor_date` |
| `GET /api/v1/sync/bootstrap` | Windowed 90-day snapshot + pinned tables (`user_settings`, `balance_checkpoints`, `monthly_metric_rollups`) (recovery on `410 Gone`) |
| `GET /api/v1/archive/:domain` | On-demand composite keyset pagination `(logical_date DESC, id DESC)` for `>90d` history (`tasks`, `focus_segments`, `transactions`) |
| `GET /api/v1/workspace/export` | Full JSON workspace snapshot export (operational tables + `user_settings`) |
| `POST /api/v1/workspace/import` | Validated workspace snapshot import (`schema_version` 1–2; enforces `avatar_data_uri <= 160_000` chars) |
| `POST /api/v1/notifications/ingest` *(alias: `/api/v1/ingest/notification`)* | Raw CIBC/Wallet capture → filter → normalize → dedup → 3-tier categorize → Pending Inbox / auto-post per `spend_settings` |
| `GET /api/v1/inbox` | List pending inbox items & open review pairs (auto-releases stale holds per `hold_auto_release_hours`) |
| `POST /api/v1/inbox/approve-all` | Batch approve all `PENDING_INBOX` items |
| `POST /api/v1/inbox/:id/approve` | Approve single pending item with optional category, envelope, exclusion, merchant rule, and splits |
| `POST /api/v1/inbox/:id/dismiss` *(alias: `/api/v1/spend/inbox/:id/dismiss`)* | Dismiss single pending item and close open review pairs |
| `GET /api/v1/transactions/:id/splits` / `PUT /api/v1/transactions/:id/splits` | Read or replace exact-sum transaction splits |
| `POST /api/v1/spend/import/cibc-csv` | Monthly zero-login CIBC CSV statement reconciliation |
| `GET /api/v1/stats` *(alias: `/api/v1/spend/stats`)* | Aggregated bullet/pace/category/merchant/6-month stats (with `include_excluded` flag & `virtual_round_up_minor`) |
| `POST /api/v1/spend/reset` | Explicit `{ confirm: true }` soft-delete of active transactions, dismisses open review pairs, and clears `balance_checkpoints` |
| `POST /api/v1/admin/backup` | Triggered by `Menu → Backup`: executes atomic SQLite `VACUUM INTO` hot backup (retaining last 7) |
| `GET /api/v1/admin/server/health` | Fail-closed Bearer-auth live/24h host telemetry, fan speed, systemd services, and top processes via `tudu-host-helper` |
| `POST /api/v1/admin/server/fan` | Fail-closed Bearer-auth host fan speed control via `tudu-host-helper` |
| `POST /api/v1/admin/server/service` | Fail-closed Bearer-auth control for allowlisted non-critical systemd services (protected by denylist) |
| `POST /api/v1/admin/server/restart-tudu` | Fail-closed Bearer-auth typed-confirmation restart of the Tudu server service (`RESTART`) |
| `POST /api/v1/admin/server/reboot` | Fail-closed Bearer-auth typed-confirmation host reboot (`REBOOT`) |
| `POST /api/v1/admin/server/shutdown` | Fail-closed Bearer-auth typed-confirmation host shutdown (`SHUTDOWN`) |
| `GET /api/v1/app/latest-release` | Fail-closed Bearer-auth latest Android release metadata staged in `TUDU_RELEASES_DIR` (powers startup in-app update popup & Settings "Check for updates") |
| `GET /api/v1/app/latest-release/apk` | Fail-closed Bearer-auth APK download stream from `TUDU_RELEASES_DIR` for Android `FileProvider` + `REQUEST_INSTALL_PACKAGES` in-app install |

---

## 7. Authoritative Server SQLite WAL DDL Contract (`node:sqlite`)

Every connection executes on open:
```sql
PRAGMA journal_mode = WAL;
PRAGMA synchronous = FULL;
PRAGMA foreign_keys = ON;
PRAGMA busy_timeout = 5000;
PRAGMA cache_size = -16000;
```

### Migration v1 Core Tables
- `schema_migrations(version INTEGER PK, applied_at_utc INTEGER)`
- `sync_meta(key TEXT PK, value TEXT)`
- `applied_mutations(mutation_id TEXT PK, client_id TEXT, applied_at_utc INTEGER, server_seq INTEGER, result_json TEXT)`
- `tasks(id TEXT PK, recurrence_rule_id TEXT, title TEXT, priority INTEGER DEFAULT 3, status TEXT DEFAULT 'open', estimated_sec INTEGER, initial_due_local_date TEXT, due_local_date TEXT, reschedule_count INTEGER DEFAULT 0, reminder_at_utc INTEGER, notes TEXT, subtasks_json TEXT, tags_json TEXT, created_at_utc INTEGER, created_tz_iana TEXT, created_logical_date TEXT, first_started_at_utc INTEGER, completed_at_utc INTEGER, completed_logical_date TEXT, version INTEGER DEFAULT 1, server_seq INTEGER DEFAULT 0, deleted_at_utc INTEGER)`
- `focus_segments`, `focus_pauses`, `envelopes`, `budget_allocations`, `transactions`, `transaction_splits`, `raw_events`, `raw_event_links`, `user_merchant_rules`, `llm_merchant_cache`, `balance_checkpoints`, `sync_changelog`, `domain_events`, `monthly_metric_rollups`, `inbox_pairs`

### Migration v2 Additions (Server) & Migration v3 Additions (Room)
- **`tasks` new columns:**
  - `due_time_local TEXT`
  - `reminder_preset TEXT NOT NULL DEFAULT 'off'`
  - `reminder_custom_value INTEGER`
  - `reminder_custom_unit TEXT`
  - Priority normalization: `UPDATE tasks SET priority = 3 WHERE priority = 4;` (3-tier priority: `High=1, Medium=2, None=3`)
- **Pinned `user_settings` table:**
  ```sql
  CREATE TABLE IF NOT EXISTS user_settings (
    id TEXT PRIMARY KEY NOT NULL DEFAULT 'default',
    profile_json TEXT NOT NULL DEFAULT '{}',
    preferences_json TEXT NOT NULL DEFAULT '{}',
    spend_settings_json TEXT NOT NULL DEFAULT '{}',
    app_settings_json TEXT NOT NULL DEFAULT '{}',
    base_tags_json TEXT NOT NULL DEFAULT '["Assignment","Exam","Final","Study","Work","Prayer"]',
    custom_tags_json TEXT NOT NULL DEFAULT '[]',
    avatar_data_uri TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    server_seq INTEGER NOT NULL DEFAULT 0,
    updated_at_utc TEXT NOT NULL, -- INTEGER epoch ms in Room v3
    deleted_at_utc TEXT           -- INTEGER in Room v3
  );
  ```

*(Android Room 3 schema is at **`version = 3`**: Migration `1→2` added `raw_notification_outbox`; Migration `2→3` added the 4 `tasks` columns, normalized priority `4 → 3`, and created the pinned `user_settings` table with `sync_state` column. Room uses 16-byte `BLOB` UUIDv7 PKs where applicable, `PRAGMA auto_vacuum = INCREMENTAL;`, and a local-only `sync_outbox` table.)*
