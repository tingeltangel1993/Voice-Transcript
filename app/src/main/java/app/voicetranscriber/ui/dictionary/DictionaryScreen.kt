package app.voicetranscriber.ui.dictionary

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.data.DictionaryRepository
import app.voicetranscriber.data.db.DictionaryEntity
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.EmptyState
import app.voicetranscriber.ui.components.SectionCard
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DictionaryViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val entries = c.dictionary.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun save(e: DictionaryEntity) = viewModelScope.launch { c.dictionary.save(e) }
    fun delete(id: Long) = viewModelScope.launch { c.dictionary.delete(id) }
}

@Composable
fun DictionaryScreen(onBack: () -> Unit, vm: DictionaryViewModel = viewModel()) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<DictionaryEntity?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppTopBar("Persönliches Wörterbuch", onBack = onBack)
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(
                        "Namen, Firmen, Orte und Fachbegriffe werden nach der Erkennung vorsichtig korrigiert: nur ganze Wörter, " +
                            "nur bei sehr ähnlichem Klang und ähnlicher Schreibweise, nie bei häufigen deutschen Wörtern. " +
                            "Jede Korrektur wird angezeigt und der Originaltext bleibt abrufbar.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entries.isEmpty()) item {
                    EmptyState(Icons.Filled.MenuBook, "Noch keine Begriffe", "Füge z. B. „Meyer“ oder deinen Firmennamen hinzu.")
                }
                items(entries, key = { it.id }) { e ->
                    SectionCard(onClick = { editing = e }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.term, style = MaterialTheme.typography.titleMedium)
                                Text(e.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                val variants = e.variants.lines().filter { it.isNotBlank() }
                                if (variants.isNotEmpty()) Text("Ersetzt: " + variants.joinToString(", "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.delete(e.id) }) { Icon(Icons.Filled.Delete, "Löschen") }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { editing = DictionaryEntity(term = "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Begriff") },
        )
    }
    editing?.let { e -> EditDialog(e, onSave = { vm.save(it); editing = null }, onDismiss = { editing = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDialog(initial: DictionaryEntity, onSave: (DictionaryEntity) -> Unit, onDismiss: () -> Unit) {
    var term by remember { mutableStateOf(initial.term) }
    var variants by remember { mutableStateOf(initial.variants) }
    var category by remember { mutableStateOf(initial.category) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Begriff hinzufügen" else "Begriff bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(term, { term = it }, label = { Text("Begriff (korrekte Schreibweise)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(variants, { variants = it }, label = { Text("Falsch erkannte Varianten (optional, je Zeile eine)") },
                    minLines = 2, modifier = Modifier.fillMaxWidth())
                Text("Kategorie", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DictionaryRepository.CATEGORIES.forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = term.isNotBlank(), onClick = { onSave(initial.copy(term = term.trim(), variants = variants.trim(), category = category)) }) {
                Text("Speichern")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
