package com.pasa.lift.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pasa.lift.domain.AppSnapshot
import com.pasa.lift.domain.BackupCodec
import com.pasa.lift.domain.Diary
import com.pasa.lift.domain.ExerciseCatalog
import com.pasa.lift.domain.UserProfile

@Entity(tableName = "app_state")
data class AppStateEntity(
    @PrimaryKey val id: Int = 1,
    val schemaVersion: Int,
    val payload: String,
)

@Dao
interface AppStateDao {
    @Query("SELECT * FROM app_state WHERE id = 1")
    fun load(): AppStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(entity: AppStateEntity)
}

@Database(entities = [AppStateEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appStateDao(): AppStateDao

    companion object {
        const val SCHEMA_VERSION = 1

        val MIGRATION_KEEP: Migration = object : Migration(1, 1) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
        }

        fun create(context: Context): AppDatabase {
            return Room.databaseBuilder(context, AppDatabase::class.java, "pasalift.db")
                .addMigrations(MIGRATION_KEEP)
                .build()
        }
    }
}

class RoomSnapshotStore(
    private val dao: AppStateDao,
) {
    fun load(): AppSnapshot {
        val entity = dao.load() ?: return emptySnapshot()
        val decoded = BackupCodec.decode(entity.payload, emptySnapshot())
        return when (decoded) {
            is com.pasa.lift.domain.DomainResult.Ok -> decoded.value
            is com.pasa.lift.domain.DomainResult.Err -> emptySnapshot()
        }
    }

    fun save(snapshot: AppSnapshot) {
        dao.save(
            AppStateEntity(
                schemaVersion = AppDatabase.SCHEMA_VERSION,
                payload = BackupCodec.encode(snapshot),
            ),
        )
    }

    companion object {
        fun emptySnapshot() = AppSnapshot(
            catalog = ExerciseCatalog().all(),
            profile = UserProfile(),
            diary = Diary(),
            programs = emptyList(),
        )
    }
}
