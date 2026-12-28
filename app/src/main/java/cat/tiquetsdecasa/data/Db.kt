package cat.tiquetsdecasa.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import cat.tiquetsdecasa.core.*
import kotlinx.coroutines.flow.Flow

/** Rellotges per camp i cua persistent (dirty). Les dades són a la taula de cada entitat, no es dupliquen aquí. */
@Entity(tableName = "sync_meta")
data class SyncMeta(
    @PrimaryKey val key: String, val type: String, val entityId: String, /** JSON camp → rellotge. */ val clocks: String,
    /** L'eliminació tal com es va rebre; pot diferir de la visible si una edició posterior l'ha recuperat. */ val rawDeleted: Boolean, val dirty: Boolean,
)

@Dao interface SyncMetaDao {
    @Upsert suspend fun upsert(items: List<SyncMeta>)
    @Query("SELECT * FROM sync_meta WHERE `key` = :key") suspend fun get(key: String): SyncMeta?
    @Query("SELECT * FROM sync_meta WHERE dirty = 1 LIMIT :limit") suspend fun pending(limit: Int): List<SyncMeta>
    @Query("SELECT COUNT(*) FROM sync_meta WHERE dirty = 1") fun pendingCount(): Flow<Int>
    @Query("UPDATE sync_meta SET dirty = 0 WHERE `key` = :key AND clocks = :clocks") suspend fun markSent(key: String, clocks: String)
    @Query("UPDATE sync_meta SET dirty = 1") suspend fun markAllDirty()
    @Query("SELECT `key` FROM sync_meta") suspend fun keys(): List<String>
}

/** Operacions comunes; cada DAO hi afegeix les consultes de la seva taula. */
interface TableDao<T> {
    suspend fun upsert(items: List<T>)
    suspend fun get(id: String): T?
    suspend fun everything(): List<T>
    fun live(): Flow<List<T>>
}

@Dao interface PersonDao : TableDao<Person> {
    @Upsert override suspend fun upsert(items: List<Person>)
    @Query("SELECT * FROM person WHERE id = :id") override suspend fun get(id: String): Person?
    @Query("SELECT * FROM person") override suspend fun everything(): List<Person>
    @Query("SELECT * FROM person WHERE deleted = 0") override fun live(): Flow<List<Person>>
}

@Dao interface StoreDao : TableDao<Store> {
    @Upsert override suspend fun upsert(items: List<Store>)
    @Query("SELECT * FROM store WHERE id = :id") override suspend fun get(id: String): Store?
    @Query("SELECT * FROM store") override suspend fun everything(): List<Store>
    @Query("SELECT * FROM store WHERE deleted = 0") override fun live(): Flow<List<Store>>
}

@Dao interface CategoryDao : TableDao<Category> {
    @Upsert override suspend fun upsert(items: List<Category>)
    @Query("SELECT * FROM category WHERE id = :id") override suspend fun get(id: String): Category?
    @Query("SELECT * FROM category") override suspend fun everything(): List<Category>
    @Query("SELECT * FROM category WHERE deleted = 0") override fun live(): Flow<List<Category>>
}

@Dao interface ProductDao : TableDao<Product> {
    @Upsert override suspend fun upsert(items: List<Product>)
    @Query("SELECT * FROM product WHERE id = :id") override suspend fun get(id: String): Product?
    @Query("SELECT * FROM product") override suspend fun everything(): List<Product>
    @Query("SELECT * FROM product WHERE deleted = 0") override fun live(): Flow<List<Product>>
}

@Dao interface ProductAliasDao : TableDao<ProductAlias> {
    @Upsert override suspend fun upsert(items: List<ProductAlias>)
    @Query("SELECT * FROM product_alias WHERE id = :id") override suspend fun get(id: String): ProductAlias?
    @Query("SELECT * FROM product_alias") override suspend fun everything(): List<ProductAlias>
    @Query("SELECT * FROM product_alias WHERE deleted = 0") override fun live(): Flow<List<ProductAlias>>
}

@Dao interface ProductFormatDao : TableDao<ProductFormat> {
    @Upsert override suspend fun upsert(items: List<ProductFormat>)
    @Query("SELECT * FROM product_format WHERE id = :id") override suspend fun get(id: String): ProductFormat?
    @Query("SELECT * FROM product_format") override suspend fun everything(): List<ProductFormat>
    @Query("SELECT * FROM product_format WHERE deleted = 0") override fun live(): Flow<List<ProductFormat>>
}

