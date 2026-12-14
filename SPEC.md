# SPEC.md — Tudu Functional & Technical Specification (v1: Phases 1–4)

> **Scope:** Authoritative contract for Tudu v1 (`com.hyder.tudu`). Phase 0 delivers the foundation, docs, skeletons, guardrails, ops, and CI/CD. Phases 1–4 implement the domain logic below. **Year Wrapped (v2)** is explicitly out of scope for v1 (see [AI_PROJECT_HANDBOOK.md](AI_PROJECT_HANDBOOK.md)).

---

## 1. Cross-Cutting Domain Invariants

1. **Client-Generated RFC 9562 UUIDv7 Primary Keys:** Every domain entity uses a monotonic UUIDv7 (`TEXT` 36-char on server JSON API, 16-byte `BLOB` in Android Room SQLite) so offline creation requires zero ID rewriting and composite keyset pagination breaks ties deterministically.
2. **Tri-Partite Temporal Contract:** Every activity record stores:
   - `occurred_at_utc` (INTEGER epoch ms)
   - `tz_iana` (TEXT, e.g. `'America/Toronto'`)
   - `logical_date` (TEXT `'YYYY-MM-DD'`, computed using configurable logical day cutoff, default `04:00` local time).
3. **Exact Integer Money (ISO 4217):** Zero floating-point math. All amounts store `amount_minor` (`INTEGER` signed minor units; CAD cents, outflow negative on ledger math or unsigned with `entry_type`) + `currency_code` (`CHAR(3)`, default `'CAD'`) + `home_amount_minor` (CAD snapshot).
4. **Irreversible v1 Capture Columns (Future-Proofing for v2 Wrapped):**
   - `tasks`: `initial_due_local_date` (immutable once set), `reschedule_count`, `estimated_sec`, `first_started_at_utc`.
   - `focus_segments`: `task_id`, `overtime_sec`, `termination_reason` (`completed_on_time | completed_early | completed_overtime | abandoned | skipped`), plus child table `focus_pauses`.
   - `budget_allocations`: `initial_assigned_minor` (frozen at month start) alongside `current_assigned_minor`, plus `envelope_kind` and `rollover_policy`.
5. **Single-Transaction Server Atomicity:** Every server write executes inside `BEGIN IMMEDIATE` and atomically writes: (a) Tier 1 operational row, (b) Tier 2 append-only `domain_events` row (`schema_version = 1`), and (c) `sync_changelog` row (`server_seq INTEGER PRIMARY KEY AUTOINCREMENT`).

---

## 2. Tab 1 — Tasks (Priority Execution & Calibration Archive)

### 2.1 Data & Fields
- **Fields:** `title`, `priority` (`1=High/Urgent`, `2=Medium`, `3=Normal`, `4=Low`), `due_local_date`, `reminder_at_utc` (persistent OS reminder for High-priority tasks), `estimated_sec`, `notes`, `subtasks` (ordered checklist items), `tags` (JSON array), `recurrence_rule_id` + RRULE config.
- **High-Priority Pinning:** High-priority (`priority = 1`) open tasks auto-pin to the top of Tab 1 with a muted amber (`#F2BE71` dark / `#9A4406` light) left accent rail and pin glyph (visually capped at 3 before a `+N more pinned` expander).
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
- **Customizable Breaks:** Auto-placed Break Connector Pills between work blocks (global default e.g. 5m/10m in Settings + inline 2-tap per-break override: `5m | 10m | 15m | Skip`).
- **Edge-Case Rules:**
  - **Overflow:** When scheduled tasks exceed `window_end`, prompt: `Extend End` | `Scale Down` | `Defer`.
  - **Late Start:** Configurable silent tolerance threshold in Settings (default `5m`). Beyond threshold, prompt to shift window, trim breaks, or scale blocks.
  - **Pause Tracking:** Every pause records `(paused_at_utc, resumed_at_utc, reason_tag)` in `focus_pauses`. Pauses `> 5m` prompt `Shift Schedule` vs. `Trim Breaks`.
  - **Small Tail Merging:** Trailing slivers `<= 10m` automatically merge into the preceding work block.
  - **Mid-Session Editing:** Remaining unstarted blocks can be reordered, resized, or edited while a block is active.
  - **Early Completion:** Tapping Done before `00:00` records `termination_reason = 'completed_early'` and opens a time-reclaim prompt (`Start Next Early` | `Bank Buffer` | `Keep Schedule`).

