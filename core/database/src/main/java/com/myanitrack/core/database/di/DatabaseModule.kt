package com.myanitrack.core.database.di

import android.content.Context
import androidx.room.Room
import com.myanitrack.core.database.MyAniTrackDatabase
import com.myanitrack.core.database.dao.MediaListDao
import com.myanitrack.core.database.dao.RemoteCacheDao
import com.myanitrack.core.database.migration.DatabaseMigrations
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providesDatabase(@ApplicationContext context: Context): MyAniTrackDatabase =
        Room.databaseBuilder(context, MyAniTrackDatabase::class.java, MyAniTrackDatabase.NAME)
            // Liste tablosu cevrimdisi kuyrugu da tasiyor (pendingSync/pendingDelete):
            // MAL-e henuz gonderilmemis degisiklikler. Yikici gecis bunlari silerdi,
            // bu yuzden her sema adimi icin acik bir gecis var (bkz. DatabaseMigrations).
            .addMigrations(*DatabaseMigrations.ALL)
            // Surum dusurme (eski APK-nin ustune kurulum) yalnizca gelistirmede olur;
            // orada gecis yazmak yerine sifirdan baslamak kabul edilebilir.
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()

    @Provides
    fun providesMediaListDao(database: MyAniTrackDatabase): MediaListDao = database.mediaListDao()

    @Provides
    fun providesRemoteCacheDao(database: MyAniTrackDatabase): RemoteCacheDao =
        database.remoteCacheDao()
}
