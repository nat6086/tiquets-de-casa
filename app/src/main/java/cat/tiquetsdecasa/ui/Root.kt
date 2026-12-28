package cat.tiquetsdecasa.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cat.tiquetsdecasa.TiquetsApp
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.data.LocalPrefs
import cat.tiquetsdecasa.data.Repo
import cat.tiquetsdecasa.sync.FirebaseSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Estat general i accions que comparteixen totes les pantalles. */
class MainViewModel(a: Application) : AndroidViewModel(a) {
    val app = a as TiquetsApp
    val snapshot: StateFlow<Snapshot?> = app.repo.snapshot
    val prefs: StateFlow<LocalPrefs?> = app.prefs.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val pending: StateFlow<Int> = app.repo.pendingCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    class Message(val text: String, val undo: Repo.Undo? = null)
    val messages = Channel<Message>(Channel.BUFFERED)
    var busy by mutableStateOf(false); private set

    fun say(t: String) { messages.trySend(Message(t)) }
    /** Desa de manera atòmica. Si hi ha [message], ofereix desfer. */
    fun save(entities: List<Synced>, message: String? = null) = run { val u = app.repo.save(entities); if (message != null) messages.send(Message(message, u)) }
    fun save(vararg e: Synced, message: String? = null) = save(e.toList(), message)
    fun undo(u: Repo.Undo) = run { app.repo.undo(u) }
    fun setPrefs(f: (LocalPrefs) -> LocalPrefs) = run { app.prefs.update(f) }

    /** Executa i mostra qualsevol error: cap fallada queda amagada. */
    fun run(block: suspend () -> Unit) { viewModelScope.launch { guarded(block) } }
    fun work(block: suspend () -> Unit) { if (!busy) viewModelScope.launch { busy = true; try { guarded(block) } finally { busy = false } } }
    private suspend fun guarded(block: suspend () -> Unit) { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { say(FirebaseSync.explain(e)) } }

    fun start(i: Intent) { try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: android.content.ActivityNotFoundException) { say("No hi ha cap aplicació que ho pugui obrir") } }
}

/** Context que reben les pantalles. */
class Ui(val vm: MainViewModel, val s: Snapshot, val prefs: LocalPrefs, val today: LocalDate, val go: (String) -> Unit, val back: () -> Unit) {
    val app get() = vm.app
    val period get() = Period.containing(today, s.config.periodStartDay)
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(Tab("home", "Inici", Icons.Default.Home), Tab("shopping", "Compra", Icons.Default.ShoppingCart), Tab("add", "Afegir", Icons.Default.Add), Tab("expenses", "Despeses", Icons.AutoMirrored.Filled.ReceiptLong), Tab("stats", "Estadístiques", Icons.Default.BarChart))

@Composable fun Root(shared: Uri?, consumed: () -> Unit) {
    val vm: MainViewModel = viewModel(); val scan: ScanViewModel = viewModel()
    val snap by vm.snapshot.collectAsStateWithLifecycle(); val prefs by vm.prefs.collectAsStateWithLifecycle()
    val p = prefs ?: return
    TiquetsTheme(p.theme) {
        val s = snap
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (s == null || s.categories.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Main(vm, scan, s, p, shared, consumed)
        }
    }
}

@Composable private fun Main(vm: MainViewModel, scan: ScanViewModel, s: Snapshot, prefs: LocalPrefs, shared: Uri?, consumed: () -> Unit) {
    val nav = rememberNavController(); val entry by nav.currentBackStackEntryAsState(); val route = entry?.destination?.route ?: "home"
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now(); if (prefs.pendingRemovals.isNotBlank()) vm.run { vm.app.sync.flushRemovals() }; if (prefs.syncOn) vm.run { vm.app.sync.syncNow() } }
    if (prefs.syncOn && !prefs.demo) LaunchedEffect(prefs.houseId) { runCatching { vm.app.sync.remoteChanges(prefs.houseId, prefs.syncCursor).collect { vm.app.sync.syncNow() } }.onFailure { if (it is CancellationException) throw it } }

