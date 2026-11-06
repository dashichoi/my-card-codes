package com.example.cardmanager.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CardCode::class,
        CardTemplate::class,
        DeliveryRecord::class,
        QuickSnippet::class,
        CardTypeEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun cardCodeDao(): CardCodeDao
    abstract fun cardTemplateDao(): CardTemplateDao
    abstract fun deliveryRecordDao(): DeliveryRecordDao
    abstract fun quickSnippetDao(): QuickSnippetDao
    abstract fun cardTypeDao(): CardTypeDao

    companion object {
        private const val DB_NAME = "cardmanager.db"
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE card_codes ADD COLUMN importBatchId TEXT")
                db.execSQL("ALTER TABLE card_types ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE card_codes ADD COLUMN expiresAt INTEGER")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE card_templates ADD COLUMN inheritContent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE card_templates ADD COLUMN inheritTutorial INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE card_templates ADD COLUMN inheritDisclaimer INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quick_snippets ADD COLUMN imagesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE quick_snippets ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 1.0.x（version=1）→ 1.1.0（version=2）：只新增快捷文案表，原数据不动。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quick_snippets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * 1.1.0（version=2）→ 1.2.0（version=3）：新增类型表。
         * 先按 A/B 写入出厂类型；老用户在 SharedPreferences 里自定义过的名字
         * 由 CardRepository.ensureDefaultTypes() 在首次启动时迁移进来。
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `card_types` (
                        `key` TEXT PRIMARY KEY NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO `card_types` (`key`, `name`, `sortOrder`, `createdAt`) " +
                        "VALUES ('A', '类型 A', 0, $now), ('B', '类型 B', 1, $now)"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()
                .also { instance = it }
        }
    }
}
