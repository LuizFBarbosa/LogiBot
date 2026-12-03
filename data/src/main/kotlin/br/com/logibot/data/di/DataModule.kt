package br.com.logibot.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import br.com.logibot.data.db.LogiBotDatabase
import br.com.logibot.data.levels.AssetLevelRepository
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.Clock
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.progress.RoomProgressRepository
import br.com.logibot.data.settings.DataStoreSettingsRepository
import br.com.logibot.data.settings.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: DataStoreSettingsRepository): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindLevelRepository(impl: AssetLevelRepository): LevelRepository

    @Binds
    @Singleton
    abstract fun bindProgressRepository(impl: RoomProgressRepository): ProgressRepository

    companion object {
        @Provides
        @Singleton
        fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

        @Provides
        @Singleton
        fun provideDatabase(@ApplicationContext context: Context): LogiBotDatabase =
            Room.databaseBuilder(context, LogiBotDatabase::class.java, LogiBotDatabase.NAME)
                .addMigrations(*LogiBotDatabase.MIGRATIONS)
                .build()

        @Provides
        fun provideClock(): Clock = Clock { System.currentTimeMillis() }
    }
}
