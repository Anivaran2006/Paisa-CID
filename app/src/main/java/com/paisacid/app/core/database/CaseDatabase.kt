package com.paisacid.app.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.paisacid.app.core.model.Entry
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** The remote copy exists only while a conflict is unresolved. */
data class StoredVersion(
    @Embedded(prefix = "entry_") val entry: Entry?,
    val limitPaise: Long?,
    val deleted: Boolean,
    val revision: Long,
    val mutation: String,
)

@Entity(
    tableName = "case_items",
    primaryKeys = ["owner", "itemKey"],
    indices = [
        Index(value = ["owner", "pending"]),
        Index(value = ["owner", "entry_date", "firstSeen"]),
    ],
)
data class CaseItem(
    val owner: String,
    val itemKey: String,
    val firstSeen: Long,
    @Embedded val local: StoredVersion,
    val pending: Boolean,
    val sentMutation: String?,
    @Embedded(prefix = "remote_") val conflict: StoredVersion?,
)

@Entity(tableName = "sync_cursors")
data class SyncCursor(@PrimaryKey val owner: String, val revision: Long)

class DateConverters {
    @TypeConverter fun encode(date: LocalDate?): String? = date?.toString()
    @TypeConverter fun decode(date: String?): LocalDate? = date?.let(LocalDate::parse)
}

@Dao
interface LedgerDao {
    @Query(
        """SELECT * FROM case_items
           WHERE owner = :owner AND (deleted = 0 OR pending = 1)
           ORDER BY entry_date DESC, firstSeen DESC, itemKey ASC""",
    )
    fun observe(owner: String): Flow<List<CaseItem>>

    @Query("SELECT * FROM case_items WHERE owner = :owner AND itemKey = :key")
    suspend fun item(owner: String, key: String): CaseItem?

    @Query("SELECT COUNT(*) FROM case_items WHERE owner = :owner AND pending = 1")
    suspend fun pending(owner: String): Int

    @Query(
        """SELECT * FROM case_items
           WHERE owner = :owner AND pending = 1 AND remote_revision IS NULL
           ORDER BY firstSeen, itemKey LIMIT 1""",
    )
    suspend fun next(owner: String): CaseItem?

    @Query("SELECT revision FROM sync_cursors WHERE owner = :owner")
    suspend fun revision(owner: String): Long?

    @Upsert suspend fun put(item: CaseItem)
    @Upsert suspend fun checkpoint(cursor: SyncCursor)
}

@Database(
    entities = [CaseItem::class, SyncCursor::class, StoredPart::class, StoredRecipient::class, StoredRequest::class],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
    ],
    exportSchema = true,
)
@TypeConverters(DateConverters::class)
abstract class CaseDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun splits(): SplitDao

    companion object {
        fun open(context: Context): CaseDatabase =
            Room.databaseBuilder(context.applicationContext, CaseDatabase::class.java, "casebook.db")
                .build()
    }
}
