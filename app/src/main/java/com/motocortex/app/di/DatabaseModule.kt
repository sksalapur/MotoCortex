package com.motocortex.app.di

import android.content.Context
import androidx.room.Room
import com.motocortex.data.local.DtcSeedCallback
import com.motocortex.data.local.MotoCortexDatabase
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcDao
import com.motocortex.data.local.dao.TelemetryDao
import com.motocortex.data.local.dao.TripDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing the Room database and all DAO instances
 * as application-scoped singletons.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): MotoCortexDatabase {
        return Room.databaseBuilder(
            context,
            MotoCortexDatabase::class.java,
            MotoCortexDatabase.DATABASE_NAME
        )
            .addCallback(DtcSeedCallback(context))
            .fallbackToDestructiveMigration(false)
            .build()
    }

    @Provides
    fun provideTripDao(db: MotoCortexDatabase): TripDao = db.tripDao()

    @Provides
    fun provideTelemetryDao(db: MotoCortexDatabase): TelemetryDao = db.telemetryDao()

    @Provides
    fun provideDtcDao(db: MotoCortexDatabase): DtcDao = db.dtcDao()

    @Provides
    fun provideBikeProfileDao(db: MotoCortexDatabase): BikeProfileDao = db.bikeProfileDao()
}
