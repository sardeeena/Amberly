# Supabase Database & API Traceability

This document maps Amberly's client repositories and Edge Functions to Supabase PostgreSQL tables, RPCs, Realtime channels, and Storage buckets.

## 1. Migrations
Existing migrations (`000100`–`000600`) are untouched:
- `20261229000100_amberly_core_schema.sql`
- `20261229000200_amberly_rls_and_rbac.sql`
- `20261229000300_amberly_rpc_functions.sql`
- `20261229000400_amberly_admin_review_rpcs.sql`
- `20261229000500_amberly_support_ticket_rpc.sql`
- `20261229000600_amberly_production_hardening.sql`

New sequential migrations (**not yet deployed to production**):
- `20261230000700_amberly_production_completion.sql`
- `20261230000800_amberly_security_and_deletion_fixes.sql` (`ON DELETE SET NULL` + anonymization-only immutable guards for `wallet_ledger_entries` & `audit_logs`, `register_device_token` RPC, and hardened `request_withdrawal_atomic` lock order & idempotency ownership check)

## 2. Tables Added in `20261230000700`
| Table | RLS Policies | Android / Server Consumers |
| --- | --- | --- |
| `public.payment_methods` | `payment_methods_read_enabled`, `payment_methods_admin_manage` | `AmberlyRemoteDataSource.fetchPaymentMethods()`, `AdminRepository.listPaymentMethods()`, `AdminRepository.upsertPaymentMethod()`, `request_withdrawal_atomic` |
| `public.device_tokens` | `device_tokens_owner_select`, `device_tokens_owner_insert`, `device_tokens_owner_update`, `device_tokens_owner_delete` | `AmberlyRemoteDataSource.upsertDeviceToken()`, `deactivateDeviceToken()`, `AmberlyMessagingService.onNewToken()`, `send-push-notification` Edge Function |
| `public.notification_deliveries` | `notification_deliveries_staff_read` | `send-push-notification` Edge Function (server-side delivery tracking) |
| `public.support_attachments` | `support_attachments_select`, `support_attachments_insert`, `support_attachments_delete` | `SupabaseStorageRepository`, `AmberlyRemoteDataSource.fetchSupportAttachments()` / `insertSupportAttachment()` / `deleteSupportAttachmentRecord()` |
| `public.account_deletion_requests` | `account_deletion_requests_read` | `AmberlyRemoteDataSource.fetchLatestDeletionRequest()`, `delete-account` Edge Function |
| `public.retained_financial_records` | `retained_financial_records_audit_read` | `delete-account` Edge Function (append-only anonymized archive before `auth.admin.deleteUser`) |

## 3. RPCs & Edge Functions
| Operation | Target | Client Caller | Notes |
| --- | --- | --- | --- |
| Complete task | `complete_task_atomic` | `SyncingAmberlyRepository.completeTask()` | Persists `pending_operations` before call; requires `syncFromServer()` before `Success` |
| Submit survey | `submit_survey_atomic` | `SyncingAmberlyRepository.submitSurveyResponse()` | Clears local draft only on authoritative completion/duplicate |
| Redeem reward | `redeem_reward_atomic` | `SyncingAmberlyRepository.redeemReward()` | Idempotency-key reconciled before retry |
| Request withdrawal | `request_withdrawal_atomic` (updated in `000700`) | `SyncingAmberlyRepository.submitWithdrawal()` | Validates `payment_methods.enabled`, min/max limits, and computes fee server-side |
| Create support ticket | `create_support_ticket_atomic` | `SyncingAmberlyRepository.submitSupportTicket()` | Atomic ticket + initial message |
| User support reply | `reply_support_ticket_user` | `SyncingAmberlyRepository.replySupportTicket()` | Authenticated ticket owner |
| Update profile | `update_my_profile` | `SyncingAmberlyRepository.updateProfileName()` | Validates name length |
| Account deletion request | `request_account_deletion` | `SyncingAmberlyRepository.requestAccountDeletion()` | Legacy/fallback request record |
| Trusted account deletion | Edge Function `delete-account` (`verify_jwt = true`) | `SyncingAmberlyRepository.executeAccountDeletion()` | Requires `"DELETE MY ACCOUNT"`, archives anonymized financial records, deletes Auth user |
| Push dispatch | Edge Function `send-push-notification` (`verify_jwt = true`) | `AmberlyRemoteDataSource.callSendPushNotificationEdgeFunction()` | FCM HTTP v1; server-only credentials; cleans up invalid tokens |

## 4. Pagination & Realtime Scoping
- `AmberlyRemoteDataSource.fetchSyncPayload(userId, pageSize = 50L, offset = 0L)` uses PostgREST `range(offset, offset + limit - 1L)` and exposes `fetchLedgerPage`, `fetchRedemptionsPage`, `fetchNotificationsPage`, and `fetchMySupportTickets`.
- Non-fatal sync warnings are collected into `ServerSyncPayload.syncWarnings` and exposed via `SyncingAmberlyRepository.syncWarningsFlow` instead of silently swallowing errors with `.getOrDefault(emptyList())`.
- `fetchPaymentMethods()` and `fetchPublishedCatalog()` propagate errors to the caller.
- User Realtime subscriptions filter explicitly with `filter("user_id", FilterOperator.EQ, userId)` instead of subscribing unfiltered.

## 5. Storage Buckets & Policies
- `amberly-public-assets`: public task/reward banners; staff delete policy `public_assets_staff_delete` added in `000700`.
- `amberly-private-attachments`: private support ticket attachments (`<userId>/<ticketId>/<safeFileName>`); owner delete policy `private_attachments_owner_delete` added in `000700`.
