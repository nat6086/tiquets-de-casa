package cat.tiquetsdecasa.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import cat.tiquetsdecasa.core.*
import cat.tiquetsdecasa.sync.Invite
import cat.tiquetsdecasa.sync.JoinRequest
import cat.tiquetsdecasa.sync.Member
import cat.tiquetsdecasa.work.SyncWorker
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.util.concurrent.Executors

fun qrBitmap(text: String, size: Int = 700): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
}

@Composable fun SyncSettings(ui: Ui) {
    val vm = ui.vm; val sync = ui.app.sync; val p = ui.prefs; val pending by vm.pending.collectAsState(); val sig = LocalSignal.current
    var uid by remember { mutableStateOf<String?>(null) }; var email by remember { mutableStateOf<String?>(null) }; var tick by remember { mutableIntStateOf(0) }
    var members by remember { mutableStateOf(emptyList<Member>()) }; var requests by remember { mutableStateOf(emptyList<JoinRequest>()) }; var invite by remember { mutableStateOf<Invite?>(null) }; var scanning by remember { mutableStateOf(false) }; var code by remember { mutableStateOf("") }; var joining by remember { mutableStateOf<Invite?>(null) }; var dialog by remember { mutableStateOf("") }; var newName by remember { mutableStateOf("") }
    val myName = ui.s.personName(p.me).ifBlank { "Membre" }
    LaunchedEffect(p.fbProject, p.houseId, p.pendingHouse, tick) {
        if (!p.firebaseReady || p.demo) return@LaunchedEffect
        vm.run { uid = sync.uid(); email = sync.email(); if (uid != null && p.houseId.isNotBlank() && p.syncOn) { members = sync.members(); requests = if (members.any { it.uid == uid && it.owner }) sync.requests() else emptyList() } }
    }
    // Mentre s'espera confirmació, es comprova cada pocs segons.
    LaunchedEffect(p.pendingHouse) { while (p.pendingHouse.isNotBlank()) { val ok = runCatching { sync.checkJoined() }.getOrDefault(false); if (ok) { SyncWorker.periodic(ui.app); vm.run { sync.syncNow() }; break }; kotlinx.coroutines.delay(6000) } }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.work { sync.configure(ui.app.files.open(u).use { String(it.readBytes()) }); vm.say("Firebase configurat") } }
    fun begin(i: Invite) { scanning = false; vm.work { sync.prepare(i); joining = i; tick++ } }

    if (p.demo) { Empty("El mode de demostració no se sincronitza."); return }
    if (scanning) { QrScanner({ scanning = false }) { t -> Invite.parse(t)?.let { begin(it) } ?: vm.say("Aquest QR no és una invitació de Tiquets de casa") }; return }
    ScreenColumn {
        if (vm.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (p.syncError.isNotBlank()) item { AlertRow(p.syncError, 3) { vm.run { sync.syncNow() } } }
        when {
            p.houseId.isNotBlank() -> {
                val owner = members.any { it.uid == uid && it.owner }
                item { SectionCard(p.houseName.ifBlank { "Casa compartida" }) {
                    Hint(if (p.lastSync == 0L) "Encara no s'ha sincronitzat" else "Última sincronització: " + java.time.Instant.ofEpochMilli(p.lastSync).atZone(java.time.ZoneId.systemDefault()).let { Dates.format(it.toLocalDate()) + " " + Dates.time(it.hour * 60 + it.minute) })
                    Hint(if (pending == 0) "Tot està enviat" else "$pending canvis pendents d'enviar"); Button({ vm.work { sync.syncNow().getOrThrow(); vm.say("Sincronitzat"); tick++ } }, Modifier.fillMaxWidth()) { Text("Sincronitzar ara") }
                } }
                if (uid == null) item { SignIn(ui) { tick++ } }
                requests.forEach { r -> item(key = r.uid) { SectionCard("${r.name} vol entrar a la casa") { Text("Confirmeu-ho només si coneixeu aquesta persona: veurà totes les despeses."); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ vm.work { sync.approve(r); invite = null; vm.say("${r.name} ja és membre"); tick++ } }) { Text("Confirmar") }; OutlinedButton({ vm.work { sync.reject(r); invite = null; tick++ } }) { Text("Rebutjar") } } } } }
                item { SectionCard("Membres", action = { TextButton({ tick++ }) { Text("Actualitzar") } }) { members.forEach { m -> Row(verticalAlignment = Alignment.CenterVertically) { Text(m.name + (if (m.owner) " (creador)" else "") + if (m.uid == uid) " · aquest mòbil" else "", Modifier.weight(1f)); if (p.pendingRemovals.lines().any { it.startsWith("${p.houseId}|${m.uid}|") }) Hint("Baixa pendent", color = sig.warn) else if (owner && !m.owner) TextButton({ vm.work { if (sync.revoke(m)) vm.say("S'ha revocat l'accés de ${m.name}") else { SyncWorker.soon(ui.app); vm.say("Sense connexió: es revocarà quan torni. Fins llavors ${m.name} encara hi té accés.") }; tick++ } }) { Text("Revocar l'accés") } } } } }
                if (owner) item { SectionCard("Convidar") {
                    val i = invite
                    if (i == null) { Hint("La invitació caduca en 24 hores i només es pot fer servir una vegada."); Button({ vm.work { invite = sync.createInvite() } }) { Text("Crear una invitació") } } else {
                        val qr = remember(i) { qrBitmap(i.encode()).asImageBitmap() }; Image(qr, "Codi QR de la invitació", Modifier.size(240.dp).align(Alignment.CenterHorizontally)); Text(i.code.chunked(4).joinToString(" "), Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Hint("Quan l'altra persona l'escanegi, premeu Actualitzar i confirmeu-ne l'entrada."); Row { TextButton({ vm.start(ui.app.files.shareText(i.encode())) }) { Text("Enviar-la") }; TextButton({ tick++ }) { Text("Actualitzar") }; TextButton({ vm.work { sync.revokeInvite(i.code); invite = null; vm.say("Invitació revocada") } }) { Text("Revocar-la") } }
                    } } }
                item { TextButton({ dialog = "leave" }) { Text("Desvincular aquest mòbil", color = sig.bad) } }
            }
            p.pendingHouse.isNotBlank() -> item { SectionCard("Esperant confirmació") { CircularProgressIndicator(); Text("La persona que ha creat «${p.houseName}» ha de confirmar la vostra entrada des del seu mòbil."); TextButton({ vm.run { sync.cancelJoin() } }) { Text("Cancel·lar") } } }
            else -> {
                item { SectionCard("Compartir amb un altre mòbil") { Text("És opcional: sense això, l'aplicació funciona igual en aquest mòbil."); Hint(if (p.firebaseReady) "Firebase ja està configurat (${p.fbProject})." else "Cal un projecte gratuït de Firebase vostre. La guia docs/FIREBASE.md explica com crear-lo.") } }
                if (p.pendingRemovals.isNotBlank()) item { AlertRow("Hi ha una baixa pendent d'enviar al servidor. S'enviarà sola quan hi hagi connexió; toqueu per provar-ho ara.", 2) { vm.work { vm.say(if (sync.flushRemovals()) "Baixa enviada" else "Encara no hi ha connexió") } } }
                if (p.dataHouse.isNotBlank() && uid != null) item { SectionCard("Tornar a la casa anterior") { Hint("Les dades d'aquest mòbil són d'una casa a la qual ja no està vinculat."); FilledTonalButton({ vm.work { if (sync.reconnect()) { SyncWorker.periodic(ui.app); sync.syncNow().getOrThrow(); tick++ } else vm.say("Ja no en sou membre. Demaneu una invitació nova.") } }) { Text("Tornar a vincular") } } }
                val j = joining
                if (j != null) item { SectionCard("Unir-me a una casa") { if (uid == null) SignIn(ui) { tick++ } else { Text("Abans d'unir les dades es farà una còpia automàtica."); Button({ dialog = "join" }) { Text("Demanar l'entrada") } }; TextButton({ joining = null }) { Text("Cancel·lar") } } }
                else {
                    item { SectionCard("Unir-me a una casa") { Button({ scanning = true }, Modifier.fillMaxWidth()) { Text("Escanejar el QR") }; Field(code, { code = it }, "O enganxeu la invitació o el codi"); FilledTonalButton({ val i = Invite.parse(code); if (i == null) vm.say("El codi no és vàlid") else if (i.project.isBlank() && !p.firebaseReady) vm.say("Amb el codi curt cal importar abans google-services.json. Amb el QR no.") else begin(i) }, enabled = code.isNotBlank()) { Text("Continuar") } } }
                    item { SectionCard("Crear una casa") {
                        if (!p.firebaseReady) { Text("1. Importeu el fitxer google-services.json del vostre projecte."); Button({ file.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text("Importar la configuració") } }
                        else { Hint("Projecte: ${p.fbProject}"); if (uid == null) SignIn(ui) { tick++ } else Button({ dialog = "create" }) { Text("Crear la casa") }; TextButton({ file.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text("Canviar la configuració") } }
                    } }
                }
            }
        }
        if (uid != null) item { Hint("Sessió: ${email ?: uid}"); if (p.houseId.isBlank()) TextButton({ vm.run { sync.signOut(); uid = null; email = null } }) { Text("Tancar la sessió") } }
    }
    when (dialog) {
        "create" -> AskText("Nom de la casa", "Casa nostra", onDismiss = { dialog = "" }) { n -> newName = n; dialog = "createShare" }
        "leave" -> Confirm("Desvincular aquest mòbil?", (if (p.owner) "Deixarà de sincronitzar. Com que vau crear la casa, continuareu sent-ne membre i hi podreu tornar." else "Deixarà de sincronitzar i us donareu de baixa de la casa.") + " Les dades d'aquest mòbil es conserven, i no passaran a cap altra casa si no ho demaneu.", "Desvincular", { dialog = "" }) { vm.work { if (sync.disconnect()) vm.say("Mòbil desvinculat") else { SyncWorker.soon(ui.app); vm.say("Mòbil desvinculat. La baixa s'enviarà quan torni la connexió.") } } }
        "createShare" -> ShareChoice(p.dataHouse.isNotBlank(), { dialog = "" }) { share -> dialog = ""; vm.work { sync.createHouse(newName, myName, share); SyncWorker.periodic(ui.app); sync.syncNow().getOrThrow(); tick++ } }
        "join" -> ShareChoice(p.dataHouse.isNotBlank(), { dialog = "" }) { share -> dialog = ""; joining?.let { j -> vm.work { sync.join(j, myName, share); joining = null } } }
    }
}

