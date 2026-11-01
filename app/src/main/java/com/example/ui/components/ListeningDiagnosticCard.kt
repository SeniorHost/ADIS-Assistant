package com.example.ui.components

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.WakeWordForegroundService
import com.example.ui.AdisViewModel
import com.example.ui.PermissionStatus
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceBorder
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusYellow
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoskModelManager
import com.example.voice.VoskModelManager.ModelType
import com.example.voice.VoskModelStatus

@Composable
fun ListeningDiagnosticCard(
    viewModel: AdisViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    val status by viewModel.voskModelStatus.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val downloadingType by viewModel.downloadingType.collectAsStateWithLifecycle()
    val installed by viewModel.installedTypes.collectAsStateWithLifecycle()
    val selected by viewModel.selectedType.collectAsStateWithLifecycle()
    val incompatible by viewModel.incompatibleTypes.collectAsStateWithLifecycle()

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    val partials = remember(status, downloadingType, installed) {
        ModelType.values().associateWith { VoskModelManager.partialBytes(context, it) }
    }
    val pausedType = ModelType.values().firstOrNull { it !in installed && (partials[it] ?: 0L) > 0L }

    val s = status
    val (statusText, statusColor) = when {
        !permissions.hasMic -> Pair("Sin permiso de micrófono", StatusRed)
        s is VoskModelStatus.Error -> Pair("No se pudo descargar el modelo", StatusRed)
        s is VoskModelStatus.Retrying -> Pair("Reintentando la descarga...", StatusYellow)
        s is VoskModelStatus.Downloading -> Pair("Descargando el modelo: ${s.progressPercent}%", StatusYellow)
        s is VoskModelStatus.Extracting -> Pair("Extrayendo el modelo: ${s.progressPercent}%", StatusYellow)
        s is VoskModelStatus.Verifying -> Pair("Verificando el modelo...", StatusYellow)
        s is VoskModelStatus.Paused -> Pair("Descarga pausada, toca Continuar", StatusYellow)
        s is VoskModelStatus.NotDownloaded -> Pair("Falta descargar el modelo de voz", StatusYellow)
        !permissions.isWakeWordServiceRunning -> Pair("Servicio detenido", StatusRed)
        !permissions.isBatteryOptimizationsIgnored -> Pair("Android podría limitar a Adis", StatusYellow)
        else -> Pair("Todo listo, te estoy escuchando", StatusGreen)
    }

    val primaryAction: Pair<String, () -> Unit>? = when {
        !permissions.hasMic -> "Conceder" to { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        s is VoskModelStatus.Downloading || s is VoskModelStatus.Retrying ->
            "Cancelar" to { viewModel.cancelVoskDownload() }
        s is VoskModelStatus.Error -> "Reintentar" to { viewModel.downloadVoskModel(ModelType.SMALL) }
        s is VoskModelStatus.Paused -> "Continuar" to { viewModel.resumeVoskDownload(pausedType ?: ModelType.SMALL) }
        s is VoskModelStatus.NotDownloaded -> "Descargar" to { viewModel.downloadVoskModel(ModelType.SMALL) }
        else -> null
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("listening_diag"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = statusText,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
            }

            when (s) {
                is VoskModelStatus.Downloading -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { s.progressPercent.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = NeonCyan,
                        trackColor = DarkSurfaceBorder
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${mbOf(s.downloadedBytes)} de ${mbOf(s.totalBytes)} MB · ${s.speed} · ${s.eta}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                is VoskModelStatus.Extracting -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { s.progressPercent.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = ElectricPurple,
                        trackColor = DarkSurfaceBorder
                    )
                }
                is VoskModelStatus.Retrying -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = StatusYellow,
                        trackColor = DarkSurfaceBorder
                    )
                }
                else -> {}
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (primaryAction != null) {
                    Button(
                        onClick = primaryAction.second,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(primaryAction.first, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("btn_toggle_diagnostic_details")
                ) {
                    Text(
                        text = if (expanded) "Ocultar" else "Ver detalles",
                        color = NeonCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200))
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    LiveDiagnosticSection(
                        viewModel = viewModel,
                        installed = installed,
                        selected = selected
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    ModelsSection(
                        viewModel = viewModel,
                        status = status,
                        downloadingType = downloadingType,
                        installed = installed,
                        selected = selected,
                        incompatible = incompatible,
                        partials = partials
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    RequirementsSection(
                        viewModel = viewModel,
                        permissions = permissions,
                        onGrantMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Nivel del micrófono", color = TextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    MicMeter(viewModel)
                }
            }
        }
    }
}

@Composable
private fun LiveDiagnosticSection(
    viewModel: AdisViewModel,
    installed: Set<ModelType>,
    selected: ModelType?
) {
    val context = LocalContext.current
    val isRunning by WakeWordForegroundService.isServiceRunning.collectAsStateWithLifecycle()
    val listeningState by WakeWordForegroundService.listeningState.collectAsStateWithLifecycle()
    val loadedModelLabel by WakeWordForegroundService.loadedModelLabel.collectAsStateWithLifecycle()
    val isCapturingAudio by WakeWordForegroundService.isCapturingAudio.collectAsStateWithLifecycle()
    val lastHeardText by WakeWordForegroundService.lastHeardText.collectAsStateWithLifecycle()
    val lastErrorCode by WakeWordForegroundService.lastErrorCode.collectAsStateWithLifecycle()
    val wakeDetectionCount by WakeWordForegroundService.wakeDetectionCount.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Diagnóstico en vivo", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(2.dp))

        DiagnosticRow("Servicio", if (isRunning) "Activo" else "Detenido")
        DiagnosticRow("Estado", listeningState)
        DiagnosticRow("Modelo cargado", loadedModelLabel)
        DiagnosticRow("Captura de audio", if (isCapturingAudio) "Sí" else "No")
        DiagnosticRow(
            "Último texto oído",
            if (lastHeardText.isBlank() || lastHeardText == "Ninguno") "(nada todavía)" else lastHeardText
        )
        DiagnosticRow(
            "Último error",
            if (lastErrorCode.isBlank() || lastErrorCode == "Ninguno") "ninguno" else lastErrorCode
        )
        DiagnosticRow("Activaciones", wakeDetectionCount.toString())

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val handler = Handler(Looper.getMainLooper())
                    WakeWordForegroundService.stopService(context)
                    handler.postDelayed({ WakeWordForegroundService.startService(context) }, 300)
                    handler.postDelayed({ viewModel.checkPermissions() }, 900)
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Reiniciar servicio", color = TextPrimary, fontSize = 12.sp)
            }

            if (selected == ModelType.HIGH && ModelType.SMALL in installed) {
                Button(
                    onClick = { viewModel.selectVoskModel(ModelType.SMALL) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("Volver al modelo pequeño", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        Spacer(modifier = Modifier.width(8.dp))
        Text(value, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ModelsSection(
    viewModel: AdisViewModel,
    status: VoskModelStatus,
    downloadingType: ModelType?,
    installed: Set<ModelType>,
    selected: ModelType?,
    incompatible: Set<ModelType>,
    partials: Map<ModelType, Long>
) {
    val context = LocalContext.current
    var showHighDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ModelType?>(null) }
    val ramGb = remember { totalRamGb(context) }
    val ramText = "Tu teléfono tiene ${"%.1f".format(ramGb)} GB de RAM: " + when {
        ramGb < 4.0 -> "no recomendado para este modelo."
        ramGb < 6.0 -> "puede ir justo."
        else -> "debería funcionar, pero no está garantizado."
    }

    if (showHighDialog) {
        val onWifi = remember { isOnWifi(context) }
        AlertDialog(
            onDismissRequest = { showHighDialog = false },
            title = { Text("Modelo de alta precisión") },
            text = {
                Text(
                    "Pesa unos 1,4 GB y necesita unos 3,5 GB libres mientras se instala. " +
                        "Entiende mejor, pero es pesado: puede ir lento, gastar más batería o cerrar la app en teléfonos modestos. " +
                        if (onWifi) "Estás con Wi-Fi."
                        else "No estás con Wi-Fi: descargarlo con datos móviles gastará 1,4 GB de tu plan."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showHighDialog = false
                    viewModel.downloadVoskModel(ModelType.HIGH, allowMobileData = !onWifi)
                }) { Text(if (onWifi) "Descargar" else "Descargar con datos móviles") }
            },
            dismissButton = { TextButton(onClick = { showHighDialog = false }) { Text("Cancelar") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar modelo") },
            text = {
                Text(
                    "Se borrará el modelo ${if (target == ModelType.SMALL) "pequeño" else "de alta precisión"} " +
                        "del teléfono. Podrás descargarlo de nuevo."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteVoskModel(target)
                    deleteTarget = null
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") } }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Modelos de voz", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)

        if (status is VoskModelStatus.Error && downloadingType == null) {
            Text("⚠ ${status.message}", color = StatusRed, fontSize = 12.sp)
        }

        ModelCard(
            type = ModelType.SMALL,
            title = "Pequeño",
            badge = "Recomendado",
            badgeColor = StatusGreen,
            description = "45 MB · rápido · gasta menos batería · usa unos 300 MB de RAM.",
            extraNote = null,
            status = status,
            downloadingType = downloadingType,
            isInstalled = ModelType.SMALL in installed,
            isSelected = selected == ModelType.SMALL,
            isIncompatible = ModelType.SMALL in incompatible,
            partialBytes = partials[ModelType.SMALL] ?: 0L,
            onDownload = { viewModel.downloadVoskModel(ModelType.SMALL) },
            onResume = { viewModel.resumeVoskDownload(ModelType.SMALL) },
            onCancel = { viewModel.cancelVoskDownload() },
            onRepair = { viewModel.repairVoskModel(ModelType.SMALL) },
            onUse = { viewModel.selectVoskModel(ModelType.SMALL) },
            onDelete = { deleteTarget = ModelType.SMALL },
            onDiscard = { viewModel.deleteVoskModel(ModelType.SMALL) },
            onRetryCompatibility = { viewModel.setModelIncompatible(ModelType.SMALL, false) }
        )

        ModelCard(
            type = ModelType.HIGH,
            title = "Alta precisión",
            badge = "Experimental",
            badgeColor = StatusYellow,
            description = "1,4 GB · entiende mejor, pero es pesado: necesita mucha RAM, puede ir lento o cerrar la app " +
                "en teléfonos modestos · requiere Wi-Fi · necesitas unos 3,5 GB libres.",
            extraNote = ramText,
            status = status,
            downloadingType = downloadingType,
            isInstalled = ModelType.HIGH in installed,
            isSelected = selected == ModelType.HIGH,
            isIncompatible = ModelType.HIGH in incompatible,
            partialBytes = partials[ModelType.HIGH] ?: 0L,
            onDownload = { showHighDialog = true },
            onResume = { viewModel.resumeVoskDownload(ModelType.HIGH) },
            onCancel = { viewModel.cancelVoskDownload() },
            onRepair = { viewModel.repairVoskModel(ModelType.HIGH) },
            onUse = { viewModel.selectVoskModel(ModelType.HIGH) },
            onDelete = { deleteTarget = ModelType.HIGH },
            onDiscard = { viewModel.deleteVoskModel(ModelType.HIGH) },
            onRetryCompatibility = { viewModel.setModelIncompatible(ModelType.HIGH, false) }
        )

        Text(
            "Mantén la app abierta mientras descarga. Si se corta, toca Continuar y sigue donde quedó.",
            color = TextSecondary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun ModelCard(
    type: ModelType,
    title: String,
    badge: String,
    badgeColor: Color,
    description: String,
    extraNote: String?,
    status: VoskModelStatus,
    downloadingType: ModelType?,
    isInstalled: Boolean,
    isSelected: Boolean,
    isIncompatible: Boolean,
    partialBytes: Long,
    onDownload: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRepair: () -> Unit,
    onUse: () -> Unit,
    onDelete: () -> Unit,
    onDiscard: () -> Unit,
    onRetryCompatibility: () -> Unit
) {
    val active = downloadingType == type
    val otherBusy = downloadingType != null && downloadingType != type

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(badge, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(description, color = TextSecondary, fontSize = 12.sp)
        if (extraNote != null) {
            Text(extraNote, color = StatusYellow, fontSize = 12.sp)
        }
        if (isIncompatible) {
            Text("No funcionó en este teléfono.", color = StatusRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onRetryCompatibility, contentPadding = PaddingValues(0.dp)) {
                Text("Probar de nuevo", color = NeonCyan, fontSize = 12.sp)
            }
        }

        when {
            active -> {
                when (status) {
                    is VoskModelStatus.Downloading -> {
                        LinearProgressIndicator(
                            progress = { status.progressPercent.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = NeonCyan,
                            trackColor = DarkSurfaceBorder
                        )
                        Text(
                            "${mbOf(status.downloadedBytes)} de ${mbOf(status.totalBytes)} MB · ${status.speed} · ${status.eta}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    is VoskModelStatus.Retrying -> {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = StatusYellow,
                            trackColor = DarkSurfaceBorder
                        )
                        Text("Reintentando (${status.attempt}/${status.maxAttempts})...", color = StatusYellow, fontSize = 12.sp)
                    }
                    is VoskModelStatus.Extracting -> {
                        LinearProgressIndicator(
                            progress = { status.progressPercent.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = ElectricPurple,
                            trackColor = DarkSurfaceBorder
                        )
                        Text("Extrayendo… ${status.progressPercent}%", color = TextSecondary, fontSize = 12.sp)
                    }
                    is VoskModelStatus.Verifying -> {
                        Text("Verificando el modelo…", color = TextSecondary, fontSize = 12.sp)
                    }
                    else -> {
                        Text("Preparando la descarga…", color = TextSecondary, fontSize = 12.sp)
                    }
                }
                if (status is VoskModelStatus.Downloading || status is VoskModelStatus.Retrying || status !is VoskModelStatus.Extracting && status !is VoskModelStatus.Verifying) {
                    ActionButton("Cancelar", onCancel)
                }
            }
            isInstalled -> {
                Text(
                    if (isSelected) "Instalado · En uso" else "Instalado",
                    color = StatusGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!isSelected) {
                    ActionButton("Usar este modelo", onUse, primary = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Reparar", onRepair, enabled = !otherBusy)
                    ActionButton("Eliminar", onDelete)
                }
            }
            partialBytes > 0L -> {
                Text(
                    "Descarga pausada (${mbOf(partialBytes)} MB de ${type.sizeMb} MB)",
                    color = StatusYellow,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Continuar", onResume, primary = true, enabled = !otherBusy)
                    ActionButton("Descartar", onDiscard)
                }
                if (otherBusy) {
                    Text("Espera a que termine la otra descarga.", color = TextSecondary, fontSize = 11.sp)
                }
            }
            else -> {
                ActionButton("Descargar (${sizeLabel(type.sizeMb)})", onDownload, primary = true, enabled = !otherBusy)
                if (otherBusy) {
                    Text("Espera a que termine la otra descarga.", color = TextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    enabled: Boolean = true
) {
    if (primary) {
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) { Text(label, color = TextPrimary, fontSize = 12.sp) }
    }
}

@Composable
private fun RequirementsSection(
    viewModel: AdisViewModel,
    permissions: PermissionStatus,
    onGrantMic: () -> Unit
) {
    val context = LocalContext.current
    val overlayDiagnostic by com.example.ui.overlay.OrbOverlayManager.diagnostic.collectAsState()
    val offlineDiagnostic by WakeWordForegroundService.listeningState.collectAsState()
    val offlineError by WakeWordForegroundService.lastErrorCode.collectAsState()
    val ttsDiagnostic by viewModel.voiceManager.ttsDiagnostic.collectAsState()
    val actionPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.checkPermissions() }
    val phoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Diagnóstico real: $offlineDiagnostic", color = TextSecondary, fontSize = 12.sp)
        Text(overlayDiagnostic, color = TextSecondary, fontSize = 12.sp)
        Text(ttsDiagnostic, color = TextSecondary, fontSize = 12.sp)
        if (offlineError != "Ninguno") Text(offlineError, color = StatusRed, fontSize = 12.sp)
        Text("Si Android detuvo ADIS, abre esta pantalla y pulsa Iniciar. Vosk necesita un modelo descargado, permiso de micrófono y servicio activo; el orbe necesita Mostrar sobre otras apps y pantalla desbloqueada.", color = TextSecondary, fontSize = 12.sp)
        CheckRow("Cámara para linterna", permissions.hasCamera, if (permissions.hasCamera) null else "Conceder permiso") {
            actionPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            CheckRow("Finalizar llamadas (sujeto a Android)", permissions.hasAnswerCalls, if (permissions.hasAnswerCalls) null else "Conceder permiso") {
                actionPermissionLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS)
            }
        }
        Text("Requisitos", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)

        CheckRow("Micrófono", permissions.hasMic, if (permissions.hasMic) null else "Conceder permiso", onGrantMic)

        CheckRow(
            "Teléfono (llamadas normales)",
            permissions.hasCallPhone,
            if (permissions.hasCallPhone) null else "Conceder permiso"
        ) {
            phoneLauncher.launch(Manifest.permission.CALL_PHONE)
        }

        CheckRow(
            "Servicio de escucha",
            permissions.isWakeWordServiceRunning,
            if (permissions.isWakeWordServiceRunning) "Reiniciar" else "Iniciar"
        ) {
            val handler = Handler(Looper.getMainLooper())
            if (permissions.isWakeWordServiceRunning) {
                WakeWordForegroundService.stopService(context)
                handler.postDelayed({ WakeWordForegroundService.startService(context) }, 300)
            } else {
                WakeWordForegroundService.startService(context)
            }
            handler.postDelayed({ viewModel.checkPermissions() }, 900)
        }

        CheckRow(
            "Notificaciones permitidas",
            permissions.hasNotifications,
            if (permissions.hasNotifications) null else "Abrir ajustes"
        ) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }

        CheckRow(
            "Sin límites de batería",
            permissions.isBatteryOptimizationsIgnored,
            if (permissions.isBatteryOptimizationsIgnored) null else "Permitir"
        ) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            }
        }
        if (!permissions.isBatteryOptimizationsIgnored) {
            Text("Pasos orientativos en tu teléfono: ${batterySteps()}", color = TextSecondary, fontSize = 11.sp)
        }

        CheckRow("Acceso a notificaciones (WhatsApp)", permissions.hasNotificationAccess, null)
        CheckRow("Accesibilidad", permissions.hasAccessibilityAccess, null)
        CheckRow("Orbe sobre otras apps", permissions.hasOverlayPermission, null)
    }
}

@Composable
private fun CheckRow(
    label: String,
    ok: Boolean,
    actionLabel: String?,
    onAction: () -> Unit = {}
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (ok) "✔" else "✖",
            color = if (ok) StatusGreen else StatusRed,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(22.dp)
        )
        Text(label, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (actionLabel != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text(actionLabel, color = NeonCyan, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun MicMeter(viewModel: AdisViewModel) {
    val levelState = viewModel.audioLevel.collectAsStateWithLifecycle()
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
    ) {
        drawRect(DarkSurfaceBorder)
        drawRect(
            color = NeonCyan,
            size = Size(size.width * levelState.value.coerceIn(0f, 1f), size.height)
        )
    }
}

private fun mbOf(bytes: Long): Long = bytes / (1024L * 1024L)

private fun sizeLabel(mb: Long): String =
    if (mb >= 1000L) "${"%.1f".format(mb / 1000.0)} GB" else "$mb MB"

private fun totalRamGb(context: Context): Double {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    return info.totalMem / (1024.0 * 1024.0 * 1024.0)
}

private fun isOnWifi(context: Context): Boolean {
    return try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    } catch (_: Exception) {
        false
    }
}

private fun batterySteps(): String {
    val m = Build.MANUFACTURER.lowercase()
    return when {
        "xiaomi" in m || "redmi" in m || "poco" in m ->
            "Ajustes > Aplicaciones > Adis > Ahorro de batería > Sin restricciones. Activa también \"Inicio automático\"."
        "samsung" in m ->
            "Ajustes > Batería > Límites de uso en segundo plano: quita a Adis de las apps en suspensión. En Info de la app > Batería elige \"Sin restricciones\"."
        "huawei" in m || "honor" in m ->
            "Ajustes > Batería > Inicio de aplicaciones > Adis > Administrar manualmente y activa las 3 opciones."
        "oppo" in m || "realme" in m || "oneplus" in m ->
            "Ajustes > Batería > Adis > Permitir actividad en segundo plano. Activa también \"Inicio automático\"."
        "vivo" in m ->
            "Ajustes > Batería > Consumo en segundo plano > Adis > Permitir."
        "motorola" in m ->
            "Ajustes > Batería > Uso de batería de la app > Adis > Sin restricciones."
        else ->
            "Ajustes > Aplicaciones > Adis > Batería > Sin restricciones."
    }
}