### 3.2 Live Timer, Overtime & Block-End Decision Sheet
- **OS Surface (Android 16/17):** `specialUse` Foreground Service + `Notification.ProgressStyle` Live Updates (`setRequestPromotedOngoing(true)`, `setChronometerCountDown(true)`, max **3** notification actions: `Take Break`, `+5m`, `Keep Going`). Uses `SCHEDULE_EXACT_ALARM` with graceful fallback to Foreground Service ticker + `setAndAllowWhileIdle()`.
- **Silent Auto-Overtime at `00:00`:** Never stops or discards time. Immediately flips to a live count-up overtime stopwatch (`+00:01...`) in amber (`#F2BE71`), updates Live Update chronometer to count-up (`setChronometerCountDown(false)`), and raises the bottom-anchored Liquid Glass **Block-End Decision Sheet**.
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
- **Period & Active Days:** Weekly or Monthly budgets pro-rated across user-configured active days per week (e.g., Mon–Fri 5-day vs. Sun–Sat 7-day). Global defaults in Settings with independent per-month overrides.
- **Rollover Rules:**
  - Unspent daily allowance rolls forward to the next active day.
  - Daily overspend deducts directly from the next active day.
  - Off-day spend deducts from the overall monthly pool without distorting active-day daily allocation.
  - End-of-month surplus/deficit prompts custom rollover or banking to **Annual Savings** (tracked for v2 Year Wrapped).
- **Monthly Overrun Prompt:** When cumulative monthly spend exceeds the monthly budget, prompt:
  1. Raise monthly budget (with recommended adjustment to restore normal daily splits), OR
  2. Lock budget (all remaining spend logs as over-budget in stats).
- **Excluded Large Purchase Pile:** Auto-flags transactions exceeding a configurable Settings threshold (e.g., `$150` CAD or `>40%` of monthly budget) plus manual 1-tap toggle (`Exclude from Daily Pace` / `Restore to Budget`) on any transaction. Stored cleanly outside operating daily burn while remaining visible in annual cash flow and Stats `Show Excluded` toggle.

### 4.2 Android 17 Notification Engine & Pending Inbox
- **On-Device `NotificationListenerService` (Stateless):**
  - Strictly allowlisted packages: CIBC (`com.cibc.android.mobi`), Google Wallet (`com.google.android.apps.walletnfcrel`), and tight GMS fallback (`com.google.android.gms` requiring both currency token and card-network/`••••\d{4}` pattern). Ignore `com.google.android.apps.nbu.paisa.user`.
  - Read all 7 slots via `extras.getCharSequence(key)?.toString()` (prevents `SpannableString` null-cast trap).
  - Immediately drop `(sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0`.
  - Detect Android 15–17 OTP redaction dynamically (`android:string/redacted_notification_message` + fallback text check) and increment `redacted_counter` without requesting `RECEIVE_SENSITIVE_NOTIFICATIONS` by default.
  - Include an in-app **Android Setup Checklist** screen (Notification Access, Restricted Settings unlock for sideloads, battery/Doze exemption, CIBC Manage My Alerts link, `requestRebind()` health status) + **Raw Notification Capture Log** in Settings.
  - Write verbatim payload to local Room outbox and flush to `labserver` over HTTPS.
- **Top-Bar Pending Inbox:** Every captured/reconciled transaction enters the top-bar `N Pending` Inbox sheet before committing to the active ledger, featuring a 1-tap **`Approve All`** pill, inline category/split edit, and Merge/Keep Both/Dismiss diff cards for ambiguous matches.

