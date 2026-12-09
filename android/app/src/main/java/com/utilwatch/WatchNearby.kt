package com.utilwatch

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.util.Log

/**
 * Android binds this when the paired watch starts advertising nearby, even if the app was killed,
 * and keeps the app running while the watch stays in range.
 */
class WatchNearby : CompanionDeviceService() {
    @Deprecated("Android 13 calls the AssociationInfo version")
    override fun onDeviceAppeared(address: String) = appeared()

    override fun onDeviceAppeared(info: AssociationInfo) = appeared()

    private fun appeared() {
        val listener = MediaListener.instance
        Log.i(TAG, "watch in range, app ${if (listener == null) "was asleep" else "running"}")
        // The link lives in the notification listener; bring it back if Android stopped it.
        if (listener == null) NotificationListenerService.requestRebind(ComponentName(this, MediaListener::class.java))
        else listener.watch.nearby()
    }
}