@Composable private fun SignIn(ui: Ui, onDone: () -> Unit) {
    var mail by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; val ok = '@' in mail && pass.length >= 6
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Inicieu la sessió", fontWeight = FontWeight.SemiBold); Hint("Un compte per persona, al vostre propi projecte. Contrasenya de 6 caràcters o més."); Field(mail, { mail = it }, "Correu electrònic")
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Contrasenya") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ ui.vm.work { ui.app.sync.signIn(mail, pass, false); onDone() } }, enabled = ok) { Text("Entrar") }; OutlinedButton({ ui.vm.work { ui.app.sync.signIn(mail, pass, true); onDone() } }, enabled = ok) { Text("Crear un compte") } }
        TextButton({ ui.vm.work { ui.app.sync.resetPassword(mail); ui.vm.say("Us hem enviat un correu per canviar-la") } }, enabled = '@' in mail) { Text("He oblidat la contrasenya") }
    }
}

@Composable private fun QrScanner(onCancel: () -> Unit, onText: (String) -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val view = remember { PreviewView(ctx) }; val done by rememberUpdatedState(onText)
    var ok by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }
    LaunchedEffect(Unit) { if (!ok) ask.launch(Manifest.permission.CAMERA) }
    if (!ok) { Empty("Cal permís de càmera per escanejar el QR.", action = "Donar permís") { ask.launch(Manifest.permission.CAMERA) }; TextButton(onCancel) { Text("Tornar") }; return }
    DisposableEffect(owner) {
        val ex = Executors.newSingleThreadExecutor(); val main = ContextCompat.getMainExecutor(ctx); var provider: ProcessCameraProvider? = null; var sent = false; val f = ProcessCameraProvider.getInstance(ctx)
        f.addListener({
            val an = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            an.setAnalyzer(ex) { img ->
                val plane = img.planes[0]; val buf = plane.buffer; val data = ByteArray(buf.remaining()).also { buf.get(it) }; val w = plane.rowStride; val h = img.height
                if (data.size >= w * (h - 1) + img.width) {
                    val src = PlanarYUVLuminanceSource(data.copyOf(w * h), w, h, 0, 0, img.width, h, false)
                    val text = runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), mapOf(DecodeHintType.TRY_HARDER to true)).text }.getOrNull()
                    if (text != null) main.execute { if (!sent) { sent = true; done(text) } }
                }
                img.close()
            }
            runCatching { provider = f.get().also { it.unbindAll(); it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, Preview.Builder().build().also { p -> p.setSurfaceProvider(view.surfaceProvider) }, an) } }
        }, main)
        onDispose { provider?.unbindAll(); ex.shutdown() }
    }
    Box(Modifier.fillMaxSize()) { AndroidView({ view }, Modifier.fillMaxSize()); Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .55f)).navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("Enfoqueu el QR de l'altre mòbil", color = Color.White); TextButton(onCancel) { Text("Cancel·lar", color = Color.White) } } }
}

