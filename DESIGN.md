# DESIGN.md — PolinemaLMS Android (`Polytechnic Jobsheet Ledger`)

- **Direction:** `Polytechnic Jobsheet Ledger` (`seed:cda79165389dfcd4`, derived from `.impeccable/mocks/decision/pick-jobsheet-ledger.html`)
- **Platform:** Native Android (Jetpack Compose, Material 3, edge-to-edge)
- **Mode:** `operate`

## Color System (`core/ui/theme/Color.kt`)

| Role | Light | Dark | Usage |
|---|---|---|---|
| `ground` | `#F6F7F9` | `#0B0E14` | Screen background |
| `surfaceCard` | `#FFFFFF` | `#141923` | Cards, TopAppBar, Bottom NavigationBar |
| `surfaceSubtle` | `#F4F4F5` | `#1C2230` | `SemesterRibbon`, subtle dividers |
| `hairline` | `#E4E4E7` | `#2A3244` | 1dp card borders & horizontal rules |
| `textPrimary` | `#09090B` | `#F4F4F6` | Headings, task titles, body |
| `textSecondary` | `#52525B` | `#A1A7B8` | Course metadata, timestamps |
| `primaryBlue` / `onPrimaryBlue` | `#1D4ED8` / `#FFFFFF` | `#60A5FA` / `#0B1120` | Primary CTAs, active nav indicator, progress bar |
| `dangerFg` / `dangerBg` | `#B91C1C` / `#FEE2E2` | `#FDA4AF` / `#3B1220` | Overdue & `< 3h` critical deadlines, destructive logout |
| `draftAmberFg` / `draftAmberBg` | `#B45309` / `#FEF3C7` | `#FBBF24` / `#362409` | `DRAFT` submissions & `< 24h` warning deadlines |
| `submittedGreenFg` / `submittedGreenBg` | `#15803D` / `#DCFCE7` | `#6EE7B7` / `#0A2E22` | Verified `SUBMITTED` assignments & grades |

## Typography (`core/ui/theme/Type.kt`)
- Material 3 `sp`-scaled type hierarchy (`FontFamily.SansSerif` / Roboto) supporting system `fontScale`.
- Tabular numerals (`fontFeatureSettings = "tnum"`) enforced on `Minggu N/16`, KPI counters, cutoff clocks (`23:59 WIB`), minute countdowns, and grade percentages.

## Layout & Component Grammar
- **Elevation:** Single declaration via `1.dp` hairline border (`BorderStroke(1.dp, colors.hairline)`), avoiding stacked drop shadows. Card radius `12.dp`; status badges `6.dp`.
- **Touch Targets:** Minimum `48.dp` height on cards, icon buttons, activity rows, switches, and submission buttons.
- **Navigation:** Persistent 4-tab Material 3 `NavigationBar` (`Beranda`, `Tugas`, `Matkul`, `Lainnya`) on top-level screens; predictive back gesture & `Scaffold` edge-to-edge `WindowInsets`.
- **Honest Statuses:** `DRAFT` renders amber and keeps deadline alarms active; `SUBMITTED` renders green and cancels local reminders; sub-hour deadlines render minute precision (`4 mnt lagi`) alongside explicit `23:59 WIB` cutoff clocks.
