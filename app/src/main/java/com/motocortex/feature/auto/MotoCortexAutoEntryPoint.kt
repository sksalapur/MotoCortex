package com.motocortex.feature.auto

import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.dao.BikeProfileDao
import com.motocortex.data.local.dao.DtcHistoryDao
import com.motocortex.data.preferences.CockpitPreferences
import com.motocortex.domain.metrics.DerivedMetricsEngine
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.domain.trip.TripManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MotoCortexAutoEntryPoint {
    fun elm327Service(): Elm327Service
    fun derivedMetricsEngine(): DerivedMetricsEngine
    fun sensorFusionManager(): SensorFusionManager
    fun tripManager(): TripManager
    fun dtcHistoryDao(): DtcHistoryDao
    fun bikeProfileDao(): BikeProfileDao
    fun cockpitPreferences(): CockpitPreferences
}
