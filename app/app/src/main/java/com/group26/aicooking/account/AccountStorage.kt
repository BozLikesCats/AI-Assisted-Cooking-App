package com.group26.aicooking.account

import androidx.room.*
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.data.local.PersonalRecipeCodec
import com.group26.aicooking.data.local.RoomUserPreferencesRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID

internal val accountJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }
internal const val MEAL_PLAN_KIND = "meal_plan_slot"
internal const val BROWSE_HISTORY_KIND = "recipe_browse_history"
internal const val COOKING_HISTORY_KIND = "recipe_cooking_history"
internal const val SEARCH_TEMPLATE_KIND = "ingredient_search_template"
internal const val RECIPE_FEEDBACK_KIND = "recipe_recommendation_feedback"

@Serializable internal data class RecipeFeedbackPayload(val lessRecommended: Boolean)

@Serializable internal data class BrowseHistoryPayload(val lastViewedAtEpochMillis: Long) {
    init { require(lastViewedAtEpochMillis in 1..253402300799999L) }
}

@Entity(tableName = "account_records", primaryKeys = ["ownerId", "kind", "recordId"])
data class AccountRecord(val ownerId: String, val kind: String, val recordId: String, val payload: String?, val version: Long)

@Entity(tableName = "account_outbox", indices = [Index(value = ["ownerId", "operationId"], unique = true), Index(value = ["ownerId", "kind", "recordId"])])
data class PendingOperation(@PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    val ownerId: String, val operationId: String = UUID.randomUUID().toString(), val kind: String,
    val recordId: String, val payload: String?, val insertOnly: Boolean = false, val blockedReason: String? = null)

@Entity(tableName = "account_sync")
data class AccountSync(@PrimaryKey val ownerId: String, val cursor: Long = 0, val lastSuccess: Long = 0,
    @ColumnInfo(defaultValue = "1") val syncVersion: Int = 1)

@Entity(tableName = "legacy_import")
data class LegacyImport(@PrimaryKey val id: Int = 1, val ownerId: String)

// The latest pending value overlays the server snapshot. ACK + snapshot changes are one transaction.
private const val VISIBLE_RECORDS = """
    SELECT ownerId,kind,recordId,payload,version FROM account_records r WHERE ownerId=:owner
    AND NOT EXISTS(SELECT 1 FROM account_outbox o WHERE o.ownerId=r.ownerId AND o.kind=r.kind AND o.recordId=r.recordId)
    UNION ALL SELECT ownerId,kind,recordId,payload,0 AS version FROM account_outbox o WHERE ownerId=:owner
    AND sequence=(SELECT MAX(p.sequence) FROM account_outbox p WHERE p.ownerId=o.ownerId AND p.kind=o.kind AND p.recordId=o.recordId)
"""

