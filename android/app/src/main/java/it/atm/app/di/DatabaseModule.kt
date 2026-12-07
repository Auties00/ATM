package it.atm.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import it.atm.app.data.local.db.AccountDao
import it.atm.app.data.local.db.AtmDatabase
import it.atm.app.data.local.db.SubscriptionDao
import it.atm.app.data.local.db.TicketDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** v2 only added the tickets table. */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `tickets` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`accountId` TEXT NOT NULL, " +
                    "`ticketId` TEXT NOT NULL, " +
                    "`ticketJson` TEXT NOT NULL, " +
                    "FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_tickets_accountId` ON `tickets` (`accountId`)")
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN userId TEXT")
        }
    }

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AtmDatabase {
        return Room.databaseBuilder(context, AtmDatabase::class.java, "atm.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideAccountDao(database: AtmDatabase): AccountDao = database.accountDao()

    @Provides
    fun provideSubscriptionDao(database: AtmDatabase): SubscriptionDao = database.subscriptionDao()

    @Provides
    fun provideTicketDao(database: AtmDatabase): TicketDao = database.ticketDao()
}