@Dao interface ExpenseDao : TableDao<Expense> {
    @Upsert override suspend fun upsert(items: List<Expense>)
    @Query("SELECT * FROM expense WHERE id = :id") override suspend fun get(id: String): Expense?
    @Query("SELECT * FROM expense") override suspend fun everything(): List<Expense>
    @Query("SELECT * FROM expense WHERE deleted = 0") override fun live(): Flow<List<Expense>>
}

@Dao interface ExpenseLineDao : TableDao<ExpenseLine> {
    @Upsert override suspend fun upsert(items: List<ExpenseLine>)
    @Query("SELECT * FROM expense_line WHERE id = :id") override suspend fun get(id: String): ExpenseLine?
    @Query("SELECT * FROM expense_line") override suspend fun everything(): List<ExpenseLine>
    @Query("SELECT * FROM expense_line WHERE deleted = 0") override fun live(): Flow<List<ExpenseLine>>
}

@Dao interface ManualPriceDao : TableDao<ManualPrice> {
    @Upsert override suspend fun upsert(items: List<ManualPrice>)
    @Query("SELECT * FROM manual_price WHERE id = :id") override suspend fun get(id: String): ManualPrice?
    @Query("SELECT * FROM manual_price") override suspend fun everything(): List<ManualPrice>
    @Query("SELECT * FROM manual_price WHERE deleted = 0") override fun live(): Flow<List<ManualPrice>>
}

@Dao interface ShoppingListDao : TableDao<ShoppingList> {
    @Upsert override suspend fun upsert(items: List<ShoppingList>)
    @Query("SELECT * FROM shopping_list WHERE id = :id") override suspend fun get(id: String): ShoppingList?
    @Query("SELECT * FROM shopping_list") override suspend fun everything(): List<ShoppingList>
    @Query("SELECT * FROM shopping_list WHERE deleted = 0") override fun live(): Flow<List<ShoppingList>>
}

@Dao interface ShoppingItemDao : TableDao<ShoppingItem> {
    @Upsert override suspend fun upsert(items: List<ShoppingItem>)
    @Query("SELECT * FROM shopping_item WHERE id = :id") override suspend fun get(id: String): ShoppingItem?
    @Query("SELECT * FROM shopping_item") override suspend fun everything(): List<ShoppingItem>
    @Query("SELECT * FROM shopping_item WHERE deleted = 0") override fun live(): Flow<List<ShoppingItem>>
}

@Dao interface TemplateDao : TableDao<Template> {
    @Upsert override suspend fun upsert(items: List<Template>)
    @Query("SELECT * FROM template WHERE id = :id") override suspend fun get(id: String): Template?
    @Query("SELECT * FROM template") override suspend fun everything(): List<Template>
    @Query("SELECT * FROM template WHERE deleted = 0") override fun live(): Flow<List<Template>>
}

@Dao interface TemplateItemDao : TableDao<TemplateItem> {
    @Upsert override suspend fun upsert(items: List<TemplateItem>)
    @Query("SELECT * FROM template_item WHERE id = :id") override suspend fun get(id: String): TemplateItem?
    @Query("SELECT * FROM template_item") override suspend fun everything(): List<TemplateItem>
    @Query("SELECT * FROM template_item WHERE deleted = 0") override fun live(): Flow<List<TemplateItem>>
}

@Dao interface WishDao : TableDao<Wish> {
    @Upsert override suspend fun upsert(items: List<Wish>)
    @Query("SELECT * FROM wish WHERE id = :id") override suspend fun get(id: String): Wish?
    @Query("SELECT * FROM wish") override suspend fun everything(): List<Wish>
    @Query("SELECT * FROM wish WHERE deleted = 0") override fun live(): Flow<List<Wish>>
}

@Dao interface BudgetDao : TableDao<Budget> {
    @Upsert override suspend fun upsert(items: List<Budget>)
    @Query("SELECT * FROM budget WHERE id = :id") override suspend fun get(id: String): Budget?
    @Query("SELECT * FROM budget") override suspend fun everything(): List<Budget>
    @Query("SELECT * FROM budget WHERE deleted = 0") override fun live(): Flow<List<Budget>>
}

