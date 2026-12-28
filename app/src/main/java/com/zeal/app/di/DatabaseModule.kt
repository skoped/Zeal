package com.zeal.app.di

import android.content.Context
import androidx.room.Room
import com.zeal.app.data.repository.VMInstanceDao
import com.zeal.app.data.repository.VineDatabase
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
    fun provideDatabase(@ApplicationContext context: Context): VineDatabase =
        Room.databaseBuilder(context, VineDatabase::class.java, VineDatabase.DATABASE_NAME)
            .addMigrations(VineDatabase.MIGRATION_1_3, VineDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideVMInstanceDao(db: VineDatabase): VMInstanceDao = db.vmInstanceDao()
}
