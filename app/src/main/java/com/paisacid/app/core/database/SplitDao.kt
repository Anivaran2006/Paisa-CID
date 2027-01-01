package com.paisacid.app.core.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.paisacid.app.domain.PartStatus
import com.paisacid.app.domain.PaymentRequest
import com.paisacid.app.domain.Recipient
import kotlinx.coroutines.flow.Flow

/** A null email keeps a legacy unassigned part's entire embedded identity null after migration. */
data class StoredIdentity(
    val id: String, val name: String, val mobile: String, val upiId: String, val email: String? = null,
) {
    fun recipient() = Recipient(id, name, mobile, upiId, email.orEmpty())
}

/** One active plan per owner. These rows never enter the ledger sync queue. */
@Entity(tableName = "split_parts", primaryKeys = ["owner", "partNumber"])
data class StoredPart(
    val owner: String,
    val planId: String,
    val partNumber: Int,
    val paise: Long,
    val receiver: String = "",
    val status: PartStatus = PartStatus.OPEN,
    @Embedded(prefix = "recipient_") val recipient: StoredIdentity? = null,
    @ColumnInfo(defaultValue = "''") val collectTo: String = "",
)

@Entity(
    tableName = "split_recipients",
    primaryKeys = ["owner", "id"],
    indices = [Index(value = ["owner", "mobile"], unique = true)],
)
data class StoredRecipient(val owner: String, @Embedded val details: StoredIdentity)

@Entity(tableName = "payment_requests", primaryKeys = ["owner", "id"])
data class StoredRequest(val owner: String, @Embedded val request: PaymentRequest, val receivedAt: Long)

@Dao
interface SplitDao {
    @Query("SELECT * FROM payment_requests WHERE owner = :owner ORDER BY receivedAt DESC, id")
    fun inbox(owner: String): Flow<List<StoredRequest>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun accept(row: StoredRequest)

    @Query("SELECT * FROM payment_requests WHERE owner = :owner AND id = :id")
    suspend fun request(owner: String, id: String): StoredRequest?

    @Query("SELECT EXISTS(SELECT 1 FROM payment_requests WHERE owner = :owner AND status = 'REVIEW')")
    suspend fun pendingReview(owner: String): Boolean

    @Update suspend fun updateRequest(row: StoredRequest)

    @Query("SELECT * FROM split_recipients WHERE owner = :owner ORDER BY name COLLATE NOCASE, mobile")
    fun recipients(owner: String): Flow<List<StoredRecipient>>

    @Query("SELECT * FROM split_recipients WHERE owner = :owner AND id IN (:ids)")
    suspend fun recipientsById(owner: String, ids: List<String>): List<StoredRecipient>

    @Query("SELECT id FROM split_recipients WHERE owner = :owner AND mobile = :mobile")
    suspend fun recipientId(owner: String, mobile: String): String?

    @Insert suspend fun addRecipient(recipient: StoredRecipient)
    @Update suspend fun updateRecipient(recipient: StoredRecipient): Int

    @Query("DELETE FROM split_recipients WHERE owner = :owner AND id = :id")
    suspend fun deleteRecipient(owner: String, id: String): Int

    @Query("SELECT * FROM split_parts WHERE owner = :owner ORDER BY partNumber")
    fun observe(owner: String): Flow<List<StoredPart>>

    @Query("SELECT * FROM split_parts WHERE owner = :owner ORDER BY partNumber")
    suspend fun parts(owner: String): List<StoredPart>

    @Insert suspend fun insert(parts: List<StoredPart>)
    @Update suspend fun update(part: StoredPart)

    @Query("DELETE FROM split_parts WHERE owner = :owner AND planId = :planId")
    suspend fun clear(owner: String, planId: String)
}
