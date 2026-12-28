package cat.tiquetsdecasa

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Obre l'aplicació real, passa per totes les seccions i desa una despesa. */
@OptIn(ExperimentalTestApi::class)
class AppSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun waitText(t: String) = rule.waitUntilAtLeastOneExists(hasText(t, substring = true), 20_000)

    @Test fun seccionsIDespesaRapida() {
        waitText("Tiquets de casa"); waitText("Definir el pressupost")
        rule.onNodeWithText("Compra").performClick(); waitText("Afegir: 2 kg")
        rule.onNodeWithText("Plantilles").performClick(); waitText("Compra setmanal familiar"); rule.onNodeWithText("Compra setmanal familiar").performClick(); waitText("Afegir 58 productes a la compra"); rule.onNodeWithContentDescription("Enrere").performClick()
        for (t in listOf("Compres pendents" to "Alta", "Preus" to "Cercar un producte")) { rule.onNodeWithText(t.first).performScrollTo().performClick(); if (t.first == "Preus") waitText(t.second) else waitText("No hi ha res") }
        rule.onNodeWithText("Despeses").performClick(); waitText("Encara no hi ha cap despesa")
        rule.onNodeWithContentDescription("Afegir tiquet, despesa o producte").performClick(); waitText("Despesa ràpida"); rule.onNodeWithText("Despesa ràpida").performClick()
        waitText("Import"); rule.onNode(hasSetTextAction() and hasText("Import")).performTextInput("12,50"); rule.onNodeWithText("Oci i entreteniment").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Import"))).performScrollToNode(hasText("Desar")); rule.onNodeWithText("Desar").performClick(); waitText("12,50 €")
        rule.activityRule.scenario.recreate(); waitText("12,50 €")
        rule.onNodeWithText("Estadístiques").performClick(); waitText("Ritme de despesa")
        for (t in listOf("Supermercats" to "La mateixa cistella", "Hàbits" to "Compra planificada", "Despeses formiga" to "Possibles despeses")) { rule.onNodeWithText(t.first).performScrollTo().performClick(); waitText(t.second) }
        rule.onNodeWithContentDescription("Configuració").performClick()
        for (t in listOf("Perfil i aspecte" to "Aquest mòbil", "Família i persones" to "Compte comú", "Mascotes" to "Afegir una mascota", "Pressupostos" to "Pressupost mensual", "Categories" to "Alimentació", "Establiments" to "Mercadona", "Període i càlculs" to "El mes comença", "Notificacions" to "Avisos de pressupost", "Casa compartida" to "Escanejar el QR", "Còpies i exportació" to "Crear una còpia", "Privacitat" to "publicitat", "Informació" to "Versió")) {
            rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(t.first)); rule.onNodeWithText(t.first).performClick(); waitText(t.second); rule.onNodeWithContentDescription("Enrere").performClick(); waitText("Configuració")
        }
    }

    /** Enganxar una llista per dies, corregir-la, desar-la i combinar dos dies en una sola compra. */
    @Test fun crearPlantillesICombinarles() {
        fun scroll(t: String) = rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true))
        waitText("Tiquets de casa"); rule.onNodeWithText("Compra").performClick(); waitText("Afegir: 2 kg"); rule.onNodeWithText("Plantilles").performClick(); waitText("Crear plantilla"); rule.onNodeWithText("Crear plantilla").performClick()
        for (t in listOf("Crear manualment", "Enganxar una llista de text", "Importar un fitxer TXT", "Importar un PDF")) waitText(t)
        rule.onNodeWithText("Enganxar una llista de text").performClick(); waitText("Una línia per producte")
        rule.onNode(hasSetTextAction()).performTextInput("Dilluns\nPit de pollastre 600 g\nOus 4 u\nPa integral\nDimarts\npit de pollastre 0,5 kg\nMató 150 g"); rule.onNodeWithText("Continuar").performScrollTo().performClick()
        waitText("Revisar abans de desar"); waitText("S'han trobat 2 dies"); waitText("sense quantitat"); rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasContentDescription("Treure Pa integral")); rule.onNodeWithContentDescription("Treure Pa integral").performClick(); rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0); rule.onNodeWithText("Dimarts").performClick(); waitText("Mató")
        rule.onNodeWithText("Desar 2 plantilles").performClick(); waitText("Combinar plantilles"); rule.waitUntilDoesNotExist(hasText("2 plantilles desades"), 20_000); rule.onNodeWithText("Combinar plantilles").performClick()
        scroll("Dilluns"); rule.onNodeWithText("Dilluns").performClick(); scroll("Dimarts"); rule.onNodeWithText("Dimarts").performClick(); waitText("Generar la llista (2)"); rule.onNodeWithText("Generar la llista (2)").performClick()
        waitText("Llista combinada"); waitText("1,1 kg"); scroll("Generar la llista de compra"); rule.onNodeWithText("Generar la llista de compra").performClick()
        waitText("0 de 3 comprats"); waitText("Pit de pollastre")
    }
}
