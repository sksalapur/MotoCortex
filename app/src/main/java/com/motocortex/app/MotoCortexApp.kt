package com.motocortex.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * MotoCortex Application class.
 *
 * Annotated with @HiltAndroidApp to trigger Hilt's code generation
 * and serve as the application-level dependency container.
 */
@HiltAndroidApp
class MotoCortexApp : Application()