@Dao interface AntDecisionDao : TableDao<AntDecision> {
    @Upsert override suspend fun upsert(items: List<AntDecision>)
    @Query("SELECT * FROM ant_decision WHERE id = :id") override suspend fun get(id: String): AntDecision?
    @Query("SELECT * FROM ant_decision") override suspend fun everything(): List<AntDecision>
    @Query("SELECT * FROM ant_decision WHERE deleted = 0") override fun live(): Flow<List<AntDecision>>
}

@Dao interface ClassRuleDao : TableDao<ClassRule> {
    @Upsert override suspend fun upsert(items: List<ClassRule>)
    @Query("SELECT * FROM class_rule WHERE id = :id") override suspend fun get(id: String): ClassRule?
    @Query("SELECT * FROM class_rule") override suspend fun everything(): List<ClassRule>
    @Query("SELECT * FROM class_rule WHERE deleted = 0") override fun live(): Flow<List<ClassRule>>
}

@Dao interface BasketItemDao : TableDao<BasketItem> {
    @Upsert override suspend fun upsert(items: List<BasketItem>)
    @Query("SELECT * FROM basket_item WHERE id = :id") override suspend fun get(id: String): BasketItem?
    @Query("SELECT * FROM basket_item") override suspend fun everything(): List<BasketItem>
    @Query("SELECT * FROM basket_item WHERE deleted = 0") override fun live(): Flow<List<BasketItem>>
}

@Dao interface SettingDao : TableDao<Setting> {
    @Upsert override suspend fun upsert(items: List<Setting>)
    @Query("SELECT * FROM setting WHERE id = :id") override suspend fun get(id: String): Setting?
    @Query("SELECT * FROM setting") override suspend fun everything(): List<Setting>
    @Query("SELECT * FROM setting WHERE deleted = 0") override fun live(): Flow<List<Setting>>
}

@Database(entities = [SyncMeta::class, Person::class, Store::class, Category::class, Product::class, ProductAlias::class, ProductFormat::class, Expense::class, ExpenseLine::class, ManualPrice::class, ShoppingList::class, ShoppingItem::class, Template::class, TemplateItem::class, Wish::class, Budget::class, AntDecision::class, ClassRule::class, BasketItem::class, Setting::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun syncMeta(): SyncMetaDao
    abstract fun person(): PersonDao
    abstract fun store(): StoreDao
    abstract fun category(): CategoryDao
    abstract fun product(): ProductDao
    abstract fun productAlias(): ProductAliasDao
    abstract fun productFormat(): ProductFormatDao
    abstract fun expense(): ExpenseDao
    abstract fun expenseLine(): ExpenseLineDao
    abstract fun manualPrice(): ManualPriceDao
    abstract fun shoppingList(): ShoppingListDao
    abstract fun shoppingItem(): ShoppingItemDao
    abstract fun template(): TemplateDao
    abstract fun templateItem(): TemplateItemDao
    abstract fun wish(): WishDao
    abstract fun budget(): BudgetDao
    abstract fun antDecision(): AntDecisionDao
    abstract fun classRule(): ClassRuleDao
    abstract fun basketItem(): BasketItemDao
    abstract fun setting(): SettingDao

    /** Relació entre el tipus sincronitzable i la seva taula. */
    val tables: Map<String, TableDao<*>> by lazy { mapOf("person" to person(), "store" to store(), "category" to category(), "product" to product(), "product_alias" to productAlias(), "product_format" to productFormat(), "expense" to expense(), "expense_line" to expenseLine(), "manual_price" to manualPrice(), "shopping_list" to shoppingList(), "shopping_item" to shoppingItem(), "template" to template(), "template_item" to templateItem(), "wish" to wish(), "budget" to budget(), "ant_decision" to antDecision(), "class_rule" to classRule(), "basket_item" to basketItem(), "setting" to setting()) }

    companion object {
        const val NAME = "tiquets.db"
        /**
         * Cada canvi d'esquema ha d'afegir aquí la seva migració i pujar "version".
         * No es fa servir mai fallbackToDestructiveMigration: si falta una migració, l'aplicació falla en lloc d'esborrar dades.
         */
        val MIGRATIONS = arrayOf<Migration>()

        fun open(ctx: Context, demo: Boolean = false): AppDatabase = Room.databaseBuilder(ctx, AppDatabase::class.java, if (demo) "demo.db" else NAME).addMigrations(*MIGRATIONS).build()
    }
}