@Dao
interface AccountDao {
    @Query("SELECT EXISTS(SELECT 1 FROM account_outbox WHERE ownerId=:owner AND kind IN ('recipe_browse_history','recipe_cooking_history','ingredient_search_template','recipe_recommendation_feedback'))")
    suspend fun hasVersionedPending(owner: String): Boolean
    @Query("""SELECT ownerId,kind,recordId,payload,version FROM account_records WHERE ownerId=:owner AND kind=:kind
        UNION ALL SELECT ownerId,kind,recordId,payload,0 AS version FROM account_outbox WHERE ownerId=:owner AND kind=:kind""")
    fun observeHistoryValues(owner: String, kind: String): Flow<List<AccountRecord>>
    @Query("SELECT * FROM account_outbox WHERE ownerId=:owner AND operationId=:id")
    suspend fun operation(owner: String, id: String): PendingOperation?
    @Query("""SELECT * FROM account_outbox WHERE ownerId=:owner AND blockedReason IS NULL
        AND (:syncVersion>=4 OR kind<>'recipe_browse_history')
        AND (:syncVersion>=5 OR kind<>'recipe_cooking_history')
        AND (:syncVersion>=6 OR kind NOT IN ('ingredient_search_template','recipe_recommendation_feedback'))
        ORDER BY sequence LIMIT 100""")
    suspend fun sendable(owner: String, syncVersion: Int): List<PendingOperation>
    @Query(VISIBLE_RECORDS) fun observe(owner: String): Flow<List<AccountRecord>>
    @Query(VISIBLE_RECORDS) suspend fun visible(owner: String): List<AccountRecord>
    @Query("SELECT * FROM account_outbox WHERE ownerId=:owner AND blockedReason IS NULL ORDER BY sequence LIMIT 100") suspend fun pending(owner: String): List<PendingOperation>
    @Query("SELECT * FROM account_outbox WHERE ownerId=:owner AND blockedReason IS NOT NULL ORDER BY sequence") fun blocked(owner: String): Flow<List<PendingOperation>>
    @Query("SELECT * FROM account_outbox WHERE ownerId=:owner AND kind=:kind AND recordId=:id AND blockedReason IS NOT NULL") suspend fun blockedRecord(owner: String, kind: String, id: String): List<PendingOperation>
    @Query("UPDATE account_outbox SET blockedReason=:reason WHERE ownerId=:owner AND kind='personal_recipe' AND recordId=:id") suspend fun blockPersonal(owner: String, id: String, reason: String)
    @Query("DELETE FROM account_outbox WHERE ownerId=:owner AND kind='personal_recipe' AND recordId=:id AND blockedReason IS NOT NULL") suspend fun clearBlockedPersonal(owner: String, id: String)
    @Query("SELECT COUNT(*) FROM account_outbox WHERE ownerId=:owner") fun pendingCount(owner: String): Flow<Int>
    @Insert suspend fun enqueue(operation: PendingOperation)
    @Query("DELETE FROM account_outbox WHERE ownerId=:owner AND operationId=:id") suspend fun acknowledge(owner: String, id: String)
    @Query("SELECT * FROM account_records WHERE ownerId=:owner AND kind=:kind AND recordId=:id") suspend fun remote(owner: String, kind: String, id: String): AccountRecord?
    @Upsert suspend fun put(record: AccountRecord)
    @Query("SELECT * FROM account_sync WHERE ownerId=:owner") suspend fun sync(owner: String): AccountSync?
    @Upsert suspend fun setSync(sync: AccountSync)
    @Query("SELECT * FROM legacy_import WHERE id=1") suspend fun legacyImport(): LegacyImport?
    @Insert suspend fun claimLegacy(claim: LegacyImport)
}

@Serializable data class SyncRecord(val kind: String, val recordId: String, val payload: JsonObject?, val version: Long)
@Serializable data class SyncOperation(val operationId: String, val kind: String, val recordId: String, val payload: JsonObject?, val insertOnly: Boolean)
@Serializable data class PushRequest(val operations: List<SyncOperation>)
@Serializable data class Acknowledgement(val operationId: String, val record: SyncRecord)
@Serializable data class PushResponse(val acknowledged: List<Acknowledgement>)
@Serializable data class PullResponse(val changes: List<SyncRecord>, val cursor: Long, val hasMore: Boolean)
@Serializable internal data class FavoritePayload(val recipeSnapshotJson: String, val savedAtEpochMillis: Long)
@Serializable internal data class GroupPayload(val purchased: Boolean, val addedAt: Long)
@Serializable internal data class MealPlanPayload(val recipeSnapshotJson: String) {
    fun recipe(): Recipe = RecipeSnapshotCodec.decode(recipeSnapshotJson).also { require(it.canPlanMeal()) }
}
data class LegacySummary(val favorites: Int, val shopping: Int, val preferences: Boolean) {
    val hasData get() = favorites > 0 || shopping > 0 || preferences
}

/** One immutable owner per repository. Legacy tables are read only from the explicit import path. */
class AccountRepositories(private val db: AppDatabase, val ownerId: String, private val changed: () -> Unit = {}) {
    private val dao = db.accountDao()
    init { require(ownerId.isNotBlank()) }
    val browseHistory: BrowseHistoryRepository = object : BrowseHistoryRepository {
        override fun observe() = observeHistory(BROWSE_HISTORY_KIND).map { rows ->
            rows.mapValues { (_, payloads) -> payloads.maxOf {
                accountJson.decodeFromString<BrowseHistoryPayload>(it).lastViewedAtEpochMillis
            } }
        }.distinctUntilChanged()

        override suspend fun record(recipeId: String, visitId: String, viewedAt: Long) =
            enqueueHistory(BROWSE_HISTORY_KIND, recipeId, visitId, "browse", accountJson.encodeToString(BrowseHistoryPayload(viewedAt)))

        override fun observeCooking() = observeHistory(COOKING_HISTORY_KIND).map { rows ->
            rows.mapValues { (_, payloads) -> payloads.fold(CookingHistory()) { history, payload ->
                history.mergedWith(accountJson.decodeFromString<CookingHistory>(payload))
            } }
        }.distinctUntilChanged()

        override suspend fun recordCooking(recipeId: String, sessionId: String, stage: RecipeHistoryStage, occurredAt: Long) =
            enqueueHistory(COOKING_HISTORY_KIND, recipeId, sessionId, "cooking:${stage.name}",
                accountJson.encodeToString(CookingHistory.record(stage, occurredAt)))
    }
    private fun observeHistory(kind: String) = dao.observeHistoryValues(ownerId, kind).map { rows ->
        rows.mapNotNull { row -> row.payload?.let { row.recordId to it } }.groupBy({ it.first }, { it.second })
    }

