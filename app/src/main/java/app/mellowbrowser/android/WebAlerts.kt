package app.mellowbrowser.android

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate
import java.util.UUID

/** Pending intents carry an opaque id, never a URL or a serialised web message. */
internal class WebAlerts(private val context: Context) : WebNotificationDelegate {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val shown = linkedMapOf<String, WebNotification>()
    var allowed: ((String) -> Boolean)? = null

    companion object {
        const val OPEN = "app.mellowbrowser.android.WEB_NOTIFICATION"
        private const val CHANNEL = "site-alerts"
    }

    @SuppressLint("MissingPermission")
    override fun onShowNotification(notification: WebNotification) {
        val origin = notification.source?.let(Address::origin)
        if (origin == null || notification.privateBrowsing || allowed?.invoke(origin) != true ||
            !Access.NOTIFICATIONS.available(context) || !manager.areNotificationsEnabled()) {
            notification.dismiss()
            return
        }
        if (notification.tag.isNotEmpty()) onCloseNotification(notification)
        if (shown.size >= 24) remove(shown.keys.first(), false)
        val key = UUID.randomUUID().toString()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
        val open = Intent(context, MainActivity::class.java).setAction(OPEN).putExtra("key", key)
        val dismiss = Intent(context, AlertDismissed::class.java).setAction(key).putExtra("key", key)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Site notifications", NotificationManager.IMPORTANCE_DEFAULT))
        val card = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(notification.title?.take(160))
            .setContentText(notification.text?.take(500)).setSubText(origin)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, key.hashCode(), open, flags))
            .setDeleteIntent(PendingIntent.getBroadcast(context, key.hashCode(), dismiss, flags))
            .setTimeoutAfter(24 * 60 * 60 * 1000L).build()
        shown[key] = notification
        manager.notify(key, 1, card)
        notification.show()
    }

    override fun onCloseNotification(notification: WebNotification) {
        val entry = shown.entries.firstOrNull {
            it.value.origin == notification.origin && it.value.tag == notification.tag
        } ?: return
        remove(entry.key, false)
    }

    fun withdrawHidden() {
        for ((key, message) in shown.toMap()) {
            val origin = message.source?.let(Address::origin)
            if (origin == null || allowed?.invoke(origin) != true) remove(key, false)
        }
    }

    fun pending(key: String) = key in shown

    fun consume(key: String, clicked: Boolean) = remove(key, clicked)

    private fun remove(key: String, clicked: Boolean) {
        val notification = shown.remove(key) ?: return
        manager.cancel(key, 1)
        if (clicked) notification.click()
        notification.dismiss()
    }
}

class AlertDismissed : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        (context.applicationContext as MellowBrowser).alerts.consume(key, false)
    }
}
