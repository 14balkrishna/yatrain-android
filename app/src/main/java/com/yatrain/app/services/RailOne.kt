package com.yatrain.app.services

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** RailOne (CRIS), which replaced UTS for suburban tickets: open it, else its Play Store page. iOS: RailOneApp. */
object RailOne {
    const val PACKAGE = "org.cris.aikyam"

    fun open(context: Context) {
        val app = context.applicationContext
        val intents = listOfNotNull(
            app.packageManager.getLaunchIntentForPackage(PACKAGE),      // needs <queries> in the manifest (Android 11+)
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE")))
        for (i in intents) {
            try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) {}
        }
    }
}
