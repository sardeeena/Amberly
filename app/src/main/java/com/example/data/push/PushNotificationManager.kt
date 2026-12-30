package com.example.data.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.BrandConfig
import com.example.data.remote.SyncingAmberlyRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class PushRegistrationStatus(
    val isFirebaseConfigured: Boolean,
    val hasNotificationPermission: Boolean,
    val tokenSynced: Boolean,
    val statusDetail: String,
)

/**
 * Manages Android notification channels, deep-link PendingIntents, FCM availability checks,
 * and Supabase `device_tokens` registration/deactivation on login, refresh, logout, and account switch.
 */
object PushNotificationManager {
    private const val TAG = "AmberlyPush"
    private const val PREFS_NAME = "amberly_push_prefs"
    private const val KEY_LAST_TOKEN = "last_fcm_token"

    const val CHANNEL_REWARDS = "amberly_rewards"
    const val CHANNEL_PAYOUTS = "amberly_payouts"
    const val CHANNEL_ACCOUNT = "amberly_account"
    const val EXTRA_NOTIFICATION_ROUTE = "amberly_notification_route"

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_REWARDS,
                "Rewards & Offers",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "New surveys, tasks, milestones, and partner offers." },
            NotificationChannel(
                CHANNEL_PAYOUTS,
                "Wallet & Withdrawals",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = "Status updates for your withdrawal requests and ledger activity." },
            NotificationChannel(
                CHANNEL_ACCOUNT,
                "Account & Support",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Support replies and security or account notifications." },
        )
        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Checks honestly whether Firebase was initialized from `app/google-services.json`.
     * Never throws when `google-services.json` is absent in the build environment.
     */
    fun isFirebaseConfigured(context: Context): Boolean = runCatching {
        FirebaseApp.getApps(context).isNotEmpty()
    }.getOrDefault(false)

    fun saveLastToken(context: Context, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_TOKEN, token)
            .apply()
    }

    fun readLastToken(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_TOKEN, null)

    fun clearLastToken(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_TOKEN)
            .apply()
    }

    suspend fun syncDeviceTokenIfPossible(
        context: Context,
        repository: SyncingAmberlyRepository,
    ): PushRegistrationStatus = withContext(Dispatchers.IO) {
        ensureNotificationChannels(context)
        val hasPermission = hasNotificationPermission(context)
        if (!isFirebaseConfigured(context)) {
            return@withContext PushRegistrationStatus(
                isFirebaseConfigured = false,
                hasNotificationPermission = hasPermission,
                tokenSynced = false,
                statusDetail = "Firebase Messaging requires app/google-services.json to obtain a device push token.",
            )
        }
        return@withContext runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.isNullOrBlank()) {
                PushRegistrationStatus(
                    isFirebaseConfigured = true,
                    hasNotificationPermission = hasPermission,
                    tokenSynced = false,
                    statusDetail = "FCM did not return a valid device token.",
                )
            } else {
                saveLastToken(context, token)
                repository.syncPushToken(token, BrandConfig.APP_VERSION).getOrThrow()
                PushRegistrationStatus(
                    isFirebaseConfigured = true,
                    hasNotificationPermission = hasPermission,
                    tokenSynced = true,
                    statusDetail = if (hasPermission) {
                        "Push notifications active and synced."
                    } else {
                        "Device token synced; grant OS notification permission to display alerts."
                    },
                )
            }
        }.getOrElse { err ->
            Log.w(TAG, "Failed to sync FCM token", err)
            PushRegistrationStatus(
                isFirebaseConfigured = true,
                hasNotificationPermission = hasPermission,
                tokenSynced = false,
                statusDetail = "Push registration failed: ${err.message ?: "unknown error"}",
            )
        }
    }

    suspend fun deactivateTokenOnLogout(
        context: Context,
        repository: SyncingAmberlyRepository,
    ) = withContext(Dispatchers.IO) {
        val lastToken = readLastToken(context)
        repository.deactivatePushToken(lastToken).onFailure { err ->
            Log.w(TAG, "Failed to deactivate FCM token on logout", err)
        }
        clearLastToken(context)
    }

    fun showSystemNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String,
        targetRoute: String? = null,
    ) {
        ensureNotificationChannels(context)
        if (!hasNotificationPermission(context)) {
            Log.i(TAG, "Skipping notification display: POST_NOTIFICATIONS not granted.")
            return
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!targetRoute.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_ROUTE, targetRoute)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (targetRoute ?: title).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.i(TAG, "Skipping notification display: POST_NOTIFICATIONS not granted.")
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(System.currentTimeMillis().toInt(), notification)
        } catch (err: SecurityException) {
            Log.w(TAG, "Notification permission denied at dispatch time", err)
        } catch (err: RuntimeException) {
            Log.w(TAG, "Unable to post notification", err)
        }
    }

    fun channelForCategory(category: String?): String = when (category?.uppercase()) {
        "WITHDRAWALS", "PAYOUTS" -> CHANNEL_PAYOUTS
        "ACCOUNT", "SUPPORT" -> CHANNEL_ACCOUNT
        else -> CHANNEL_REWARDS
    }
}
