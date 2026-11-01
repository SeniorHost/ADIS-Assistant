package com.example.ui.screens

import android.speech.SpeechRecognizer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.commands.CommandRegistry
import com.example.ui.AdisViewModel
import com.example.util.WhatsAppAudioHelper

@Composable
fun CommandsScreen(viewModel: AdisViewModel, modifier: Modifier = Modifier) {
    val settings by viewModel.settings.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val ready = remember(permissions, refresh, settings.customApiKey) {
        buildSet {
            if (permissions.hasCamera) add("Cámara")
            if (permissions.hasAnswerCalls) add("Finalizar llamadas")
            if (android.content.Intent(android.provider.AlarmClock.ACTION_SET_ALARM).resolveActivity(context.packageManager) != null) add("Reloj compatible")
            if (android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")).resolveActivity(context.packageManager) != null) add("Mensajes compatible")
            if (permissions.hasContacts) add("Contactos")
            if (permissions.hasCallPhone) add("Teléfono")
            if (permissions.hasAccessibilityAccess) add("Accesibilidad")
            if (permissions.hasNotificationAccess) add("Acceso a notificaciones")
            if (viewModel.whatsAppController.isWhatsAppInstalled()) add("WhatsApp")
            if (WhatsAppAudioHelper.hasVoiceNotesAccess(context)) add("Carpeta de audios")
            val key = settings.customApiKey?.takeIf { it.isNotBlank() } ?: com.example.BuildConfig.GEMINI_API_KEY
            if (key.isNotBlank() && key != "MY_GEMINI_API_KEY") add("Clave Gemini")
            add("Aplicación instalada y visible")
        }
    }
    var category by rememberSaveable { mutableStateOf("Todos") }
    Column(modifier.padding(horizontal = 16.dp)) {
        Text("Comandos", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
        Text("El estado indica los requisitos detectados. Vosk reconoce activación y órdenes sin red tras descargar el modelo. Las apps externas pueden requerir conexión o confirmación.", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("Todos") + CommandRegistry.categories).forEach { name ->
                FilterChip(selected = category == name, onClick = { category = name }, label = { Text(name) })
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(CommandRegistry.commands.filter { category == "Todos" || it.category == category }, key = { it.id }) { command ->
                val example = command.variants.first().replace("{contacto}", "Patrick").replace("{texto}", "Llego en diez minutos")
                    .replace("{hora}", "ocho").replace("{minutos}", "cinco").replace("{tema}", "mi viaje").replace("{aplicación}", "Calculadora")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(command.name, style = MaterialTheme.typography.titleMedium)
                        Text("${command.category} · ${CommandRegistry.status(command, ready)}", style = MaterialTheme.typography.labelMedium)
                        Text(command.description)
                        Text("Ejemplo: «$example»")
                        Text(if (command.implemented) "Variantes reconocidas:" else "Ejemplos previstos; todavía no ejecutables:", style = MaterialTheme.typography.labelLarge)
                        Text(command.variants.joinToString("\n"))
                        Text("Sin Internet: ${if (command.offline) "Sí" else "No / depende del proveedor"}")
                        Text("Permisos y requisitos: ${command.requirements.joinToString().ifEmpty { "Ningún permiso adicional" }}")
                    }
                }
            }
        }
    }
}
