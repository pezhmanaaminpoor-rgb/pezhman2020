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
    val categoryName: String = "",
    val purity: String,
    val weightGram: Double,
    val stoneWeightGram: Double = 0.0,
    val ojratType: String = "PERCENT",
    val ojratValue: Double = 0.0,
    val profitPercent: Double = 7.0,
    val useLiveGoldPrice: Boolean = false,
    val purchasePrice: Long = 0L,
    val salePrice: Long,
    val totalStock: Double,
    val minStock: Double = 1.0,
    val imageUrl: String?,
    val version: Int
)

@Entity(tableName = "cached_customers")
data class CachedCustomer(
    @PrimaryKey val id: Int,
    val code: String,
    val fullName: String,
    val mobile: String = "",
    val customerGroup: String = "عادی",
    val balance: Long = 0L,
    val goldBalanceGram: Double = 0.0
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

    @Query("DELETE FROM cached_products")
    suspend fun clearProducts()

    @Query("SELECT * FROM cached_customers ORDER BY id DESC")
    fun observeCustomers(): Flow<List<CachedCustomer>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomers(items: List<CachedCustomer>)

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
    entities = [CachedProduct::class, CachedCustomer::class, PendingSyncMutation::class],
    version = 2,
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
