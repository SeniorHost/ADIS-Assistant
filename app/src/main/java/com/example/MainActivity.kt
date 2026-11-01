package com.example

import android.content.Intent
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.util.WhatsAppAudioHelper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.List
import com.example.ui.screens.CommandsScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.WakeWordForegroundService
import com.example.ui.AdisViewModel
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceBorder
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary

enum class AdisTab(val title: String, val icon: ImageVector, val tag: String) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard, "tab_dashboard"),
    CONVERSATION("Conversación", Icons.Default.ChatBubble, "tab_conversation"),
    COMMANDS("Comandos", Icons.AutoMirrored.Filled.List, "tab_commands"),
    SETTINGS("Ajustes", Icons.Default.Settings, "tab_settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: AdisViewModel by viewModels()

    val audioFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                WhatsAppAudioHelper.savePersistedTreeUri(this, uri)
                Toast.makeText(this, "Acceso a audios guardado", Toast.LENGTH_SHORT).show()
                viewModel.checkPermissions()
            } catch (e: Exception) {
                Log.e("MainActivity", "Error taking persistable uri permission: ${e.message}")
            }
        }
    }

    fun launchAudioFolderPicker() {
        Toast.makeText(this, "Elige la carpeta WhatsApp Voice Notes y pulsa 'Usar esta carpeta'", Toast.LENGTH_LONG).show()
        val initialUri = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes")
        val treeIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
        }
        try {
            audioFolderLauncher.launch(initialUri)
        } catch (_: Exception) {
            audioFolderLauncher.launch(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIntent(intent)

        setContent {
            MyApplicationTheme {
                MainAppScreen(
                    viewModel = viewModel,
                    onIntentHandled = {}
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        com.example.ui.overlay.OrbOverlayManager.setAppVisible(true)
    }

    override fun onStop() {
        com.example.ui.overlay.OrbOverlayManager.setAppVisible(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Actualizar estados de requisitos en el Dashboard (verde/rojo)
        viewModel.checkPermissions()
        // Remove the obsolete small top-right orb if it is running from an older install.
        stopService(Intent(this, com.example.service.AdisFloatingOrbService::class.java))
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("request_voice_notes_access", false)) {
            launchAudioFolderPicker()
        }
        val command = intent.getStringExtra(WakeWordForegroundService.EXTRA_DETECTED_COMMAND)
        val justActivated = intent.getBooleanExtra(WakeWordForegroundService.EXTRA_JUST_ACTIVATED, false)

        if (justActivated) {
            viewModel.testWakeWord()
        } else if (!command.isNullOrBlank()) {
            viewModel.processUserQuery(command)
        }
    }
}

@Composable
fun MainAppScreen(
    viewModel: AdisViewModel,
    onIntentHandled: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar(
                containerColor = DarkSurface,
                tonalElevation = 8.dp,
                modifier = Modifier.testTag("bottom_nav_bar")
            ) {
                AdisTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = {
                            Text(text = tab.title, fontSize = 12.sp)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NeonCyan,
                            selectedTextColor = NeonCyan,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextSecondary,
                            indicatorColor = DarkSurface.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )
                1 -> ConversationScreen(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )
                2 -> CommandsScreen(viewModel, Modifier.fillMaxSize())
                3 -> SettingsScreen(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
