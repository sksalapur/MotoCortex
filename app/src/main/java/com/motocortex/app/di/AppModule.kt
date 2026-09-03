package com.motocortex.app.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Application-scoped Hilt module.
 *
 * Provides singleton dependencies that live for the entire app lifecycle.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule
