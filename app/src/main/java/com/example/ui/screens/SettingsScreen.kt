package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.AdisViewModel
import com.example.util.WakeCalibration
import com.example.service.WakeWordForegroundService
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceBorder
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    viewModel: AdisViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()
    val uriHandler = LocalUriHandler.current
    var apiKeyInput by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var isKeyVisible by remember { mutableStateOf(false) }
    var keySavedNotice by remember { mutableStateOf(false) }
    val calibrationContext = LocalContext.current
    val heardEntries by WakeWordForegroundService.recentHeardEntries.collectAsState()
    var calibrationRefresh by remember { mutableIntStateOf(0) }
    var calibrationMessage by remember { mutableStateOf("Di 'Oye ADIS' y confirma lo que Vosk escribió.") }
    val calibrationCount = remember(calibrationRefresh) { WakeCalibration.sampleCount(calibrationContext) }
    val latestHeard = heardEntries.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "AJUSTES Y CONFIGURACIÓN",
            color = NeonCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )

        // Tarjeta Cerebro Gemini API Key
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("api_key_settings_card"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Gemini · Información en internet",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Conecta tu propia API de Gemini para hacer preguntas, investigar temas y consultar información actualizada en internet. Los comandos del teléfono se procesan localmente y no necesitan esta clave. La cuota gratuita tiene límites y algunas búsquedas pueden tener costo.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                TextButton(onClick = { uriHandler.openUri("https://aistudio.google.com/api-keys") }) {
                    Text("Crear mi API gratuita en Google AI Studio", color = NeonCyan)
                }
                Text(
                    "Cada persona usa su propia cuota. Tu clave se envía a Google al consultar; no la compartas. Los comandos locales siguen funcionando sin ella.",
                    color = TextSecondary, fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = {
                        apiKeyInput = it
                        keySavedNotice = false
                    },
                    label = { Text("Tu clave personal de Gemini") },
                    placeholder = { Text("AIzaSy...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_key_input"),
                    visualTransformation = if (isKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isKeyVisible = !isKeyVisible }) {
                            Icon(
                                imageVector = if (isKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Mostrar clave",
                                tint = TextMuted
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = DarkSurfaceBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = NeonCyan,
                        unfocusedLabelColor = TextMuted
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (keySavedNotice) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = StatusGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Guardado", color = StatusGreen, fontSize = 12.sp)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            viewModel.updateCustomApiKey(apiKeyInput.trim())
                            keySavedNotice = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("save_api_key_button")
                    ) {
                        Text("Guardar mi clave", color = Color(0xFF03141F), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Selector de Sensibilidad
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Sensibilidad de 'Oye Adis'",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                val sensitivities = listOf("STRICT", "NORMAL", "BROAD")
                val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("adis_voice_prefs", android.content.Context.MODE_PRIVATE)
                var current by remember { mutableStateOf(prefs.getString("sensitivity", "NORMAL") ?: "NORMAL") }

                sensitivities.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                current = s
                                prefs.edit().putString("sensitivity", s).apply()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (s == current),
                            onClick = null,
                            colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = NeonCyan)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(s.lowercase().replaceFirstChar { it.uppercase() }, color = TextPrimary)
                    }
                }
            }
        }
        
        // Calibración explícita: el usuario etiqueta transcripciones, no se graba audio.
        Card(
            modifier = Modifier.fillMaxWidth().testTag("wake_calibration_card"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Calibrar 'Oye ADIS'", color = TextPrimary, fontWeight = FontWeight.Bold)
                Text("Muestras confirmadas: $calibrationCount / 20. Di la frase con distintas velocidades y distancias. El micrófono debe estar escuchando.", color = TextSecondary, fontSize = 12.sp)
                Text("Última transcripción: ${latestHeard?.text ?: "Sin resultados recientes"}", color = NeonCyan, fontSize = 13.sp)
                Text(calibrationMessage, color = TextSecondary, fontSize = 12.sp)
                val recent = latestHeard != null && System.currentTimeMillis() - latestHeard.timeMillis < 60000L
                val samplePrefs = calibrationContext.getSharedPreferences("adis_wake_calibration_ui", android.content.Context.MODE_PRIVATE)
                val unused = latestHeard != null && latestHeard.timeMillis != samplePrefs.getLong("last_labeled", -1L)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = recent && unused, onClick = {
                        val entry = latestHeard
                        if (entry != null && WakeCalibration.record(calibrationContext, entry.text, true)) {
                            samplePrefs.edit().putLong("last_labeled", entry.timeMillis).apply()
                            calibrationMessage = "Muestra guardada. Repite 'Oye ADIS'."
                            calibrationRefresh++
                        } else calibrationMessage = "No se pudo guardar: debe comenzar por 'oye' o 'hey' y contener 2-3 palabras."
                    }) { Text("Sí, dije ADIS", fontSize = 11.sp) }
                    Button(enabled = recent && unused, onClick = {
                        val entry = latestHeard
                        if (entry != null && WakeCalibration.record(calibrationContext, entry.text, false)) {
                            samplePrefs.edit().putLong("last_labeled", entry.timeMillis).apply()
                            calibrationMessage = "Marcado como falsa activación."
                            calibrationRefresh++
                        } else calibrationMessage = "Transcripción no apta para calibración."
                    }) { Text("No era ADIS", fontSize = 11.sp) }
                }
                Text("Las variantes requieren al menos dos confirmaciones y ninguna marca negativa. Solo se guarda texto localmente; no se entrena un modelo de voz.", color = TextMuted, fontSize = 11.sp)
                Button(onClick = {
                    WakeCalibration.clear(calibrationContext)
                    samplePrefs.edit().clear().apply()
                    calibrationRefresh++
                    calibrationMessage = "Calibración borrada."
                }) { Text("Borrar calibración") }
            }
        }

        // Información de Integración
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Security, contentDescription = null, tint = ElectricPurple, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Privacidad y Procesamiento",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "• El reconocimiento de voz y síntesis de voz se ejecutan nativamente en el teléfono mediante SpeechRecognizer y TextToSpeech de Android.\n" +
                            "• Las acciones sobre WhatsApp (mensajes, llamadas, respuestas) se operan localmente en tu propio dispositivo mediante Accesibilidad y Notificaciones.\n" +
                            "• Los mensajes y logs se guardan de forma segura en tu base de datos Room local.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // Guía de Comandos Soportados
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Comandos de voz sugeridos",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                val examples = listOf(
                    "\"Oye Adis, manda un mensaje a Juan y dile que llego tarde\"",
                    "\"Oye Adis, llama a Mamá por WhatsApp\"",
                    "\"Oye Adis, haz una videollamada a Carlos\"",
                    "\"Oye Adis, lee mis mensajes recientes\"",
                    "\"Oye Adis, responde a Sofía que ya voy en camino\"",
                    "\"Oye Adis, ¿qué tiempo hace hoy?\""
                )

                examples.forEach { ex ->
                    Text(
                        text = "• $ex",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }

        // Info de versión
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Adis Asistente Personal v1.1 • Android Nativo",
                color = TextMuted,
                fontSize = 12.sp
            )
        }
    }
}
