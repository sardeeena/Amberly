package com.example.data.push

import android.util.Log
import com.example.data.BrandConfig
import com.example.data.remote.SupabaseAmberlyRemoteDataSource
import com.example.data.remote.SupabaseClientProvider
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles FCM token rotation and incoming push notifications.
 * Safely no-ops Supabase sync when unauthenticated or unconfigured.
 */
class AmberlyMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushNotificationManager.saveLastToken(applicationContext, token)
        val client = SupabaseClientProvider.getOrNull() ?: return
        serviceScope.launch {
            runCatching {
                val remote = SupabaseAmberlyRemoteDataSource(client)
                val uid = remote.currentUserId() ?: return@runCatching
                remote.upsertDeviceToken(uid, token, BrandConfig.APP_VERSION)
            }.onFailure { err ->
                Log.w(TAG, "Unable to sync refreshed FCM token", err)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: BrandConfig.APP_NAME
        val body = message.notification?.body ?: message.data["body"] ?: return
        val category = message.data["category"]
        val route = message.data["route"]
        PushNotificationManager.showSystemNotification(
            context = applicationContext,
            title = title,
            body = body,
            channelId = PushNotificationManager.channelForCategory(category),
            targetRoute = route,
        )
    }

    private companion object {
        const val TAG = "AmberlyMessagingService"
    }
}
