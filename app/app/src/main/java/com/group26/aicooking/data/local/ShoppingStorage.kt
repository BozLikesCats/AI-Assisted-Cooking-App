package com.group26.aicooking.data.local

import androidx.room.*
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.ShoppingListRepository
import kotlinx.coroutines.flow.map

@Entity(tableName = "shopping_groups")
data class ShoppingGroupEntity(@PrimaryKey val key: String, val purchased: Boolean, val addedAt: Long)

@Entity(tableName = "shopping_entries", foreignKeys = [ForeignKey(entity = ShoppingGroupEntity::class,
    parentColumns = ["key"], childColumns = ["groupKey"], onDelete = ForeignKey.CASCADE)], indices = [Index("groupKey")])
data class ShoppingEntryEntity(@PrimaryKey val id: String, val groupKey: String, val name: String, val amount: String,
    val recipeId: String?, val recipeTitle: String?, val originalName: String, val originalAmount: String, val addedAt: Long)

data class ShoppingGroupWithEntries(@Embedded val group: ShoppingGroupEntity,
    @Relation(parentColumn = "key", entityColumn = "groupKey") val entries: List<ShoppingEntryEntity>) {
    fun model() = ShoppingItem(group.key, group.purchased, group.addedAt,
        entries.sortedWith(compareBy<ShoppingEntryEntity> { it.addedAt }.thenBy { it.id }).map {
            ShoppingEntry(it.id, it.name, it.amount, it.recipeId, it.recipeTitle, it.originalName, it.originalAmount, it.addedAt)
        })
}

@Dao
interface ShoppingDao {
    @Transaction @Query("SELECT * FROM shopping_groups ORDER BY addedAt, `key`")
    fun observe(): kotlinx.coroutines.flow.Flow<List<ShoppingGroupWithEntries>>
    @Transaction @Query("SELECT * FROM shopping_groups ORDER BY addedAt, `key`")
    suspend fun read(): List<ShoppingGroupWithEntries>
    @Query("DELETE FROM shopping_groups") suspend fun clear()
    @Insert suspend fun insertGroups(groups: List<ShoppingGroupEntity>)
    @Insert suspend fun insertEntries(entries: List<ShoppingEntryEntity>)
}

class RoomShoppingListRepository(private val db: AppDatabase) : ShoppingListRepository {
    private val dao = db.shoppingDao()
    override fun observe() = dao.observe().map { rows -> rows.map { it.model() } }
    override suspend fun change(change: ShoppingChange): Int = db.withTransaction {
        val before = dao.read().map { it.model() }
        val after = changeShoppingList(before, change, System.currentTimeMillis())
        if (after != before) {
            // ponytail: rewrite this small personal list atomically; use row diffs if lists grow large.
            dao.clear()
            dao.insertGroups(after.map { ShoppingGroupEntity(it.key, it.purchased, it.addedAt) })
            dao.insertEntries(after.flatMap { item -> item.entries.map {
                ShoppingEntryEntity(it.id, item.key, it.name, it.amount, it.recipeId, it.recipeTitle,
                    it.originalName, it.originalAmount, it.addedAt)
            } })
        }
        val oldIds = before.flatMap { it.entries }.map { it.id }.toSet()
        after.sumOf { item -> item.entries.count { it.id !in oldIds } }
    }
}
