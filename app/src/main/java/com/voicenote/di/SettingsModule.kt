package com.voicenote.di

import com.voicenote.data.datastore.DataStoreSettingsRepository
import com.voicenote.data.datastore.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsModule {
    @Binds @Singleton
    abstract fun bindSettings(impl: DataStoreSettingsRepository): SettingsRepository
}
