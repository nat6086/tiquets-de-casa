package cat.tiquetsdecasa.core

/** Operacions sobre despeses. Retornen les entitats que cal desar conjuntament en una transacció. */
object ExpenseOps {
    /** Camps que omple el formulari ràpid; només l'import i la categoria són obligatoris. */
    data class Manual(
        val cents: Long, val categoryId: String, val subcategoryId: String? = null, val name: String = "", val storeId: String? = null, val date: Long, val minute: Int? = null, val payerId: String? = null,
        val beneficiaryId: String? = "per_familia", val payMethod: PayMethod = PayMethod.CARD, val notes: String = "", val photo: String = "", val necessity: Necessity = Necessity.NONE, val planning: Planning = Planning.NONE,
        val recurring: Boolean = false, val extraordinary: Boolean = false, val petIds: List<String> = emptyList(), val gifteeId: String? = null, val refund: Boolean = false, val invoice: Boolean = false,
    )

    fun save(s: Snapshot, m: Manual, existing: Expense? = null): List<Synced> {
        require(m.cents > 0) { "L'import ha de ser més gran que zero" }
        val old = existing?.let { s.linesByExpense[it.id].orEmpty() }.orEmpty()
        require(old.size <= 1) { "Una despesa amb diverses línies s'edita a la revisió del tiquet" }
        val signed = if (m.refund) -m.cents else m.cents
        val kind = when { m.refund -> ExpenseKind.REFUND; m.invoice -> ExpenseKind.INVOICE; else -> ExpenseKind.MANUAL }
        val e = (existing ?: Expense(Ids.new())).copy(kind = kind, storeId = m.storeId, date = m.date, minute = m.minute, totalCents = signed, payerId = m.payerId, beneficiaryId = m.beneficiaryId, payMethod = m.payMethod,
            notes = m.notes, photo = m.photo, planning = m.planning, planningConfirmed = m.planning != Planning.NONE, recurring = m.recurring, extraordinary = m.extraordinary)
        val name = m.name.ifBlank { s.categoryName(m.subcategoryId ?: m.categoryId) }
        val l = (old.firstOrNull() ?: ExpenseLine(Ids.new())).copy(expenseId = e.id, name = name, categoryId = m.categoryId, subcategoryId = m.subcategoryId, cents = signed, necessity = m.necessity,
            necessityConfirmed = m.necessity != Necessity.NONE, petIds = m.petIds.joinToString(","), gifteeId = m.gifteeId)
        val n = TextMatch.norm(m.name)
        val rule = if (n.isNotBlank()) listOf(ClassRule(Ids.of("rule", n), n, m.categoryId, m.subcategoryId, null, m.necessity)) else emptyList()
        return listOf<Synced>(e, l) + rule
    }

    /** Eliminació lògica de la despesa i les seves línies; [restore] la desfà. */
    fun delete(s: Snapshot, e: Expense): List<Synced> = listOf<Synced>(e.copy(deleted = true)) + s.linesByExpense[e.id].orEmpty().map { it.copy(deleted = true) }
    fun restore(deleted: List<Synced>): List<Synced> = deleted.map { when (it) { is Expense -> it.copy(deleted = false); is ExpenseLine -> it.copy(deleted = false); is ShoppingItem -> it.copy(deleted = false); is TemplateItem -> it.copy(deleted = false); is Wish -> it.copy(deleted = false); else -> it } }

    fun duplicate(s: Snapshot, e: Expense, today: Long): List<Synced> {
        val n = e.copy(id = Ids.new(), date = today, minute = null, photo = "", listId = null, duplicateOk = true)
        val src = s.linesByExpense[e.id].orEmpty(); val map = src.associate { it.id to Ids.new() }
        return listOf<Synced>(n) + src.map { it.copy(id = map[it.id]!!, expenseId = n.id, discountFor = map[it.discountFor]) }
    }

    /** Desa un tiquet editat: substitueix les línies, elimina les que ja no hi són i el torna a quadrar. */
    fun replaceLines(s: Snapshot, e: Expense, lines: List<ExpenseLine>): List<Synced> {
        val balanced = Ledger.balance(e, lines.map { it.copy(expenseId = e.id) })
        val keep = balanced.map { it.id }.toSet()
        return listOf<Synced>(e) + balanced + s.linesByExpense[e.id].orEmpty().filter { it.id !in keep }.map { it.copy(deleted = true) }
    }

    /** Fusiona categories sense tocar cap despesa: l'historial es llegeix a través de [Category.mergedInto]. */
    fun mergeCategory(s: Snapshot, from: Category, into: Category): List<Synced> {
        require(from.id != into.id && (from.parentId == null) == (into.parentId == null) && s.category(into.id)?.id != from.id)
        return listOf<Synced>(from.copy(mergedInto = into.id, archived = true)) + (if (from.parentId == null) s.categories.filter { it.parentId == from.id }.map { it.copy(parentId = into.id) } else emptyList())
    }

    /** Patch de necessitat per línia: la confirma i recorda la preferència per a futures compres. */
    fun classify(line: ExpenseLine, n: Necessity): List<Synced> {
        val t = TextMatch.norm(line.name)
        return listOf<Synced>(line.copy(necessity = n, necessityConfirmed = n != Necessity.NONE)) + if (t.isBlank()) emptyList() else listOf(ClassRule(Ids.of("rule", t), t, line.categoryId, line.subcategoryId, line.productId, n))
    }
}
