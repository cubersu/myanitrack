package com.myanitrack.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Room sema gecisleri.
 *
 * Eskiden `fallbackToDestructiveMigration` kullaniliyordu: liste MAL-den yeniden
 * indirilebildigi icin sorun yok sayilmisti. Faz 6-daki cevrimdisi kuyruk bunu
 * degistirdi - `pendingSync` / `pendingDelete` isaretli satirlar HENUZ MAL-e
 * gonderilmemis kullanici degisiklikleri. Yikici gecis bunlari sessizce silerdi.
 *
 * Yeni bir sema surumu eklerken:
 * 1. [com.myanitrack.core.database.MyAniTrackDatabase.VERSION] degerini artir,
 * 2. buraya `MIGRATION_N_N+1` ekle ve [ALL] listesine koy.
 * `MigrationsTest` her disa aktarilmis sema adimi icin bir gecis oldugunu ve
 * gecisin sonunda tablolarin son semayla birebir ayni oldugunu dogrular.
 */
object DatabaseMigrations {

    /** v2: Jikan/RSS yanitlari icin `remote_cache` tablosu eklendi. */
    val MIGRATION_1_2: Migration = SqlMigration(
        1,
        2,
        "CREATE TABLE IF NOT EXISTS `remote_cache` (" +
            "`cacheKey` TEXT NOT NULL, " +
            "`payload` TEXT NOT NULL, " +
            "`fetchedAtEpochSeconds` INTEGER NOT NULL, " +
            "PRIMARY KEY(`cacheKey`))",
    )

    /** v3: cevrimdisi silme kuyrugu icin `pendingDelete` bayragi eklendi. */
    val MIGRATION_2_3: Migration = SqlMigration(
        2,
        3,
        "ALTER TABLE `media_list_entries` ADD COLUMN `pendingDelete` INTEGER NOT NULL DEFAULT 0",
    )

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}

/**
 * Duz SQL ifadelerinden olusan gecis.
 *
 * `migrate(SQLiteConnection)` Room 2.7+ ile gelen yeni API: hem SupportSQLite
 * (uygulamanin kullandigi yol) hem de surucu tabanli baglantilarda calisiyor.
 * Bu sayede gecisler JVM birim testinde gercek bir SQLite uzerinde dogrulanabiliyor.
 */
private class SqlMigration(
    startVersion: Int,
    endVersion: Int,
    private vararg val statements: String,
) : Migration(startVersion, endVersion) {

    override fun migrate(connection: SQLiteConnection) {
        statements.forEach { connection.execSQL(it) }
    }
}
