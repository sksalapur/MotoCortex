# MotoCortex R8 / ProGuard Rules

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep Hilt & EntryPoints
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-keepclasseswithmembers class * {
    @dagger.hilt.EntryPoint <methods>;
}

# Keep Room database, entities, DAOs, and migrations (Room v2 zero-loss guarantee)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.motocortex.data.local.** { *; }
-keepclassmembers class * extends androidx.room.migration.Migration { *; }

# Keep ELM327 Bluetooth reflection & Auto-Pairing PIN reflection
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public android.bluetooth.BluetoothSocket createRfcommSocket(int);
    public boolean setPin(byte[]);
}
-keep class com.motocortex.core.bluetooth.** { *; }

# Keep JSON serialization/deserialization models
-keep class com.motocortex.domain.trip.RiderScoreBreakdown { *; }
-keep class com.motocortex.domain.trip.ExternalImuSample { *; }
-keep class com.motocortex.domain.trip.ExternalImuStatus { *; }
-keep class com.motocortex.core.obd.IsoTpDtcParser$FreezeFrameSnapshot { *; }

# Keep Manifest-declared Services, Receivers, Android Auto & Glance Widgets
-keep class com.motocortex.domain.trip.TripRecordingService { *; }
-keep class com.motocortex.core.bluetooth.AutoPairingReceiver { *; }
-keep class com.motocortex.feature.auto.MotoCortexCarAppService { *; }
-keep class com.motocortex.feature.auto.MotoCortexCarAppService$** { *; }
-keep class com.motocortex.feature.auto.MotoCortexCarWidget { *; }
-keep class com.motocortex.feature.auto.MotoCortexCarWidgetReceiver { *; }
-keep class * extends androidx.car.app.CarAppService { *; }
-keep class * extends androidx.car.app.Session { *; }
-keep class * extends androidx.car.app.Screen { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }

# Keep OSMDroid map engine & tile providers
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**

# Ignore harmless JSR/annotation/reflection warnings from third-party SDKs
-dontwarn javax.annotation.**
-dontwarn kotlin.reflect.**
-dontwarn sun.misc.Unsafe
