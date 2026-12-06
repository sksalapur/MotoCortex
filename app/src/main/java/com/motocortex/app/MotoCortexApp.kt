package com.motocortex.app

import android.app.Application
import com.motocortex.feature.auto.WidgetUpdateBridge
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * MotoCortex Application class.
 *
 * Annotated with @HiltAndroidApp to trigger Hilt's code generation
 * and serve as the application-level dependency container.
 */
@HiltAndroidApp
class MotoCortexApp : Application() {

    @Inject
    lateinit var widgetUpdateBridge: WidgetUpdateBridge

    override fun onCreate() {
        super.onCreate()
        widgetUpdateBridge.start()
    }
}
