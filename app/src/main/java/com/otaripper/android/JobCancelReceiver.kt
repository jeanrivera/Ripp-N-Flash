package com.otaripper.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Receives the notification Cancel action for cancellable jobs. */
class JobCancelReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_CANCEL_JOB = "com.otaripper.android.ACTION_CANCEL_JOB"
        @Volatile
        var handler: (() -> Unit)? = null
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == ACTION_CANCEL_JOB) {
            try { handler?.invoke() } catch (_: Throwable) {}
        }
    }
}
