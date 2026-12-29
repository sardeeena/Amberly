# Design System — Warm Modern Rewards

Amberly uses a centralized, light-first **Warm Modern Rewards** design system defined under `app/src/main/java/com/example/ui/theme/`.

## Color Tokens (`Color.kt` & `Theme.kt`)

| Token | Hex | Role |
|---|---|---|
| `PrimaryBackground` | `#FAF8F4` | Main warm ivory screen canvas |
| `SecondaryBackground` | `#F3EFE8` | Subtle linen surfaces & chips |
| `SurfaceWhite` | `#FFFFFF` | Cards, navigation bars, dialogs |
| `PrimaryText` | `#292824` | Warm charcoal high-contrast text |
| `SecondaryText` | `#77736D` | Supporting labels & metadata |
| `WarmBorder` | `#EAE5DC` | Crisp 1dp hairline card borders |
| `PrimaryAccent` | `#F39A16` | Primary reward amber & active states |
| `SecondaryAccent` | `#D97706` | Darker caramel accent text/icons |
| `SuccessGreen` | `#239B68` | Cash credits & completed status |
| `WarningAmber` | `#E5A23B` | Pending review & limited spots |
| `ErrorCoral` | `#D9534F` | Validation errors & failed states |

Extended semantic tokens (`AmberlyThemeDefaults.colors`) provide low-saturation tinted containers for status pills (`accentSoft`, `successSoft`, `warningSoft`, `errorSoft`) and matching high-contrast foregrounds.

## Typography (`Type.kt`)

- **Primary font:** `Plus Jakarta Sans` (bundled locally in `res/font/plus_jakarta_sans.ttf`)
- **Body/fallback font:** `Inter` (bundled locally in `res/font/inter.ttf`)
- **Tabular numerals:** Applied via `TextStyle.tabular()` (`fontFeatureSettings = "tnum"`) on every balance, points readout, transaction amount, countdown, and stat counter so numbers never shift width.

## Layout & Accessibility Rules

- Minimum `48dp` interactive touch targets on buttons, chips, avatars, and icon buttons.
- Statuses always pair semantic **icons + text labels + surface tint** — never color alone.
- `heading()` semantics on section titles for screen-reader navigation.
- `LiveRegionMode.Polite` on inline validation errors, pending spinners, and withdrawal result states.
- Consistent `8dp` grid spacing and `20dp` horizontal screen margins.