### 4.3 Server-Side Parsing, Deduplication & 3-Tier Categorization
- **Bilingual Non-Purchase Filter (Gates 0–8, EN/FR):** Drop OS-redacted messages, OTP/OTVC, login/security alerts, fraud prompts, declined/NSF, bill reminders, Interac e-Transfers/account transfers, and `$0.00`/`$1.00` card verification holds. Isolate refunds/credits as `entry_type = 'REFUND_CREDIT'` (excluded from monthly `gross_budget_spend`; optional explicit `"Offset Original Purchase"` link). Suppress gas pump pre-auth release credits as `PREAUTH_RELEASE`.
- **12-Step Canadian Merchant Normalization:**
  1. Unicode NFKD ASCII folding (French diacritics)
  2. OC Transpo SRID canonicalization (`^OCT\*[A-Z0-9]{10,16}$` → `oc transpo`)
  3. Payment-facilitator/POS prefix stripping (`SQ *`, `TST*`, `SP *`, `PAYPAL *`, `POS`, etc.; preserve `DD *`, `UBER *`, `IC*`)
  4. Dynamic order-hash removal (`\*(?=[A-Z0-9]*\d)[A-Z0-9]{5,14}\b`)
  5. Embedded 10-digit phone number removal
  6. Glued store-number separation (`#\s*\d{1,6}` → space)
  7. Contactless `QPS` tag stripping
  8. Iterative Canadian city/province suffix stripping
  9. Standalone store/terminal number stripping
  10. Lowercase, `&` → `and`, strip `www.`/TLDs/punctuation
  11. Iterative legal suffix stripping (`inc`, `ltd`, `ltee`, `enr`, etc.) with non-empty guard
  12. Canonical Canadian brand alias lookup (`amzn mktp` → `amazon`, `sdm`/`pharmaprix` → `shoppers drug mart`, etc.)
- **Discriminator-Guarded Similarity:** Protected discriminator tokens (`gas`, `fuel`, `wholesale`, `pharmacy`, `eats`, `trip`, `rides`, `prime`, `express`, `grocery`, `market`, `mobile`, `wireless`, `internet`, `home`, `liquor`, `optical`, `tire`, `auto`, `parking`, `transit`, `hotel`). Disagreement forces `S_merch = 0.15` and blocks auto-merge (`COSTCO WHOLESALE` ≠ `COSTCO GAS`, `UBER TRIP` ≠ `UBER EATS`).
- **1-to-1 Bipartite CIBC-over-Wallet Deduplication:**
  - Cross-source only (`WALLET ↔ CIBC`), same-source idempotency window `<= 90s`, overnight replay guard (`00:00–01:30` vs `18:00–23:30`), FIFO tie-breaking for identical same-day purchases (e.g. two `$4.50` coffees).
  - Asymmetric time decay `Δt = t_C - t_W` (`-3m` skew to `72h`, plus `72–120h` late-bank review pass).
  - Auto-merge at `S_standard >= 0.85` with `EXACT_AMT` (missing-merchant auto-merge only when `EXACT_AMT`, `S_card == 1.0`, `-3m <= Δt <= 10m`). Review queue at `0.62–0.85`.
  - Specialized state machines: Gas pump holds (`$50–$250` `PROVISIONAL_HOLD` superseded within `72h`), Transit `$0/$1` `TRANSIT_TAP_HOLD` (PRESTO / OC Transpo), Post-tap tips (`1.00 < A_C/A_W <= 1.35`), Foreign currency (`±5.5%` tolerance around daily CAD rate + CIBC 2.5% CC / 3.5% Advantage Debit FX spread), plus monthly zero-login CIBC CSV reconciliation import.
