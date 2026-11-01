package com.example.local

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.ui.overlay.OrbOverlayManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SmsAndroid15IntegrationTest {
    class Contacts : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            val columns = projection ?: emptyArray()
            val cursor = MatrixCursor(columns)
            if (uri == ContactsContract.CommonDataKinds.Phone.CONTENT_URI) {
                val row = mapOf<String, Any>(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID to 1L,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME to "Ana María de la Cruz",
                    ContactsContract.CommonDataKinds.Phone.NUMBER to "+56911111111"
                )
                cursor.addRow(columns.map { row[it] }.toTypedArray())
            }
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun setup() {
        val provider = Robolectric.buildContentProvider(Contacts::class.java).create().get()
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)
    }
    @Test fun offlineSmsPipelinePreservesContactAndTextAndRequiresUserToSend() = runBlocking {
        val dispatched = mutableListOf<Intent>(); var external = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(AndroidLocalActions(app) { intent, _ ->
            dispatched.add(intent); LocalOutcome("Revisa y confirma en Mensajes", needsInteraction = true)
        }))
        boundary.dispatch("Envía un mensaje de texto a Ana María de la Cruz diciendo Sí, llego en diez minutos", { assertFalse(it.verified) }, { external++ })
        assertEquals(0, external)
        assertEquals(Intent.ACTION_SENDTO, dispatched.single().action)
        assertEquals("smsto", dispatched.single().data!!.scheme)
        assertEquals("+56911111111", dispatched.single().data!!.schemeSpecificPart)
        assertEquals("Sí, llego en diez minutos", dispatched.single().getStringExtra("sms_body"))
    }
    @Test fun deniedDirectCallPermissionUsesDialerNotFalseConnectedConfirmation() = runBlocking {
        var intent: Intent? = null
        val outcome = AndroidLocalActions(app) { value, _ -> intent = value; LocalOutcome("Confirma la llamada", needsInteraction = true) }
            .execute(LocalCommand(LocalAction.CALL, "Ana María de la Cruz"))
        assertEquals(Intent.ACTION_DIAL, intent!!.action)
        assertFalse(outcome.verified); assertTrue(outcome.needsInteraction)
    }
    @Test fun backgroundUiRequiresANotificationTapRatherThanSilentActivityStart() {
        OrbOverlayManager.setAppVisible(false)
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply {
            packageName = "com.test.settings"; name = "Main"; applicationInfo = ApplicationInfo().apply { packageName = "com.test.settings" }
        } }
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(Settings.ACTION_SETTINGS), info)
        val outcome = AndroidActionLauncher(app).launch(Intent(Settings.ACTION_SETTINGS), "abrir Ajustes")
        assertTrue(outcome.needsInteraction); assertFalse(outcome.verified)
        assertTrue(outcome.message.contains("notificación"))
        assertNull(shadowOf(app).peekNextStartedActivity())
        assertEquals(1, shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications.size)
    }
}
