# Roadmap

## Completed — Prototype Stabilization (`v1.1.0`)
- Centralized Warm Modern Rewards design system with bundled typography and tabular numerals.
- Exact integer minor-unit (`MoneyCents`) financial accounting with strict points vs cash separation.
- Local offline persistence with **Room** (`wallet_snapshot`, `transactions`, `task_progress`, `survey_drafts`, `notifications`, `redemptions`) and **DataStore** settings.
- Atomic duplicate protection across tasks, redemptions, and withdrawals.
- 2-step withdrawal confirmation flow with simulated failure rollback and retry.
- ViewModel/Room-backed persistent multi-step survey drafts with exit confirmation.
- Accessibility semantics (`heading()`, `liveRegion`, semantic status icons + labels).
- Unit, integration, and Compose UI test suite + GitHub Actions CI workflow.

## Recommended Next Phase (Frontend Only — Before Backend)
- Visual QA screenshots across compact phone, foldable, tablet landscape, and expanded window sizes.
- Add full Espresso/Macrobenchmark performance baselines when an emulator environment is available.
- Plan staged dependency upgrade PR (`AGP 9.5.3` + `Gradle 9.9.4` + `Kotlin 2.5.0` + `Compose BOM 2026.12.00` + `Room 3.0.3` / `Navigation 3`).
- Conduct TalkBack walkthrough and dynamic font-scale (`200%`) audit.

## Future Milestone (Out of Scope Now)
- Production authentication, server-side ledger API, real offerwall/survey partner integrations, and payout processing with full fraud/abuse monitoring.