- **3-Tier Categorization Cascade (11 Core Categories + `NON_SPEND`):**
  - *Tier 1:* `user_merchant_rules` exact override (confidence `1.00`, optional instrument/amount band).
  - *Tier 1.5:* `llm_merchant_cache` (180-day TTL, promotes to Tier 1 after confirmation/30d).
  - *Tier 2:* Canadian merchant dictionary (0.95) + bilingual venue regexes (0.85–0.92) + fuzzy `token_sort_ratio >= 92.0` (0.85).
  - *Tier 3:* Paid-Tier **`gemini-3.5-flash-lite`** via `@google/genai` with strict JSON schema (`thinking_level: "minimal"`, no deprecated sampling params, PII scrubbed). Confidence `>= 0.85` and non-ambiguous writes back to `llm_merchant_cache`; `0.65–0.85` routes to Pending Inbox; `< 0.65` triggers grounded retry (`google_search`, `thinking_level: "low"`), else `UNCATEGORIZED` in Inbox.

### 4.4 Spend Stats View (Zero Pie/Donut Charts)
Ordered top-to-bottom in `bgSurface1` cards using CVD-safe colors + icons/45° hatching:
1. **Rollover & Banked Savings Hero:** Net rollover CAD + directional glyph + Banked YTD pill + linear bullet track with Today's Pace notch and 45°-hatched overrun tail.
2. **Cumulative Daily Spend Pace:** Cumulative CAD line vs. dashed ideal diagonal + fixed top anti-occlusion scrub header.
3. **Category Breakdown:** 10dp 100% horizontal segmented pill strip + top 5 sorted horizontal bars (with Show All expander).
4. **Top Merchants Leaderboard:** Top 5 merchants with visit count pill, CAD total, and proportional micro-bar.
5. **6-Month Comparison Columns:** 6 vertical columns vs. horizontal dashed monthly cap line + `Show Excluded` toggle appending hatched caps.

---

## 5. Server HTTP API Contract (`127.0.0.1:4200` / Funnel `:10000`)

All `/api/*` routes except `GET /api/health` require `Authorization: Bearer <TUDU_API_TOKEN>` (fail-closed `401 Unauthorized`).

| Method & Path | Phase | Purpose |
|---|---|---|
| `GET /api/health` | 0 | Public minimal liveness check: `{ ok: true, version: "X.Y.Z" }` |
| `POST /api/v1/sync/push` | 1 | Idempotent batch push of client `sync_outbox` mutations (UUIDv7 `mutation_id`) |
| `GET /api/v1/sync/pull` | 1 | Monotonic `server_seq > :cursor` delta pull filtered by `retention_floor_date` |
| `GET /api/v1/sync/bootstrap` | 1 | Windowed 90-day snapshot + pinned tables + `balance_checkpoints` (recovery on `410 Gone`) |
| `GET /api/v1/archive/:domain` | 1 | On-demand composite keyset pagination `(logical_date DESC, id DESC)` for `>90d` history |
| `POST /api/v1/ingest/notification` | 3 | Raw CIBC/Wallet notification capture → filter → normalize → dedup → 3-tier categorize → Pending Inbox |
| `POST /api/v1/spend/inbox/approve` | 3 | Approve single or batch (`Approve All`) pending items, or Merge/Keep Both/Dismiss diff pairs |
| `POST /api/v1/spend/import/cibc-csv` | 3 | Monthly zero-login CIBC CSV statement reconciliation |
| `GET /api/v1/spend/stats` | 4 | Aggregated bullet/pace/category/merchant/6-month stats (with `include_excluded` flag) |

---

## 6. Authoritative Server SQLite WAL DDL Contract (`node:sqlite`)

Every connection executes on open:
```sql
PRAGMA journal_mode = WAL;
PRAGMA synchronous = FULL;
PRAGMA foreign_keys = ON;
PRAGMA busy_timeout = 5000;
```