    fun tab(r: String) = nav.navigate(r) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
    val ui = remember(s, prefs, today) { Ui(vm, s, prefs, today, { r -> if (tabs.any { it.route == r }) tab(r) else nav.navigate(r) }, { nav.popBackStack() }) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { for (m in vm.messages) { val r = snack.showSnackbar(m.text, actionLabel = if (m.undo != null) "Desfer" else null, duration = SnackbarDuration.Short); if (r == SnackbarResult.ActionPerformed) m.undo?.let { vm.undo(it) } } }
    var adding by remember { mutableStateOf(false) }
    fun openScan(uri: Uri?) { if (uri != null) { scan.reset(); scan.open(uri, vm.app.contentResolver.getType(uri) == "application/pdf"); nav.navigate("scan") } }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { openScan(it) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { openScan(it) }
    LaunchedEffect(shared) { if (shared != null) { openScan(shared); consumed() } }

    val top = tabs.firstOrNull { route.startsWith(it.route) && it.route != "add" }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (top != null) Column {
                TopAppBar({ Text(if (top.route == "home") "Tiquets de casa" else top.label) }, actions = {
                    if (prefs.syncOn || prefs.syncError.isNotBlank()) IconButton({ ui.go("settings/sync") }) { Icon(if (prefs.syncError.isBlank()) Icons.Default.CloudDone else Icons.Default.CloudOff, if (prefs.syncError.isBlank()) "Sincronitzat" else "Error de sincronització") }
                    IconButton({ ui.go("settings") }) { Icon(Icons.Default.Settings, "Configuració") }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
                if (prefs.demo) Surface(color = LocalSignal.current.warn) { Text("MODE DE DEMOSTRACIÓ: dades fictícies", Modifier.fillMaxWidth().padding(8.dp), color = MaterialTheme.colorScheme.surface, style = MaterialTheme.typography.labelMedium) }
            }
        },
        bottomBar = {
            if (top != null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                tabs.forEach { t ->
                    if (t.route == "add") NavigationBarItem(false, { adding = true }, { FloatingActionButton({ adding = true }, Modifier.size(48.dp), containerColor = MaterialTheme.colorScheme.primary) { Icon(t.icon, "Afegir tiquet, despesa o producte") } }, alwaysShowLabel = false)
                    else NavigationBarItem(top == t, { tab(t.route) }, { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) })
                }
            }
        },
    ) { pad ->
        NavHost(nav, "home", Modifier.padding(pad).consumeWindowInsets(pad).imePadding()) {
            composable("home") { HomeScreen(ui) }
            composable("shopping") { ShoppingScreen(ui) }
            composable("expenses") { ExpensesScreen(ui) }
            composable("stats") { StatsScreen(ui) }
            composable("expense/{id}") { ExpenseScreen(ui, it.arguments?.getString("id").orEmpty()) }
            composable("manual/{id}") { ManualScreen(ui, it.arguments?.getString("id").orEmpty()) }
            composable("review/{id}") { b -> EditReceiptScreen(ui, b.arguments?.getString("id").orEmpty()) }
            composable("scan") { ScanScreen(ui, scan) }
            composable("template/{id}") { TemplateScreen(ui, it.arguments?.getString("id").orEmpty()) }
            composable("import") { ImportScreen(ui) }
            composable("product/{id}") { ProductScreen(ui, it.arguments?.getString("id").orEmpty()) }
            composable("lists") { ListHistoryScreen(ui) }
            composable("settings") { SettingsScreen(ui, "") }
            composable("settings/{section}") { SettingsScreen(ui, it.arguments?.getString("section").orEmpty()) }
        }
    }
    if (adding) ModalBottomSheet({ adding = false }) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Afegir", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            AddRow(Icons.Default.PhotoCamera, "Fotografiar tiquet") { adding = false; scan.reset(); nav.navigate("scan") }
            AddRow(Icons.Default.Image, "Importar fotografia") { adding = false; photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            AddRow(Icons.Default.PictureAsPdf, "Importar PDF") { adding = false; pdf.launch(arrayOf("application/pdf")) }
            AddRow(Icons.Default.Euro, "Despesa ràpida") { adding = false; nav.navigate("manual/new") }
            AddRow(Icons.Default.AddShoppingCart, "Afegir producte a la compra") { adding = false; ShoppingFocus.request = true; tab("shopping") }
        }
    }
}
@Composable fun AddRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Text(text, style = MaterialTheme.typography.bodyLarge) }
}
