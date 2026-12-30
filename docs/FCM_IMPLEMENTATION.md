# Firebase Cloud Messaging (FCM) Implementation

## 1. Dependencies & Manifest
- `gradle/libs.versions.toml` / `app/build.gradle.kts`: enabled `firebase-messaging` under locked `firebaseBom = "35.1.0"`.
- `app/src/main/AndroidManifest.xml`:
  - Declares `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />`.
  - Registers `.data.push.AmberlyMessagingService` for `com.google.firebase.MESSAGING_EVENT`.

## 2. Client Components
- **`PushNotificationManager` (`app/src/main/java/com/example/data/push/PushNotificationManager.kt`):**
  - Creates notification channels: `amberly_rewards`, `amberly_payouts` (high importance), `amberly_account`.
  - Maps notification categories via `channelForCategory(...)`.
  - Checks `isFirebaseConfigured(context)` honestly using `FirebaseApp.getApps(context).isNotEmpty()` so missing `app/google-services.json` never throws.
  - Builds immutable deep-link `PendingIntent` using `EXTRA_NOTIFICATION_ROUTE = "amberly_notification_route"` handled by `MainActivity`.
  - Enforces explicit API 33+ `POST_NOTIFICATIONS` permission check and catches `SecurityException` before `NotificationManagerCompat.notify(...)`.
  - Saves last token in `SharedPreferences` (`amberly_push_prefs`) and deactivates it in Supabase on logout via `deactivateTokenOnLogout(...)`.
- **`AmberlyMessagingService` (`app/src/main/java/com/example/data/push/AmberlyMessagingService.kt`):**
  - Handles `onNewToken` by persisting locally and calling `register_device_token` RPC via `SupabaseAmberlyRemoteDataSource.upsertDeviceToken(...)` when signed in (safe for shared-device account switches).
  - Handles `onMessageReceived` by routing notifications to the mapped channel with deep-link payload.
- **`MainActivity`:** Routes `EXTRA_NOTIFICATION_ROUTE` from both `onCreate` and `onNewIntent` (warm-start `singleTop`) and clears it after navigation.
- **`SettingsScreen`:** Provides API 33+ Compose runtime `POST_NOTIFICATIONS` permission launcher and displays honest FCM configuration / sync status.

## 3. Server-Side Schema & Edge Function
- Migration `20261230000700`: creates `public.device_tokens` (owner-scoped RLS) and `public.notification_deliveries` (staff-read RLS).
- Migration `20261230000800`: adds `public.register_device_token(...)` `SECURITY DEFINER` RPC for conflict-free shared-device account switching.
- Edge Function `supabase/functions/send-push-notification/index.ts` (`verify_jwt = true`): enforces `CAMPAIGNS_MANAGE`, validates category/route/length allowlists, sends via FCM HTTP v1 using server-only credentials, logs delivery errors explicitly (`delivery_log_errors`), and deactivates invalid/unregistered tokens.

## 4. Current Status & Blockers
- `app/google-services.json` is **not** present in this workspace (`missingGoogleServicesStrategy = WARN`), so Android FCM token generation cannot run here.
- FCM HTTP v1 server credentials are **not** configured in this workspace, and `send-push-notification` has **not** been deployed to production.
- Unit tests (`ProductionCompletionTest`) verify channel mapping and honest `isFirebaseConfigured == false` reporting.
- Lint (`:app:lintDebug`) reports **0 errors** after inlining the `MissingPermission` check in `PushNotificationManager.showSystemNotification`.
