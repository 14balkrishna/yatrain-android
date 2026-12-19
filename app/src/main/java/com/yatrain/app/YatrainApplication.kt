package com.yatrain.app

import android.app.Application
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.functions.Functions

class YatrainApplication : Application() {

    companion object {
        lateinit var supabase: io.github.jan.supabase.SupabaseClient
            private set
    }

    override fun onCreate() {
        super.onCreate()
        com.yatrain.app.services.local.MumbaiTimetable.init(this)
        com.yatrain.app.services.local.CommuteRoutine.init(this)
        if (BuildConfig.DEBUG) {
            MobileAds.setRequestConfiguration(
                RequestConfiguration.Builder()
                    .setTestDeviceIds(listOf("EMULATOR"))
                    .build()
            )
        }
        MobileAds.initialize(this)
        // Know when the app is on screen, so screen refresh loops stop spending RailRadar quota
        // while it sits in the background (Compose loops keep running after the app is left).
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(a: android.app.Activity) { started++; com.yatrain.app.services.live.RailRadarGate.onScreen = true }
            override fun onActivityStopped(a: android.app.Activity) { started = maxOf(0, started - 1); com.yatrain.app.services.live.RailRadarGate.onScreen = started > 0 }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        // Favourite-train alerts: make sure every enabled alert has its next occurrence scheduled.
        com.yatrain.app.services.favourites.TrainFavouritesStore.reschedule(this)
        supabase = createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        ) {
            install(Auth)
            install(Postgrest)
            install(Functions)
        }
    }
}