    private suspend fun enqueueHistory(kind: String, recipeId: String, visitId: String, action: String, payload: String) {
        require(recipeId.isNotBlank() && recipeId.length <= 1024 && visitId.isNotBlank())
        val operationId = UUID.nameUUIDFromBytes("$action:$visitId:$recipeId".toByteArray(Charsets.UTF_8)).toString()
        db.withTransaction {
            if (dao.operation(ownerId, operationId) == null)
                dao.enqueue(PendingOperation(ownerId = ownerId, operationId = operationId,
                    kind = kind, recordId = recipeId, payload = payload))
        }
        changed()
    }
    private fun List<AccountRecord>.live(kind: String) = filter { it.kind == kind && it.payload != null }
    private suspend fun write(kind: String, id: String, payload: String?, insertOnly: Boolean = false) {
        dao.enqueue(PendingOperation(ownerId = ownerId, kind = kind, recordId = id, payload = payload, insertOnly = insertOnly))
    }
    val searchPersonalization: SearchPersonalizationRepository = object : SearchPersonalizationRepository {
        override fun observeTemplates() = dao.observe(ownerId).map { rows ->
            rows.live(SEARCH_TEMPLATE_KIND).map { accountJson.decodeFromString<SavedIngredientSearch>(checkNotNull(it.payload)) }
                .sortedWith(compareBy<SavedIngredientSearch> { it.name }.thenBy { it.id })
        }.distinctUntilChanged()

        override fun observeFeedback() = dao.observe(ownerId).map { rows ->
            rows.live(RECIPE_FEEDBACK_KIND).filter {
                accountJson.decodeFromString<RecipeFeedbackPayload>(checkNotNull(it.payload)).lessRecommended
            }.map { it.recordId }.toSet()
        }.distinctUntilChanged()

        override suspend fun saveTemplate(template: SavedIngredientSearch, create: Boolean) {
            db.withTransaction {
                val current = dao.visible(ownerId).find { it.kind == SEARCH_TEMPLATE_KIND && it.recordId == template.id }
                check(if (create) current == null else current?.payload != null)
                write(SEARCH_TEMPLATE_KIND, template.id, accountJson.encodeToString(template), insertOnly = create)
            }
            changed()
        }

        override suspend fun deleteTemplate(id: String) {
            db.withTransaction {
                if (dao.visible(ownerId).live(SEARCH_TEMPLATE_KIND).any { it.recordId == id })
                    write(SEARCH_TEMPLATE_KIND, id, null)
            }
            changed()
        }

        override suspend fun setLessRecommended(recipeId: String, value: Boolean) {
            require(recipeId.isNotBlank() && recipeId.length <= 1024)
            db.withTransaction {
                write(RECIPE_FEEDBACK_KIND, recipeId, accountJson.encodeToString(RecipeFeedbackPayload(value)))
            }
            changed()
        }
    }
    private fun AccountRecord.saved(): SavedRecipe {
        val data = accountJson.decodeFromString<FavoritePayload>(checkNotNull(payload))
        return RecipeSnapshotCodec.decodeSaved(data.recipeSnapshotJson, data.savedAtEpochMillis).also { require(it.recipe.id == recordId) }
    }
    val mealPlan: MealPlanRepository = object : MealPlanRepository {
        private fun AccountRecord.mealRecipe() = accountJson.decodeFromString<MealPlanPayload>(checkNotNull(payload)).recipe()

        override fun observe() = dao.observe(ownerId).map { it.live(MEAL_PLAN_KIND) }.distinctUntilChanged()
            .map { rows -> rows.associate { MealSlot.parse(it.recordId) to it.mealRecipe() } }

        override suspend fun update(slot: MealSlot, expected: Recipe?, recipe: Recipe?): MealPlanUpdate {
            val payload = recipe?.let {
                require(it.canPlanMeal())
                accountJson.encodeToString(MealPlanPayload(RecipeSnapshotCodec.encode(it))).also { encoded ->
                    require(encoded.toByteArray().size < 524288)
                }
            }
            val result = db.withTransaction {
                val current = dao.visible(ownerId).live(MEAL_PLAN_KIND).find { it.recordId == slot.id }?.mealRecipe()
                when {
                    current == recipe -> MealPlanUpdate.UNCHANGED
                    current != expected -> MealPlanUpdate.CONFLICT
                    else -> {
                        write(MEAL_PLAN_KIND, slot.id, payload)
                        MealPlanUpdate.SAVED
                    }
                }
            }
            if (result == MealPlanUpdate.SAVED) changed()
            return result
        }
    }
    val personal: PersonalRecipeRepository = object : PersonalRecipeRepository {
        private fun AccountRecord.personal() = PersonalRecipeCodec.decode(checkNotNull(payload)).also { require(it.id == recordId) }
        override fun observeAll() = combine(dao.observe(ownerId), dao.blocked(ownerId)) { rows, blocked ->
            rows.live("personal_recipe").map { row -> row.personal().copy(syncError = blocked.lastOrNull { it.recordId == row.recordId }?.blockedReason) }
        }
        override suspend fun get(id: String): PersonalRecipe? = dao.visible(ownerId).live("personal_recipe")
            .find { it.recordId == id }?.personal()?.copy(syncError = dao.blockedRecord(ownerId, "personal_recipe", id).lastOrNull()?.blockedReason)
        override suspend fun save(recipe: PersonalRecipe, create: Boolean) {
            val payload = PersonalRecipeCodec.encode(recipe)
            db.withTransaction {
                val previous = get(recipe.id)
                check(create || previous != null) { "PERSONAL_RECIPE_DELETED" }
                check(!create || previous == null) { "ALREADY_EXISTS" }
                val remote = dao.remote(ownerId, "personal_recipe", recipe.id)
                check(remote == null || remote.payload != null) { "PERSONAL_RECIPE_DELETED" }
                check(previous?.syncError != "PERSONAL_RECIPE_DELETED") { "PERSONAL_RECIPE_DELETED" }
                val others = dao.visible(ownerId).live("personal_recipe").filter { it.recordId != recipe.id }.map { it.personal() }
                require(others.none { normalizedPersonalName(it.recipe.title) == normalizedPersonalName(recipe.recipe.title) }) { "PERSONAL_RECIPE_NAME_CONFLICT" }
                if (previous != null) require(previous.original.recipe == recipe.original.recipe && previous.original.source == recipe.original.source && previous.createdAt == recipe.createdAt)
                dao.clearBlockedPersonal(ownerId, recipe.id)
                write("personal_recipe", recipe.id, payload)
            }
            changed()
        }
        override suspend fun remove(id: String) {
            db.withTransaction { dao.clearBlockedPersonal(ownerId, id); write("personal_recipe", id, null) }
            changed()
        }
    }
    val favorites: FavoriteRepository = object : FavoriteRepository {
        override fun observeAll() = dao.observe(ownerId).map { rows -> rows.live("favorite").map { it.saved() }.sortedByDescending { it.savedAtEpochMillis } }
        override fun observeIsFavorite(recipeId: String) = observeAll().map { rows -> rows.any { it.recipe.id == recipeId } }
        override suspend fun getById(recipeId: String) = dao.visible(ownerId).live("favorite").find { it.recordId == recipeId }?.saved()
        override suspend fun save(recipe: Recipe, source: RecipeSourceMetadata?) = restore(SavedRecipe(recipe, System.currentTimeMillis(), source))
        override suspend fun restore(savedRecipe: SavedRecipe): Boolean {
            val saved = db.withTransaction {
                val recipe = savedRecipe.recipe
                require(recipe.id.isNotBlank() && recipe.title.isNotBlank() && (!recipe.rawInstructions.isNullOrBlank() || recipe.steps.isNotEmpty()))
                if (getById(recipe.id) != null) false else {
                    val encoded = accountJson.encodeToString(FavoritePayload(RecipeSnapshotCodec.encode(recipe, savedRecipe.source), savedRecipe.savedAtEpochMillis))
                    require(encoded.toByteArray().size <= 524288) { "Recipe snapshot is too large" }
                    write("favorite", recipe.id, encoded); true
                }
            }
            if (saved) changed()
            return saved
        }
        override suspend fun remove(recipeId: String): Boolean {
            val removed = db.withTransaction {
                if (getById(recipeId) == null) false else { write("favorite", recipeId, null); true }
            }
            if (removed) changed()
            return removed
        }
    }
    val preferences: UserPreferencesRepository = object : UserPreferencesRepository {
        private fun List<AccountRecord>.preferences() = live("preferences").firstOrNull()?.payload?.let { accountJson.decodeFromString<UserPreferences>(it) } ?: UserPreferences()
        override fun observe() = dao.observe(ownerId).map { it.preferences() }.distinctUntilChanged()
        override suspend fun get() = dao.visible(ownerId).preferences()
        override suspend fun save(preferences: UserPreferences) {
            db.withTransaction { write("preferences", "settings", accountJson.encodeToString(preferences)) }
            changed()
        }
        override suspend fun clear() {
            db.withTransaction { write("preferences", "settings", null) }; changed()
        }
    }
    private fun shopping(rows: List<AccountRecord>): List<ShoppingItem> {
        val groups = rows.live("shopping_group").associate { it.recordId to accountJson.decodeFromString<GroupPayload>(it.payload!!) }
        return rows.live("shopping_entry").map { accountJson.decodeFromString<ShoppingEntry>(it.payload!!) }.groupBy { it.key }.map { (key, entries) ->
            val group = groups[key]
            ShoppingItem(key, group?.purchased ?: false, group?.addedAt ?: entries.minOf { it.addedAt }, entries.sortedWith(compareBy<ShoppingEntry> { it.addedAt }.thenBy { it.id }))
        }.sortedWith(compareBy<ShoppingItem> { it.addedAt }.thenBy { it.key })
    }
    val shopping: ShoppingListRepository = object : ShoppingListRepository {
        override fun observe() = dao.observe(ownerId).map(::shopping)
        override suspend fun change(change: ShoppingChange): Int {
            val result = db.withTransaction {
                val before = shopping(dao.visible(ownerId))
                val after = changeShoppingList(before, change, System.currentTimeMillis())
                val oldEntries = before.flatMap { it.entries }.associateBy { it.id }
                val newEntries = after.flatMap { it.entries }.associateBy { it.id }
                newEntries.forEach { (id, row) -> if (oldEntries[id] != row) write("shopping_entry", id, accountJson.encodeToString(row)) }
                (oldEntries.keys - newEntries.keys).forEach { write("shopping_entry", it, null) }
                val oldGroups = before.associate { it.key to GroupPayload(it.purchased, it.addedAt) }
                val newGroups = after.associate { it.key to GroupPayload(it.purchased, it.addedAt) }
                newGroups.forEach { (id, row) -> if (oldGroups[id] != row) write("shopping_group", id, accountJson.encodeToString(row)) }
                (oldGroups.keys - newGroups.keys).forEach { write("shopping_group", it, null) }
                (newEntries.keys - oldEntries.keys).size
            }
            changed(); return result
        }
    }
    suspend fun legacySummary(): LegacySummary? = db.withTransaction {
        if (dao.legacyImport() != null) null else LegacySummary(db.favoriteDao().observeAll().first().size,
            db.shoppingDao().read().sumOf { it.entries.size }, db.userPreferencesDao().get() != null).takeIf { it.hasData }
    }
    suspend fun importLegacy() {
        db.withTransaction {
            if (dao.legacyImport() != null) return@withTransaction
            check((dao.sync(ownerId)?.lastSuccess ?: 0) > 0) { "Sync this account before importing" }
            val known = dao.visible(ownerId).map { it.kind to it.recordId }.toSet()
            suspend fun add(kind: String, id: String, payload: String) {
                if (kind to id !in known) write(kind, id, payload, insertOnly = true)
            }
            db.favoriteDao().observeAll().first().forEach { add("favorite", it.recipeId,
                accountJson.encodeToString(FavoritePayload(it.recipeSnapshotJson, it.savedAtEpochMillis))) }
            if (db.userPreferencesDao().get() != null) add("preferences", "settings",
                accountJson.encodeToString(RoomUserPreferencesRepository(db.userPreferencesDao()).get()))
            db.shoppingDao().read().map { it.model() }.forEach { group ->
                add("shopping_group", group.key, accountJson.encodeToString(GroupPayload(group.purchased, group.addedAt)))
                group.entries.forEach { add("shopping_entry", it.id, accountJson.encodeToString(it)) }
            }
            dao.claimLegacy(LegacyImport(ownerId = ownerId))
        }
        changed()
    }
}
