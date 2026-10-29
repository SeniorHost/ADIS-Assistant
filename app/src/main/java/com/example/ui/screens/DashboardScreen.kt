package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import com.example.MainActivity
import com.example.util.WhatsAppAudioHelper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ActionLog
import com.example.service.AdisAccessibilityService
import com.example.service.AdisNotificationListenerService
import com.example.ui.AdisViewModel
import com.example.ui.components.ListeningDiagnosticCard
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceBorder
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusYellow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoskModelStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: AdisViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val recentLogs by viewModel.recentActionLogs.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val contactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    LaunchedEffect(Unit) {
        viewModel.requestContactsPermissionEvent.collect {
            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hero_banner", contentType = "hero") {
            HeroBannerSection(viewModel = viewModel)
        }

        item(key = "confirm_card", contentType = "switch_card") {
            ConfirmBeforeSendSection(viewModel = viewModel)
        }

        item(key = "cerebro_card", contentType = "cerebro") {
            CerebroAdisCard()
        }

        item(key = "req_header", contentType = "header") {
            SectionHeader(title = "REQUISITOS DEL SISTEMA")
        }

        item(key = "mic_req", contentType = "req_card") {
            MicRequirementCard(viewModel = viewModel)
        }

        item(key = "notif_req", contentType = "req_card") {
            NotificationRequirementCard(viewModel = viewModel)
        }

        item(key = "contacts_req", contentType = "req_card") {
            ContactsRequirementCard(viewModel = viewModel)
        }

        item(key = "phone_req", contentType = "req_card") {
            PhoneRequirementCard(viewModel = viewModel)
        }

        item(key = "listening_diag", contentType = "diag") {
            ListeningDiagnosticCard(viewModel = viewModel)
        }

        item(key = "notif_access_req", contentType = "req_card") {
            NotificationAccessCard(context = context)
        }

        item(key = "overlay_req", contentType = "req_card") {
            OverlayPermissionCard(context = context, viewModel = viewModel)
        }

        item(key = "accessibility_req", contentType = "req_card") {
            AccessibilityCard(context = context)
        }

        item(key = "messages_audios_perm", contentType = "req_card") {
            MessagesAndAudiosPermissionsCard(context = context)
        }

        item(key = "guide_card", contentType = "guide") {
            RestrictedSettingsGuideSection(context = context)
        }

        item(key = "crash_card", contentType = "crash") {
            CrashLogSection(viewModel = viewModel)
        }

        item(key = "logs_header", contentType = "header") {
            LogsHeaderSection(viewModel = viewModel)
        }

        if (recentLogs.isEmpty()) {
            item(key = "empty_logs", contentType = "empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
                ) {
                    Text(
                        text = "Aún no se han realizado acciones. Activa la escucha continua y di \"Oye Adis\".",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(recentLogs, key = { it.id }) { log ->
                ActionLogItem(log = log)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = NeonCyan,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
private fun HeroBannerSection(viewModel: AdisViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.toggleWakeWordService(context)
        else Toast.makeText(context, "Concede el permiso de micrófono", Toast.LENGTH_SHORT).show()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hero_banner"),
        colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Adis Asistente",
                        color = TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Control total por voz en español (es-CL)",
                        color = NeonCyan,
                        fontSize = 13.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ElectricPurple.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Hearing,
                        contentDescription = "Adis icono",
                        tint = NeonCyan,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val isActive = permissions.isWakeWordServiceRunning

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Escucha continua", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Activa o detiene el servicio de 'Oye Adis'", color = TextSecondary, fontSize = 12.sp)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (isActive) StatusGreen else StatusRed))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isActive) "Escuchando" else "Detenido", color = TextSecondary, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isActive,
                        onCheckedChange = { isChecked ->
                            if (isChecked) {
                                if (!permissions.hasMic) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                else viewModel.toggleWakeWordService(context)
                            } else {
                                viewModel.toggleWakeWordService(context)
                            }
                            viewModel.updateWakeWordEnabled(isChecked)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = NeonCyan)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmBeforeSendSection(viewModel: AdisViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("confirm_before_send_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Confirmar antes de enviar",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Adis te preguntará: \"¿Envío este mensaje?\" y esperará tu sí/no.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = settings.confirmBeforeSending,
                onCheckedChange = { viewModel.updateConfirmBeforeSending(it) },
                modifier = Modifier.testTag("confirm_before_send_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = NeonCyan,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = DarkSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun MicRequirementCard(viewModel: AdisViewModel) {
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    RequirementCard(
        title = "Micrófono",
        description = "Requerido para escuchar tus órdenes de voz en español.",
        isActive = permissions.hasMic,
        icon = Icons.Default.Mic,
        buttonText = if (permissions.hasMic) "Concedido" else "Conceder permiso",
        onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) }
    )
}

@Composable
private fun NotificationRequirementCard(viewModel: AdisViewModel) {
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    RequirementCard(
        title = "Notificaciones",
        description = "Permite mostrar el servicio permanente y avisos.",
        isActive = permissions.hasNotifications,
        icon = Icons.Default.Notifications,
        buttonText = if (permissions.hasNotifications) "Concedido" else "Conceder permiso",
        onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    )
}

@Composable
private fun ContactsRequirementCard(viewModel: AdisViewModel) {
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    RequirementCard(
        title = "Contactos",
        description = "Busca a quién enviar mensajes o llamar por WhatsApp.",
        isActive = permissions.hasContacts,
        icon = Icons.Default.Contacts,
        buttonText = if (permissions.hasContacts) "Concedido" else "Conceder permiso",
        onClick = { launcher.launch(Manifest.permission.READ_CONTACTS) }
    )
}

@Composable
private fun PhoneRequirementCard(viewModel: AdisViewModel) {
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    RequirementCard(
        title = "Teléfono",
        description = "Permite a Adis iniciar llamadas normales directamente.",
        isActive = permissions.hasCallPhone,
        icon = Icons.Default.Phone,
        buttonText = if (permissions.hasCallPhone) "Concedido" else "Conceder permiso",
        onClick = { launcher.launch(Manifest.permission.CALL_PHONE) }
    )
}

@Composable
private fun NotificationAccessCard(context: android.content.Context) {
    val hasNotificationAccess = AdisNotificationListenerService.isNotificationListenerEnabled(context)
    RequirementCard(
        title = "Acceso a notificaciones",
        description = "Permite a Adis leer tus mensajes de WhatsApp y responderlos.",
        isActive = hasNotificationAccess,
        icon = Icons.Default.NotificationsActive,
        buttonText = if (hasNotificationAccess) "Activado" else "Activar acceso",
        onClick = {
            try {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "No se pudo abrir Ajustes de Notificaciones", Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
private fun OverlayPermissionCard(context: android.content.Context, viewModel: AdisViewModel) {
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    RequirementCard(
        title = "Orbe sobre otras apps",
        description = "Permite mostrar el orbe flotante de Adis sobre cualquier aplicación.",
        isActive = permissions.hasOverlayPermission,
        icon = Icons.Default.Widgets,
        buttonText = if (permissions.hasOverlayPermission) "Activado" else "Permitir",
        onClick = {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(context, "No se pudo abrir Ajustes de Superposición", Toast.LENGTH_SHORT).show()
                }
            }
        }
    )
}

@Composable
private fun AccessibilityCard(context: android.content.Context) {
    val hasAccessibilityAccess = AdisAccessibilityService.isAccessibilityEnabled(context)
    RequirementCard(
        title = "Accesibilidad (Envío WhatsApp)",
        description = "Pulsa automáticamente el botón Enviar al dictar mensajes.",
        isActive = hasAccessibilityAccess,
        icon = Icons.Default.Accessibility,
        buttonText = if (hasAccessibilityAccess) "Activado" else "Activar servicio",
        onClick = {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "No se pudo abrir Ajustes de Accesibilidad", Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
private fun RestrictedSettingsGuideSection(context: android.content.Context) {
    var showGuide by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("restricted_settings_guide_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ElectricPurple.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showGuide = !showGuide },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = ElectricPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Guía: Ajustes Restringidos (APK)",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Icon(
                    imageVector = if (showGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            if (showGuide) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Text(
                        text = "En Android 13 y superior, cuando instalas una app desde un archivo APK, el sistema bloquea la Accesibilidad por seguridad.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Pasos rápidos:\n" +
                                "1. Abre la Info de Adis.\n" +
                                "2. Toca los 3 puntos (⋮) arriba a la derecha.\n" +
                                "3. Selecciona \"Permitir ajustes restringidos\".\n" +
                                "4. Vuelve y activa accesibilidad.",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "No se pudo abrir Info de la app", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricPurple),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(imageVector = Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Abrir Información de la app", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashLogSection(viewModel: AdisViewModel) {
    val crashLog by viewModel.latestCrashLog.collectAsStateWithLifecycle()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("crash_log_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (crashLog != null) StatusRed.copy(alpha = 0.6f) else DarkSurfaceBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (crashLog != null) Icons.Default.BugReport else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (crashLog != null) StatusRed else StatusGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (crashLog != null) "Registro de Error Detectado" else "Estabilidad del Sistema",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                if (crashLog != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StatusRed.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Fallo registrado", color = StatusRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (crashLog != null) {
                Text(
                    text = "Se capturó una excepción no controlada:",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF070B12))
                        .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = crashLog ?: "",
                        color = Color(0xFFFF8A80),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = { viewModel.clearCrashLog() },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Borrar reporte", fontSize = 12.sp)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = { viewModel.copyCrashLog() },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = Color(0xFF03141F),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Copiar error",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF03141F)
                        )
                    }
                }
            } else {
                Text(
                    text = "El sistema opera normalmente. No hay registros de excepciones.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun LogsHeaderSection(viewModel: AdisViewModel) {
    val recentLogs by viewModel.recentActionLogs.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "ÚLTIMAS ACCIONES REALIZADAS",
            color = NeonCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        if (recentLogs.isNotEmpty()) {
            Text(
                text = "Limpiar",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { viewModel.clearActionLogs() }
                    .padding(4.dp)
            )
        }
    }
}

@Composable
private fun LogsListSection(viewModel: AdisViewModel) {
    val recentLogs by viewModel.recentActionLogs.collectAsStateWithLifecycle()

    if (recentLogs.isEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
        ) {
            Text(
                text = "Aún no se han realizado acciones. Di \"Oye Adis\" o presiona \"Probar Adis\".",
                color = TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(16.dp)
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            recentLogs.forEach { log ->
                ActionLogItem(log = log)
            }
        }
    }
}

@Composable
private fun RequirementCard(
    title: String,
    description: String,
    isActive: Boolean,
    icon: ImageVector,
    buttonText: String? = null,
    onClick: (() -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("card_${title.lowercase().replace(" ", "_").replace("\"", "")}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(DarkSurfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isActive) NeonCyan else TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (isActive) StatusGreen else StatusRed)
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = description,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 15.sp
                    )
                }

                if (buttonText != null && onClick != null) {
                    Spacer(modifier = Modifier.width(8.dp))

                    if (isActive) {
                        OutlinedButton(
                            onClick = onClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StatusGreen
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, StatusGreen.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(text = buttonText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = onClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusRed
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(text = buttonText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            extraContent?.invoke()
        }
    }
}

@Composable
private fun ActionLogItem(log: ActionLog) {
    val dateStr = remember(log.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(log.timestamp))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (log.success) Icons.Default.CheckCircle else Icons.Default.Error,
                contentDescription = null,
                tint = if (log.success) StatusGreen else StatusRed,
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.action,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = log.detail,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            Text(
                text = dateStr,
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun CerebroAdisCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cerebro_adis_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Widgets,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Cerebro Híbrido de Adis",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Optimización de velocidad y privacidad offline",
                color = TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricItem(label = "Órdenes Locales", value = "100%")
                MetricItem(label = "Latencia Local", value = "~18 ms")
                MetricItem(label = "Latencia Gemini", value = "~580 ms")
            }
        }
    }
}

@Composable
private fun MetricItem(label: String, value: String) {
    Column(
        modifier = Modifier
            .background(DarkSurfaceVariant, RoundedCornerShape(10.dp))
            .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(10.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = value, color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, color = TextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun MessagesAndAudiosPermissionsCard(context: android.content.Context) {
    val hasAccessibility = AdisAccessibilityService.isAccessibilityEnabled(context)
    val hasNotification = AdisNotificationListenerService.isNotificationListenerEnabled(context)
    val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else true
    val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
    val hasBatteryIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && powerManager != null) powerManager.isIgnoringBatteryOptimizations(context.packageName) else true
    val hasVoiceAccess = WhatsAppAudioHelper.hasVoiceNotesAccess(context)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("messages_audios_permissions_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkSurfaceBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Permisos de mensajes y audios",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )

            PermissionRow(
                label = "Accesibilidad de Adis",
                isActive = hasAccessibility,
                buttonText = if (hasAccessibility) "Activo" else "Activar",
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                }
            )

            PermissionRow(
                label = "Acceso a notificaciones",
                isActive = hasNotification,
                buttonText = if (hasNotification) "Activo" else "Activar",
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                }
            )

            PermissionRow(
                label = "Superposición sobre otras apps",
                isActive = hasOverlay,
                buttonText = if (hasOverlay) "Activo" else "Activar",
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                }
            )

            PermissionRow(
                label = "Ignorar optimización de batería",
                isActive = hasBatteryIgnored,
                buttonText = if (hasBatteryIgnored) "Activo" else "Activar",
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                }
            )

            PermissionRow(
                label = "Acceso a audios de WhatsApp",
                isActive = hasVoiceAccess,
                buttonText = if (hasVoiceAccess) "Activo" else "Elegir carpeta",
                onClick = {
                    (context as? MainActivity)?.launchAudioFolderPicker()
                }
            )
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    isActive: Boolean,
    buttonText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.Error,
                contentDescription = null,
                tint = if (isActive) StatusGreen else StatusRed,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 13.sp
            )
        }

        OutlinedButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.height(32.dp)
        ) {
            Text(text = buttonText, fontSize = 11.sp)
        }
    }
}
