package cat.tiquetsdecasa

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cat.tiquetsdecasa.ui.Root

class MainActivity : ComponentActivity() {
    /** Fitxer rebut des d'una altra aplicació amb "Compartir". */
    private var shared by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) shared = uriOf(intent)
        setContent { Root(shared) { shared = null } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared = uriOf(intent) }

    @Suppress("DEPRECATION")
    private fun uriOf(i: Intent?): Uri? = if (i?.action != Intent.ACTION_SEND) null
        else (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.takeIf { it.scheme == "content" }
}