Core v1 tables (created in Phases 1–3 via versioned SQL migrations):
- `tasks(id TEXT PK, recurrence_rule_id TEXT, title TEXT, priority INTEGER, status TEXT, estimated_sec INTEGER, initial_due_local_date TEXT, due_local_date TEXT, reschedule_count INTEGER, reminder_at_utc INTEGER, notes TEXT, subtasks_json TEXT, tags_json TEXT, created_at_utc INTEGER, created_tz_iana TEXT, created_logical_date TEXT, first_started_at_utc INTEGER, completed_at_utc INTEGER, completed_logical_date TEXT, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `focus_segments(id TEXT PK, task_id TEXT REFERENCES tasks(id), segment_kind TEXT, planned_sec INTEGER, actual_active_sec INTEGER, overtime_sec INTEGER, paused_total_sec INTEGER, pause_count INTEGER, termination_reason TEXT, started_at_utc INTEGER, ended_at_utc INTEGER, tz_iana TEXT, logical_date TEXT, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `focus_pauses(id TEXT PK, segment_id TEXT REFERENCES focus_segments(id), paused_at_utc INTEGER, resumed_at_utc INTEGER, reason_tag TEXT, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `envelopes(id TEXT PK, name TEXT, envelope_kind TEXT, rollover_policy TEXT, default_discretionary INTEGER, archived_at_utc INTEGER, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `budget_allocations(id TEXT PK, envelope_id TEXT REFERENCES envelopes(id), month_key TEXT, start_date TEXT, end_date TEXT, currency_code TEXT, initial_assigned_minor INTEGER, current_assigned_minor INTEGER, active_days_mask INTEGER, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `transactions(id TEXT PK, envelope_id TEXT REFERENCES envelopes(id), merchant_id TEXT, entry_type TEXT, tx_kind TEXT, amount_minor INTEGER, currency_code TEXT, home_amount_minor INTEGER, is_discretionary INTEGER, is_excluded_large INTEGER, status TEXT, fx_status TEXT, occurred_at_utc INTEGER, tz_iana TEXT, logical_date TEXT, notes TEXT, metadata_json TEXT, version INTEGER, server_seq INTEGER, deleted_at_utc INTEGER)`
- `transaction_splits(id TEXT PK, transaction_id TEXT REFERENCES transactions(id), category_id TEXT, amount_minor INTEGER)`
- `raw_events(id TEXT PK, source TEXT, package_name TEXT, channel_id TEXT, payload_sha256 TEXT UNIQUE, raw_title TEXT, raw_body TEXT, posted_at_utc INTEGER, filter_status TEXT, created_at_utc INTEGER)`
- `raw_event_links(raw_event_id TEXT REFERENCES raw_events(id), transaction_id TEXT REFERENCES transactions(id), PRIMARY KEY(raw_event_id, transaction_id))`
- `user_merchant_rules(id TEXT PK, normalized_merchant TEXT, instrument_id TEXT, amount_bucket TEXT, core_category TEXT, subcategory TEXT, updated_at_utc INTEGER)`
- `llm_merchant_cache(normalized_merchant TEXT, pos_prefix_hint TEXT, canonical_merchant_name TEXT, core_category TEXT, subcategory TEXT, confidence REAL, expires_at_utc INTEGER, PRIMARY KEY(normalized_merchant, pos_prefix_hint))`
- `balance_checkpoints(client_id TEXT, envelope_id TEXT REFERENCES envelopes(id), as_of_date TEXT, opening_balance_minor INTEGER, as_of_server_seq INTEGER, PRIMARY KEY(client_id, envelope_id))`
- `sync_changelog(server_seq INTEGER PRIMARY KEY AUTOINCREMENT, entity_type TEXT, entity_id TEXT, op TEXT, is_pinned_entity INTEGER, entity_logical_date TEXT, version INTEGER, payload_json TEXT)`
- `domain_events(event_id TEXT PK, server_seq INTEGER UNIQUE, aggregate_type TEXT, aggregate_id TEXT, event_type TEXT, schema_version INTEGER DEFAULT 1, occurred_at_utc INTEGER, logical_date TEXT, payload_json TEXT)`

*(Android Room mirrors operational tables using 16-byte `BLOB` UUIDv7 PKs, indexed soft UUID refs without `ON DELETE CASCADE` between windowed tables, `PRAGMA auto_vacuum = INCREMENTAL;` on creation, and a local-only `sync_outbox` table.)*
