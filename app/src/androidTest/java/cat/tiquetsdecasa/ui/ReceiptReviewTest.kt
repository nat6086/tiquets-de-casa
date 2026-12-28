package cat.tiquetsdecasa.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.data.LocalPrefs
import cat.tiquetsdecasa.data.ThemeMode
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

/** El cas d'un usuari real: total mal llegit (la base de l'IVA) i línies dubtoses que es van confirmant. */
@OptIn(ExperimentalTestApi::class)
class ReceiptReviewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var saved: ReceiptDraft? = null

    private fun open(sure: Boolean) {
        val e = Expense("e", ExpenseKind.RECEIPT, null, 20000, null, 6004)
        val lines = listOf("Pa" to 2000L, "Peix" to 2607L, "Fruita" to 2000L).mapIndexed { i, (n, c) -> DraftLine(ExpenseLine("l$i", "e", i, name = n, cents = c, categoryId = "cat_alimentacio", lowConfidence = i < 2), n) }
        rule.setContent { val vm: MainViewModel = viewModel(); TiquetsTheme(ThemeMode.DARK) { ReceiptEditor(Ui(vm, Seeds.snapshot(), LocalPrefs(), LocalDate.now(), {}, {}), ReceiptDraft(e, lines, "Genèric", 6004, emptyList(), sure), "Revisar el tiquet", {}, false) { d, _, _ -> saved = d } } }
        rule.onNodeWithText("Desar 60,04 €").assertExists(); shown("hi ha 6,03 € de diferència"); shown("2 línies per comprovar")
    }
    private fun shown(t: String) { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t, substring = true)) }
    private fun line(n: String) { shown(n); rule.onNodeWithText(n).performClick(); rule.waitUntilAtLeastOneExists(hasText("Quantitat"), 5000); rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("D'acord")); rule.onNodeWithText("D'acord").performClick(); rule.waitUntilDoesNotExist(hasText("Quantitat"), 5000) }

    @Test fun confirmarLiniesActualitzaElTotalIElsAvisos() {
        open(false); line("Pa")
        rule.onNodeWithText("Desar 66,07 €").assertExists(); rule.onNodeWithText("Les línies quadren amb el total").assertExists(); shown("1 línies per comprovar"); rule.onAllNodesWithText("de diferència", substring = true).assertCountEquals(0); shown("Total llegit al tiquet: 60,04 €")
        line("Peix"); rule.onAllNodesWithText("per comprovar", substring = true).assertCountEquals(0)
        rule.onNodeWithText("Desar 66,07 €").performClick(); rule.runOnIdle { assertEquals(6607, saved!!.expense.totalCents) }
    }

    @Test fun confirmarHoTotDeCop() { open(false); rule.onNodeWithText("Ja les he comprovat totes").performClick(); rule.onNodeWithText("Desar 66,07 €").assertExists(); rule.onAllNodesWithText("per comprovar", substring = true).assertCountEquals(0) }

    @Test fun totalConfirmatPelTiquetNoEsPerd() { open(true); rule.onNodeWithText("Ja les he comprovat totes").performClick(); rule.onNodeWithText("Desar 60,04 €").assertExists(); rule.onNodeWithText("Usar 66,07 €").performClick(); rule.onNodeWithText("Desar 66,07 €").assertExists() }
}
