package cat.tiquetsdecasa.core

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Entitat sincronitzable: identificador únic i esborrat lògic (permet desfer i propagar l'eliminació). */
interface Synced { val id: String; val deleted: Boolean }

enum class PersonKind(val label: String) { ADULT("Adult"), CHILD("Infant"), GROUP("Família o compte"), THING("Casa, cotxe…"), PET("Mascota"), GIFTEE("Destinatari de regals") }
enum class ExpenseKind(val label: String) { RECEIPT("Tiquet"), INVOICE("Factura"), MANUAL("Despesa manual"), REFUND("Devolució") }
enum class LineKind { PRODUCT, DISCOUNT, ADJUSTMENT }
enum class Necessity(val label: String) { NECESSARY("Necessari"), DISPENSABLE("Prescindible"), IMPULSE("Impulsiu"), NONE("Sense classificar") }
enum class Planning(val label: String) { PLANNED("Planificada"), URGENT("D'urgència"), NONE("Sense classificar") }
enum class PayMethod(val label: String) { CARD("Targeta"), CASH("Efectiu"), BIZUM("Bizum"), TRANSFER("Transferència"), DEBIT("Rebut domiciliat"), OTHER("Altres") }
enum class ListStatus { ACTIVE, ARCHIVED }
enum class WishPriority(val label: String) { HIGH("Alta"), MEDIUM("Mitjana"), LOW("Baixa") }
enum class WishStatus(val label: String) { PENDING("Pendent"), POSTPONED("Ajornat"), BOUGHT("Comprat"), DISCARDED("Descartat") }
enum class BudgetPeriod(val label: String) { MONTH("Mensual"), YEAR("Anual") }
enum class AntDecisionKind(val label: String) { NECESSARY("És necessari"), REDUCE("Ho podem reduir"), ELIMINATE("Ho podem eliminar"), NEVER("No tornar a suggerir-ho") }

@Serializable @Entity(tableName = "person")
data class Person(
    @PrimaryKey override val id: String, val name: String = "", val kind: PersonKind = PersonKind.ADULT,
    val payer: Boolean = false, val beneficiary: Boolean = true, val species: String = "", val sort: Int = 0,
    val archived: Boolean = false, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "store")
data class Store(
    @PrimaryKey override val id: String, val name: String = "", val supermarket: Boolean = false, val bazaar: Boolean = false,
    /** Textos que l'identifiquen als tiquets, separats per "|". */
    val aliases: String = "", val categoryId: String? = null, val archived: Boolean = false, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "category", indices = [Index("parentId")])
data class Category(
    @PrimaryKey override val id: String, val name: String = "", val parentId: String? = null, val icon: String = "", val color: Long = 0xFF607D8B,
    val sort: Int = 0, val archived: Boolean = false,
    /** Categories mèdiques o essencials: el detector no en proposa mai l'eliminació. */
    val essential: Boolean = false,
    /** Si s'ha fusionat, les dades antigues es llegeixen com a la categoria de destí. */
    val mergedInto: String? = null, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "product")
data class Product(
    @PrimaryKey override val id: String, val name: String = "", val brand: String = "", val section: String = "", val categoryId: String? = null,
    val subcategoryId: String? = null, val essential: Boolean = false, val necessity: Necessity = Necessity.NONE, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "product_alias", indices = [Index("productId")])
data class ProductAlias(
    @PrimaryKey override val id: String, val productId: String = "", val storeId: String? = null, val text: String = "", override val deleted: Boolean = false,
) : Synced

/** Format comercial conegut (introduït per l'usuari o deduït d'un tiquet). */
@Serializable @Entity(tableName = "product_format", indices = [Index("productId")])
data class ProductFormat(
    @PrimaryKey override val id: String, val productId: String = "", val storeId: String? = null, val qty: Double = 1.0, val unit: MeasureUnit = MeasureUnit.U,
    val usual: Boolean = false, override val deleted: Boolean = false,
) : Synced

/** Capçalera de qualsevol despesa. El detall econòmic és sempre a [ExpenseLine]; una despesa manual en té una. */
@Serializable @Entity(tableName = "expense", indices = [Index("date"), Index("storeId")])
data class Expense(
    @PrimaryKey override val id: String, val kind: ExpenseKind = ExpenseKind.MANUAL, val storeId: String? = null, val date: Long = 0, val minute: Int? = null,
    val totalCents: Long = 0, val payerId: String? = null, val beneficiaryId: String? = null, val payMethod: PayMethod = PayMethod.CARD, val notes: String = "",
    /** Fitxer local; les fotografies no surten mai del dispositiu. */
    val photo: String = "",
    val planning: Planning = Planning.NONE, val planningConfirmed: Boolean = false, val recurring: Boolean = false, val extraordinary: Boolean = false,
    val listId: String? = null, val duplicateOk: Boolean = false, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "expense_line", indices = [Index("expenseId"), Index("productId")])
data class ExpenseLine(
    @PrimaryKey override val id: String, val expenseId: String = "", val sort: Int = 0, val kind: LineKind = LineKind.PRODUCT, val name: String = "",
    val productId: String? = null, val categoryId: String? = null, val subcategoryId: String? = null,
    val qty: Double = 1.0, val unit: MeasureUnit = MeasureUnit.U,
    /** Contingut net de cada envàs, si es coneix (p. ex. 500 g). */
    val netQty: Double? = null, val netUnit: MeasureUnit? = null,
    /** Import amb signe. La suma de totes les línies és el total de la despesa. */
    val cents: Long = 0,
    /** En un descompte: línia a la qual s'aplica; null = a tot el tiquet. */
    val discountFor: String? = null,
    val necessity: Necessity = Necessity.NONE, val necessityConfirmed: Boolean = false, val offList: Boolean = false,
    val beneficiaryId: String? = null, /** Mascotes separades per comes. */ val petIds: String = "", val gifteeId: String? = null,
    val lowConfidence: Boolean = false, override val deleted: Boolean = false,
) : Synced

/** Preu introduït a mà. Els dels tiquets es dedueixen de [ExpenseLine] i no es dupliquen. */
@Serializable @Entity(tableName = "manual_price", indices = [Index("productId")])
data class ManualPrice(
    @PrimaryKey override val id: String, val productId: String = "", val storeId: String = "", val date: Long = 0, val cents: Long = 0, val discountCents: Long = 0,
    val netQty: Double = 1.0, val netUnit: MeasureUnit = MeasureUnit.U, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "shopping_list")
data class ShoppingList(
    @PrimaryKey override val id: String, val name: String = "", val status: ListStatus = ListStatus.ACTIVE, val createdAt: Long = 0, val finishedAt: Long? = null,
    /** Instantània de la compra prevista, en JSON, presa abans de finalitzar. */
    val snapshot: String = "", override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "shopping_item", indices = [Index("listId")])
data class ShoppingItem(
    @PrimaryKey override val id: String, val listId: String = "", val productId: String? = null, val name: String = "", val section: String = "", val qty: Double = 1.0,
    val unit: MeasureUnit = MeasureUnit.U, val brand: String = "", val storeId: String? = null, val estimateCents: Long? = null, val notes: String = "",
    val addedBy: String? = null, val boughtBy: String? = null, val bought: Boolean = false, val createdAt: Long = 0, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "template")
data class Template(@PrimaryKey override val id: String, val name: String = "", val sort: Int = 0, override val deleted: Boolean = false) : Synced

@Serializable @Entity(tableName = "template_item", indices = [Index("templateId")])
data class TemplateItem(
    @PrimaryKey override val id: String, val templateId: String = "", val name: String = "", val section: String = "", /** 0 = sense quantitat indicada. */ val qty: Double = 0.0,
    val unit: MeasureUnit = MeasureUnit.U, val notes: String = "", val enabled: Boolean = true, val optional: Boolean = false, val sort: Int = 0, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "wish")
data class Wish(
    @PrimaryKey override val id: String, val name: String = "", val categoryId: String? = null, val estimateCents: Long? = null, val priority: WishPriority = WishPriority.MEDIUM,
    val personId: String? = null, val plannedDate: Long? = null, val photo: String = "", val link: String = "", val notes: String = "", val createdAt: Long = 0,
    /** Hores d'espera abans de comprar (0 = cap). */ val waitHours: Int = 0, val status: WishStatus = WishStatus.PENDING, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "budget")
data class Budget(
    @PrimaryKey override val id: String, val name: String = "", val period: BudgetPeriod = BudgetPeriod.MONTH, val cents: Long = 0,
    /** null = totes les despeses. */ val categoryId: String? = null, val warn70: Boolean = true, val warn85: Boolean = true, val warn100: Boolean = true, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "ant_decision")
data class AntDecision(@PrimaryKey override val id: String, val label: String = "", val decision: AntDecisionKind = AntDecisionKind.NECESSARY, override val deleted: Boolean = false) : Synced

/** Regla apresa de les correccions: text normalitzat → producte, categoria i necessitat. L'id és determinista. */
@Serializable @Entity(tableName = "class_rule")
data class ClassRule(
    @PrimaryKey override val id: String, val text: String = "", val categoryId: String? = null, val subcategoryId: String? = null, val productId: String? = null,
    val necessity: Necessity = Necessity.NONE, override val deleted: Boolean = false,
) : Synced

@Serializable @Entity(tableName = "basket_item")
data class BasketItem(@PrimaryKey override val id: String, val productId: String = "", val qty: Double = 1.0, val unit: MeasureUnit = MeasureUnit.U, override val deleted: Boolean = false) : Synced

/** Configuració compartida de la casa (clau/valor). Les preferències de cada mòbil són a DataStore. */
@Serializable @Entity(tableName = "setting")
data class Setting(@PrimaryKey override val id: String, val value: String = "", override val deleted: Boolean = false) : Synced

/** Preferències compartides, amb valors inicials. */
data class SharedConfig(
    val periodStartDay: Int = 1, val payday: Int? = null, val antMaxCents: Long = 1000, val antMinRepeats: Int = 3, val antMinTotalCents: Long = 1000,
    val antDays: Int = 30, val antHistoryMonths: Int = 3, val priceMaxAgeDays: Int = 90,
    val heat1: Long = 2000, val heat2: Long = 5000, val heat3: Long = 10000, val wishWaitHours: Int = 48,
) {
    fun toSettings() = listOf(
        "periodStartDay" to periodStartDay, "payday" to (payday ?: 0), "antMaxCents" to antMaxCents, "antMinRepeats" to antMinRepeats, "antMinTotalCents" to antMinTotalCents,
        "antDays" to antDays, "antHistoryMonths" to antHistoryMonths, "priceMaxAgeDays" to priceMaxAgeDays, "heat1" to heat1, "heat2" to heat2, "heat3" to heat3, "wishWaitHours" to wishWaitHours,
    ).map { Setting(it.first, it.second.toString()) }

    companion object {
        fun from(s: List<Setting>): SharedConfig {
            val m = s.filter { !it.deleted }.associate { it.id to it.value.toLongOrNull() }
            val d = SharedConfig()
            fun i(k: String, def: Int, r: IntRange) = m[k]?.toInt()?.coerceIn(r) ?: def
            fun l(k: String, def: Long) = m[k]?.coerceAtLeast(0) ?: def
            return SharedConfig(
                i("periodStartDay", 1, 1..31), m["payday"]?.toInt()?.takeIf { it in 1..31 }, l("antMaxCents", d.antMaxCents), i("antMinRepeats", 3, 1..100),
                l("antMinTotalCents", d.antMinTotalCents), i("antDays", 30, 7..365), i("antHistoryMonths", 3, 1..12), i("priceMaxAgeDays", 90, 1..3650),
                l("heat1", d.heat1), l("heat2", d.heat2), l("heat3", d.heat3), i("wishWaitHours", 48, 0..72),
            )
        }
    }
}

/** Foto immutable de totes les dades vives. Tota l'analítica es calcula a partir d'aquí. */
data class Snapshot(
    val persons: List<Person> = emptyList(), val stores: List<Store> = emptyList(), val categories: List<Category> = emptyList(), val products: List<Product> = emptyList(),
    val aliases: List<ProductAlias> = emptyList(), val formats: List<ProductFormat> = emptyList(), val expenses: List<Expense> = emptyList(), val lines: List<ExpenseLine> = emptyList(),
    val manualPrices: List<ManualPrice> = emptyList(), val lists: List<ShoppingList> = emptyList(), val items: List<ShoppingItem> = emptyList(), val templates: List<Template> = emptyList(),
    val templateItems: List<TemplateItem> = emptyList(), val wishes: List<Wish> = emptyList(), val budgets: List<Budget> = emptyList(), val decisions: List<AntDecision> = emptyList(),
    val rules: List<ClassRule> = emptyList(), val basket: List<BasketItem> = emptyList(), val settings: List<Setting> = emptyList(),
) {
    val config by lazy { SharedConfig.from(settings) }
    val storeById by lazy { stores.associateBy { it.id } }
    val personById by lazy { persons.associateBy { it.id } }
    val productById by lazy { products.associateBy { it.id } }
    private val catById by lazy { categories.associateBy { it.id } }
    val linesByExpense by lazy { lines.groupBy { it.expenseId } }
    val expenseById by lazy { expenses.associateBy { it.id } }
    val entries by lazy { Ledger.flatten(this) }
    val prices by lazy { Prices.observations(this) }

    /** Segueix les fusions de categories (amb límit per evitar cicles). */
    fun category(id: String?): Category? {
        var c = catById[id ?: return null]; var n = 0
        while (c?.mergedInto != null && n++ < 10) c = catById[c.mergedInto] ?: break
        return c
    }
    fun categoryName(id: String?) = category(id)?.name ?: "Altres"
    fun storeName(id: String?) = storeById[id]?.name ?: "Sense establiment"
    fun personName(id: String?) = personById[id]?.name ?: ""
    val mainCategories by lazy { categories.filter { it.parentId == null && !it.archived && it.mergedInto == null }.sortedBy { it.sort } }
    fun subcategories(parent: String?) = categories.filter { it.parentId == parent && parent != null && !it.archived && it.mergedInto == null }.sortedBy { it.sort }
    val activeList by lazy { lists.filter { it.status == ListStatus.ACTIVE }.minWithOrNull(compareBy({ it.createdAt }, { it.id })) }
    private val activeIds by lazy { lists.filter { it.status == ListStatus.ACTIVE }.map { it.id }.toSet() }
    /** Si dos mòbils tenien cadascun la seva compra activa abans d'unir-se, es mostren juntes i no s'amaga res. */
    fun itemsOf(listId: String?) = if (listId != null && listId == activeList?.id) items.filter { it.listId in activeIds } else items.filter { it.listId == listId }
}
