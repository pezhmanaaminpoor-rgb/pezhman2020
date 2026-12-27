package com.onyx.accounting.data.local

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_products")
data class CachedProduct(
    @PrimaryKey val id: Int,
    val sku: String,
    val barcode: String?,
    val name: String,
    val purity: String,
    val weightGram: Double,
    val salePrice: Long,
    val totalStock: Double,
    val imageUrl: String?,
    val version: Int
)

@Entity(tableName = "pending_sync_mutations")
data class PendingSyncMutation(
    @PrimaryKey val idempotencyKey: String,
    val entityType: String,
    val operation: String,
    val payloadJson: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val status: String = "PENDING"
)

@Dao
interface OnyxDao {
    @Query("SELECT * FROM cached_products ORDER BY id DESC")
    fun observeProducts(): Flow<List<CachedProduct>>

    @Query("SELECT * FROM cached_products WHERE barcode = :code OR sku = :code LIMIT 1")
    suspend fun findByBarcodeOrSku(code: String): CachedProduct?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(items: List<CachedProduct>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueMutation(mutation: PendingSyncMutation)

    @Query("SELECT * FROM pending_sync_mutations WHERE status = 'PENDING' ORDER BY createdAtMillis ASC")
    suspend fun getPendingMutations(): List<PendingSyncMutation>

    @Query("DELETE FROM pending_sync_mutations WHERE idempotencyKey = :key")
    suspend fun removeMutation(key: String)

    @Query("SELECT COUNT(*) FROM pending_sync_mutations WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>
}

@Database(
    entities = [CachedProduct::class, PendingSyncMutation::class],
    version = 1,
    exportSchema = false
)
abstract class OnyxDatabase : RoomDatabase() {
    abstract fun onyxDao(): OnyxDao

    companion object {
        @Volatile
        private var INSTANCE: OnyxDatabase? = null

        fun getInstance(context: Context): OnyxDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OnyxDatabase::class.java,
                    "onyx_offline.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}
