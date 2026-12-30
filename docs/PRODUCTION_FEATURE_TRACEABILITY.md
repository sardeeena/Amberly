# Amberly Production Feature Traceability

Every user-facing and staff-facing workflow traced from UI entry point through repository/RPC/table layer, automated tests, and current verification status.

| Feature / Workflow | UI Entry Point | App / Repository Layer | Supabase Backend / RPC / Table | Automated Tests | Status |
|---|---|---|---|---|---|
| Email/Password Auth & Session | `AuthSheet` | `SupabaseAuthRepository` | Supabase Auth (PKCE), `get_my_access_context()` | `AuthDialogUiTest`, `SupabaseAuthAndConfigTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Guest Cloud State (No Demo Data) | `HomeScreen`, `RewardsScreen`, `WalletScreen`, `ProfileScreen` | `SyncingAmberlyRepository`, `RewardsViewModel`, `AppCatalogDefaults` | None when signed out | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Sign-Out Cache Clearing | `SettingsScreen` → `handleSignOut` | `SyncingAmberlyRepository.clearUserCache()`, all 6 Room DAOs | Realtime unsubscribe + Auth sign-out | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Catalog Hydration (Tasks, Surveys, Rewards, Rules) | `HomeScreen`, `TasksScreen`, `RewardsScreen` | `AmberlyRemoteDataSource.fetchPublishedCatalog()`, `SyncingAmberlyRepository` | `tasks`, `surveys`, `survey_questions`, `rewards_catalog`, `platform_settings` | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Task Completion (Atomic, No Double-Credit) | `TaskDetailScreen` | `SyncingAmberlyRepository.completeTask()` | `complete_task_atomic(p_task_id, p_idempotency_key)` | `FinancialIntegrityAndSyncTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Survey Draft & Atomic Submission | `SurveyScreen` | `saveSurveyDraft`, `submitSurveyResponse()` | `submit_survey_atomic(p_survey_id, p_answers, p_idempotency_key)` | `SurveyValidatorTest`, `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Reward Redemption | `RewardsScreen` | `SyncingAmberlyRepository.redeemReward()` | `redeem_reward_atomic(p_reward_id, p_idempotency_key)` | `FinancialIntegrityAndSyncTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Withdrawal Request (Locked Payouts) | `WithdrawScreen` | `SyncingAmberlyRepository.submitWithdrawal()` | `request_withdrawal_atomic(...)`, `withdrawal_requests` | `FinancialIntegrityAndSyncTest`, `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` (external transfer `BLOCKED`) |
| Profile Edit (Full Name) | `SettingsScreen` | `SyncingAmberlyRepository.updateProfileName()` | `update_my_profile(p_full_name)` | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Account Deletion Request | `SettingsScreen` | `SyncingAmberlyRepository.requestAccountDeletion()` | `request_account_deletion(p_reason)` | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Notifications & Deep-Links | `NotificationsScreen` | `markNotificationRead`, `markAllNotificationsRead` | `notifications` + `trg_notifications_protect_cols` | `AuditRegressionAndJourneyTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Support Ticket Create, Thread & Reply | `HelpSupportScreen` | `submitSupportTicket`, `fetchMyTicketMessages`, `replySupportTicket` | `create_support_ticket_atomic`, `reply_support_ticket_user` | `AuditRegressionAndJourneyTest`, `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Realtime User Sync | `MainActivity` (`LaunchedEffect(authState)`) | `observeUserRealtimeUpdates()` | `supabase_realtime` (`wallet_accounts`, `notifications`, `withdrawal_requests`, `support_messages`) | Manual live check pending | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 1: Overview KPIs | `AdminOverviewModule` | `AdminViewModel`, `AdminRepository.getOverviewMetrics()` | `admin_get_overview_metrics()` | `AdminDashboardUiTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 2: Users & Status | `AdminUsersModule` | `AdminRepository.updateUserStatus()` | `admin_update_user_status(...)` + confirmation | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 3: Tasks & Submissions | `AdminTasksModule` | `upsertTask`, `updateTaskStatus`, `reviewTaskSubmission` | `tasks` (`trg_audit_tasks`), `admin_review_task_submission(...)` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 4: Surveys & Responses | `AdminSurveysModule` | `upsertSurvey`, `addSurveyQuestion`, `reviewSurveyResponse` | `surveys` (`trg_audit_surveys`), `admin_review_survey_response(...)` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 5: Rewards Catalog | `AdminRewardsModule` | `upsertReward`, `listRedemptions` | `rewards_catalog` (`trg_audit_rewards`) | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 6: Wallet & Withdrawals | `AdminWalletModule` | `reviewWithdrawal`, `adjustWalletLedger` | `admin_review_withdrawal`, `admin_adjust_wallet_ledger`, `admin-payout-simulator` | `AdminDashboardUiTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 7: Campaigns | `AdminCampaignsModule` | `createAndSendCampaign` | `notification_campaigns`, `admin_broadcast_campaign` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` (push via FCM `EXTERNAL CONFIGURATION REQUIRED`) |
| Admin 8: Support Tickets | `AdminSupportModule` | `replyToTicket`, `updateTicketStatus` | `admin_reply_support_ticket`, `admin_update_ticket_status` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 9: Fraud & Reports | `AdminFraudModule` | `updateFraudReport` | `fraud_reports` (`trg_audit_fraud_reports`), `admin_update_fraud_report` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 10: Analytics | `AdminAnalyticsModule` | `getAnalyticsSeries` | `admin_get_analytics_series` | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 11: Staff & Permissions | `AdminStaffModule` | `assignStaffRole` | `admin_assign_staff_role` (`super_admin` gated) | `ProductionReadinessTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 12: Platform Settings | `AdminPlatformSettingsModule` | `updatePlatformSettings` | `admin_update_platform_settings` (`real_payments_enabled = false`) | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| Admin 13: Audit Logs | `AdminAuditLogsModule` | `listAuditLogs` | `audit_logs` (append-only; direct execute revoked) | `AdminRbacTest` | `IMPLEMENTED, NOT LIVE-VERIFIED` |
| External Payout Webhook | N/A (server-to-server) | Edge Function `payout-webhook` | `payout_webhook_events`, `withdrawal_requests` | Static review only | `EXTERNAL CONFIGURATION REQUIRED` (fails closed `503`) |
