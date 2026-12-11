package com.myanitrack.core.database.migration

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.myanitrack.core.database.MyAniTrackDatabase
import java.io.File
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * Room gecislerini Room'un disa aktardigi sema dosyalarina karsi dogrular.
 *
 * Room'un kendi `MigrationTestHelper`-i Android'de Instrumentation istiyor; bunun
 * yerine gecisler JVM'de paketlenmis gercek bir SQLite uzerinde kosuluyor ve
 * sonuc, Room'un acilista yaptigi dogrulamanin karsiligi olan sutun/indeks
 * karsilastirmasina tabi tutuluyor.
 */
class MigrationsTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    @DisplayName("Disa aktarilan en yeni sema veritabani surumuyle ayni")
    fun `latest exported schema matches database version`() {
        assertEquals(MyAniTrackDatabase.VERSION, schemas.keys.max())
    }

    @Test
    @DisplayName("Her sema adimi icin bir gecis tanimli")
    fun `every schema step has a migration`() {
        val steps = DatabaseMigrations.ALL.map { it.startVersion to it.endVersion }.toSet()
        schemas.keys.sorted().zipWithNext().forEach { step ->
            assertTrue(step in steps, "Eksik gecis: ${step.first} -> ${step.second}")
        }
    }

    @ParameterizedTest(name = "v{0} -> en yeni")
    @MethodSource("olderVersions")
    @DisplayName("Eski semadan gecis son semaya ulasir ve bekleyen degisiklikleri korur")
    fun `migration reaches latest schema and keeps pending edits`(startVersion: Int) {
        val connection = BundledSQLiteDriver().open(tempDir.resolve("migration-$startVersion.db").toString())
        try {
            createSchema(connection, schemas.getValue(startVersion))
            insertPendingEntry(connection, schemas.getValue(startVersion))

            var version = startVersion
            while (version < MyAniTrackDatabase.VERSION) {
                val migration = DatabaseMigrations.ALL.single { it.startVersion == version }
                migration.migrate(connection)
                version = migration.endVersion
            }

            assertMatchesSchema(connection, schemas.getValue(MyAniTrackDatabase.VERSION))

            connection.prepare(
                "SELECT malId, pendingSync, pendingDelete FROM media_list_entries",
            ).use { statement ->
                assertTrue(statement.step(), "Gecis sirasinda liste kaydi kayboldu")
                assertEquals(PENDING_MAL_ID, statement.getLong(0))
                assertEquals(1L, statement.getLong(1), "Bekleyen degisiklik bayragi kayboldu")
                assertEquals(0L, statement.getLong(2), "Yeni bayrak varsayilan olarak kapali olmali")
            }
        } finally {
            connection.close()
        }
    }

    /** Room'un ilk kurulumda calistirdigi CREATE ifadeleri, sema dosyasindan. */
    private fun createSchema(connection: SQLiteConnection, database: JsonObject) {
        database.entities().forEach { entity ->
            val table = entity.string("tableName")
            connection.execSQL(entity.string("createSql").withTable(table))
            entity.indices().forEach { index ->
                connection.execSQL(index.string("createSql").withTable(table))
            }
        }
    }

    /**
     * Cevrimdisi yapilmis, henuz MAL-e gonderilmemis bir degisikligi temsil eden satir.
     * Sutunlar sema dosyasindan uretiliyor; boylece test her eski surum icin calisiyor.
     */
    private fun insertPendingEntry(connection: SQLiteConnection, database: JsonObject) {
        val entity = database.entities().single { it.string("tableName") == "media_list_entries" }
        val columns = entity.fields().map { field ->
            val name = field.string("columnName")
            val value = when {
                name == "mediaType" -> "'ANIME'"
                name == "malId" -> PENDING_MAL_ID.toString()
                name == "pendingSync" -> "1"
                !field.notNull() -> "NULL"
                field.string("affinity") == "TEXT" -> "''"
                field.string("affinity") == "REAL" -> "0.0"
                else -> "0"
            }
            name to value
        }
        connection.execSQL(
            "INSERT INTO `media_list_entries` (${columns.joinToString { "`${it.first}`" }}) " +
                "VALUES (${columns.joinToString { it.second }})",
        )
    }

    /**
     * Room'un `TableInfo` dogrulamasinin karsiligi: sutun adi, tipi, NOT NULL ve
     * birincil anahtar sirasi ile indeks adlari. Varsayilan degerler karsilastirilmiyor:
     * Room da entity'de varsayilan tanimli degilse veritabanindaki varsayilana bakmiyor
     * (ALTER TABLE ... ADD COLUMN ... NOT NULL bir varsayilan gerektiriyor).
     */
    private fun assertMatchesSchema(connection: SQLiteConnection, database: JsonObject) {
        val expectedTables = database.entities().map { it.string("tableName") }.toSet()
        val actualTables = buildSet {
            connection.prepare(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
            ).use { statement -> while (statement.step()) add(statement.getText(0)) }
        }
        assertEquals(expectedTables, actualTables)

        database.entities().forEach { entity ->
            val table = entity.string("tableName")
            val primaryKey = entity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content }
            val expectedColumns = entity.fields().map { field ->
                val name = field.string("columnName")
                ColumnShape(
                    name = name,
                    type = field.string("affinity"),
                    notNull = field.notNull(),
                    primaryKeyPosition = primaryKey.indexOf(name) + 1,
                )
            }.toSet()
            val actualColumns = buildSet {
                connection.prepare("PRAGMA table_info(`$table`)").use { statement ->
                    while (statement.step()) {
                        add(
                            ColumnShape(
                                name = statement.getText(1),
                                type = statement.getText(2).uppercase(),
                                notNull = statement.getLong(3) == 1L,
                                primaryKeyPosition = statement.getLong(5).toInt(),
                            ),
                        )
                    }
                }
            }
            assertEquals(expectedColumns, actualColumns, "Tablo farkli: $table")

            val expectedIndices = entity.indices().map { it.string("name") }.toSet()
            val actualIndices = buildSet {
                connection.prepare("PRAGMA index_list(`$table`)").use { statement ->
                    // origin 'c' = CREATE INDEX ile olusturulan; 'pk' otomatik indeksler haric.
                    while (statement.step()) {
                        if (statement.getText(3) == "c") add(statement.getText(1))
                    }
                }
            }
            assertEquals(expectedIndices, actualIndices, "Indeksler farkli: $table")
        }
    }

    private data class ColumnShape(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val primaryKeyPosition: Int,
    )

    companion object {
        private const val PENDING_MAL_ID = 5114L

        private val schemaDir = File("schemas/com.myanitrack.core.database.MyAniTrackDatabase")

        /** Surum -> sema dosyasindaki `database` nesnesi. */
        private val schemas: Map<Int, JsonObject> by lazy {
            val files = schemaDir.listFiles { file -> file.extension == "json" }.orEmpty()
            check(files.isNotEmpty()) { "Sema dosyasi bulunamadi: ${schemaDir.absolutePath}" }
            files.associate { file ->
                val database = Json.parseToJsonElement(file.readText()).jsonObject["database"]!!.jsonObject
                database["version"]!!.jsonPrimitive.int to database
            }
        }

        @JvmStatic
        fun olderVersions(): List<Int> = schemas.keys.filter { it < MyAniTrackDatabase.VERSION }.sorted()

        private fun JsonObject.string(key: String): String = this[key]!!.jsonPrimitive.content
        private fun JsonObject.notNull(): Boolean = this["notNull"]?.jsonPrimitive?.boolean == true
        private fun JsonObject.entities(): List<JsonObject> = this["entities"]!!.jsonArray.map { it.jsonObject }
        private fun JsonObject.fields(): List<JsonObject> = this["fields"]!!.jsonArray.map { it.jsonObject }
        private fun JsonObject.indices(): List<JsonObject> =
            this["indices"]?.jsonArray?.map { it.jsonObject }.orEmpty()

        private fun String.withTable(table: String): String = replace("\${TABLE_NAME}", table)
    }
}
