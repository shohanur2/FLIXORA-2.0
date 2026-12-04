package com.example.flixora20

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FlixoraFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        FlixoraDeviceRegistration.register(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "FLIXORA"
        val body = message.notification?.body ?: message.data["body"].orEmpty()
        if (body.isBlank()) return
        val isUpdate = message.data["channel"] == "updates"
        val id = message.messageId ?: message.data["id"] ?: "${title}_${body}".hashCode().toString()
        FlixoraNotifications.showRemoteMessage(this, title, body, id, isUpdate)
    }
}