/** Abans de vincular, l'usuari decideix què passa amb les dades del mòbil. L'opció segura és la destacada quan són d'una altra casa. */
@Composable private fun ShareChoice(otherHouse: Boolean, onDismiss: () -> Unit, onPick: (Boolean) -> Unit) {
    val clean = "Començar sense aquestes dades"; val share = if (otherHouse) "Compartir-les igualment" else "Compartir les meves dades"
    AlertDialog(onDismiss, title = { Text(if (otherHouse) "Les dades són d'una altra casa" else "Què fem amb les dades d'aquest mòbil?") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (otherHouse) "Les despeses i llistes d'aquest mòbil són d'una casa anterior. Si les compartiu, tots els membres de la casa nova les veuran." else "Si les compartiu, tots els membres de la casa veuran les despeses i llistes que ja teniu aquí.")
        Hint("Si comenceu sense, es treuen d'aquest mòbil i queden en una còpia automàtica a Còpies i exportació.")
        if (otherHouse) { Button({ onPick(false) }, Modifier.fillMaxWidth()) { Text(clean) }; TextButton({ onPick(true) }, Modifier.fillMaxWidth()) { Text(share) } } else { Button({ onPick(true) }, Modifier.fillMaxWidth()) { Text(share) }; TextButton({ onPick(false) }, Modifier.fillMaxWidth()) { Text(clean) } }
    } }, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel·lar") } })
}
