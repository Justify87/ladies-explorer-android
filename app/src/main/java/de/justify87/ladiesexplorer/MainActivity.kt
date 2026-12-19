package de.justify87.ladiesexplorer

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import de.justify87.ladiesexplorer.ui.LadiesApp
import de.justify87.ladiesexplorer.ui.LadiesTheme
import de.justify87.ladiesexplorer.ui.DiscoverViewModel
import de.justify87.ladiesexplorer.ui.ProfileViewModel
import de.justify87.ladiesexplorer.ui.SavedViewModel
import de.justify87.ladiesexplorer.ui.SearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val discoverVm: DiscoverViewModel by viewModels()
    private val searchVm: SearchViewModel by viewModels { shared { SearchViewModel(discoverVm.controller) } }
    private val savedVm: SavedViewModel by viewModels { shared { SavedViewModel(discoverVm.controller) } }
    private val profileVm: ProfileViewModel by viewModels { shared { ProfileViewModel(discoverVm.controller) } }

    @Suppress("UNCHECKED_CAST")
    private fun <VM : ViewModel> shared(make: () -> VM) = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T = make() as T
    }
    private val homeRepository by lazy { (application as LadiesApplication).homeRepository }

    private val saveDiagnostics = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val snapshot = homeRepository.prepareDiagnosticSnapshot()
                        try {
                            val output = contentResolver.openOutputStream(uri, "wt")
                                ?: error("Die Zieldatei konnte nicht geöffnet werden.")
                            snapshot.inputStream().use { input ->
                                output.use { destination -> input.copyTo(destination) }
                            }
                        } finally {
                            snapshot.delete()
                        }
                    }
                }
                toast(result.fold(
                    onSuccess = { "Debug-Protokoll gespeichert." },
                    onFailure = { "Export fehlgeschlagen: ${it.message}" },
                ))
                homeRepository.refresh()
            }
        }
    }

    private val saveHar = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val snapshot = homeRepository.prepareHarSnapshot()
                        try {
                            val output = contentResolver.openOutputStream(uri, "wt")
                                ?: error("Die Zieldatei konnte nicht geöffnet werden.")
                            snapshot.inputStream().use { input ->
                                output.use { destination -> input.copyTo(destination) }
                            }
                        } finally {
                            snapshot.delete()
                        }
                    }
                }
                toast(result.fold(
                    onSuccess = { "HAR gespeichert." },
                    onFailure = { "HAR-Export fehlgeschlagen: ${it.message}" },
                ))
                homeRepository.refresh()
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun shareSnapshot(
        title: String,
        mime: String,
        create: suspend () -> java.io.File,
    ) {
        lifecycleScope.launch {
            val snapshot = runCatching { create() }
                .getOrElse { failure ->
                    toast("Export fehlgeschlagen: ${failure.message}")
                    homeRepository.refresh()
                    return@launch
                }
            try {
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", snapshot)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(contentResolver, title, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, title).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
                // Keep snapshot in the bounded temporary directory while a receiver reads it.
            } catch (failure: Exception) {
                snapshot.delete()
                toast("Teilen fehlgeschlagen: ${failure.message}")
            }
            homeRepository.refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Die Bereichs-ViewModels melden sich beim gemeinsamen Controller an und müssen vor der ersten Aktion existieren.
        listOf<Any>(discoverVm, searchVm, savedVm, profileVm)
        setContent {
            LadiesTheme {
                LadiesApp(
                    discoverVm = discoverVm, searchVm = searchVm,
                    savedVm = savedVm, profileVm = profileVm,
                    homeRepository = homeRepository,
                    onSaveDiagnostics = {
                        saveDiagnostics.launch("ladies-debug-${System.currentTimeMillis()}.txt")
                    },
                    onShareDiagnostics = {
                        shareSnapshot("Debug-Protokoll teilen", "text/plain", homeRepository::prepareDiagnosticSnapshot)
                    },
                    onSaveHar = {
                        saveHar.launch("ladies-http-${System.currentTimeMillis()}.har")
                    },
                    onShareHar = {
                        shareSnapshot("HAR teilen", "application/json", homeRepository::prepareHarSnapshot)
                    },
                )
            }
        }
    }
}
