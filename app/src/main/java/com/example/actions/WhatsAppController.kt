package com.example.actions

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.service.AdisAccessibilityService
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.min

data class ContactLookupResult(
    val name: String,
    val phoneNumber: String,
    val voipDataId: Long? = null,
    val videoDataId: Long? = null
)

sealed class WhatsAppActionResult {
    data class Success(val message: String) : WhatsAppActionResult()
    data class MultipleContactsFound(val contacts: List<String>) : WhatsAppActionResult()
    data class ContactNotFound(val name: String) : WhatsAppActionResult()
    data class WhatsAppNotInstalled(val message: String) : WhatsAppActionResult()
    data class MissingPermission(val permission: String) : WhatsAppActionResult()
    data class Error(val message: String) : WhatsAppActionResult()
}

class WhatsAppController(private val context: Context) {

    companion object {
        private const val TAG = "WhatsAppController"
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

        const val MIMETYPE_WHATSAPP_VOIP = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
        const val MIMETYPE_WHATSAPP_VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"
    }

    private data class ContactRecord(
        val contactId: Long,
        val displayName: String,
        val number: String
    )

    private fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val lower = text.lowercase().trim()
        val nfd = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val withoutDiacritics = nfd.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return withoutDiacritics.replace("[^a-z0-9 ]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    dp[i - 1][j] + 1,
                    min(dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
                )
            }
        }
        return dp[a.length][b.length]
    }

    fun isWhatsAppInstalled(): Boolean {
        val pm = context.packageManager
        return try {
            pm.getPackageInfo(WHATSAPP_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            try {
                pm.getPackageInfo(WHATSAPP_BUSINESS_PACKAGE, 0)
                true
            } catch (e2: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    fun findContacts(contactName: String): List<ContactLookupResult> {
        val results = mutableListOf<ContactLookupResult>()
        val normQuery = normalize(contactName)
        if (normQuery.isEmpty()) return results

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return results
        }

        val rawContacts = mutableListOf<ContactRecord>()

        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )

            val cursor: Cursor? = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )

            cursor?.use {
                val idIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (it.moveToNext()) {
                    val contactId = it.getLong(idIdx)
                    val name = it.getString(nameIdx) ?: ""
                    val number = it.getString(numberIdx) ?: ""
                    if (name.isNotBlank() && number.isNotBlank()) {
                        rawContacts.add(ContactRecord(contactId, name, number))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error consultando contactos: ${e.message}", e)
            return results
        }

        val uniqueContacts = rawContacts.distinctBy { it.contactId to it.number.replace(Regex("[^0-9]"), "") }

        val level1 = uniqueContacts.filter { normalize(it.displayName) == normQuery }
        val level2 = uniqueContacts.filter {
            val firstName = normalize(it.displayName).split(" ").firstOrNull().orEmpty()
            firstName.isNotEmpty() && firstName == normQuery
        }
        val level3 = uniqueContacts.filter { normalize(it.displayName).startsWith(normQuery) }
        val level4 = uniqueContacts.filter { normalize(it.displayName).contains(normQuery) }

        val matchedContacts = when {
            level1.isNotEmpty() -> level1
            level2.isNotEmpty() -> level2
            level3.isNotEmpty() -> level3
            level4.isNotEmpty() -> level4
            else -> emptyList()
        }

        for (contact in matchedContacts) {
            val (voipId, videoId) = findWhatsAppRowIds(contact.contactId)
            results.add(
                ContactLookupResult(
                    name = contact.displayName,
                    phoneNumber = contact.number,
                    voipDataId = voipId,
                    videoDataId = videoId
                )
            )
        }
        return results
    }

    private fun findWhatsAppRowIds(contactId: Long): Pair<Long?, Long?> {
        var voipId: Long? = null
        var videoId: Long? = null
        try {
            val projection = arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE)
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND (${ContactsContract.Data.MIMETYPE} = ? OR ${ContactsContract.Data.MIMETYPE} = ?)"
            val selectionArgs = arrayOf(contactId.toString(), MIMETYPE_WHATSAPP_VOIP, MIMETYPE_WHATSAPP_VIDEO)

            val cursor: Cursor? = context.contentResolver.query(ContactsContract.Data.CONTENT_URI, projection, selection, selectionArgs, null)
            cursor?.use {
                val idIdx = it.getColumnIndex(ContactsContract.Data._ID)
                val mimeIdx = it.getColumnIndex(ContactsContract.Data.MIMETYPE)
                while (it.moveToNext()) {
                    val id = it.getLong(idIdx)
                    val mime = it.getString(mimeIdx) ?: ""
                    if (mime == MIMETYPE_WHATSAPP_VOIP) voipId = id
                    else if (mime == MIMETYPE_WHATSAPP_VIDEO) videoId = id
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error consultando filas de WhatsApp para el contacto $contactId: ${e.message}")
        }
        return Pair(voipId, videoId)
    }

    fun openChat(contactName: String): WhatsAppActionResult {
        if (!isWhatsAppInstalled()) return WhatsAppActionResult.WhatsAppNotInstalled("WhatsApp no instalado")
        val contacts = findContacts(contactName)
        if (contacts.isEmpty()) return WhatsAppActionResult.ContactNotFound(contactName)
        if (contacts.size > 1) return WhatsAppActionResult.MultipleContactsFound(contacts.map { it.name })

        val contact = contacts.first()
        val cleanNumber = contact.phoneNumber.replace(Regex("[^0-9+]"), "").removePrefix("+")
        try {
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(WHATSAPP_PACKAGE)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            if (intent.resolveActivity(context.packageManager) == null) intent.setPackage(WHATSAPP_BUSINESS_PACKAGE)
            context.startActivity(intent)
            return WhatsAppActionResult.Success("Abriendo chat de ${contact.name}")
        } catch (e: Exception) {
            return WhatsAppActionResult.Error("Error al abrir WhatsApp: ${e.message}")
        }
    }

    fun sendMessage(contactName: String, messageText: String): WhatsAppActionResult {
        AdisAccessibilityService.cancelPendingAutoSend()
        if (contactName.isBlank() || messageText.isBlank()) return WhatsAppActionResult.Error("Falta el contacto o el mensaje.")
        if (!isWhatsAppInstalled()) return WhatsAppActionResult.WhatsAppNotInstalled("WhatsApp no está instalado.")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return WhatsAppActionResult.MissingPermission(Manifest.permission.READ_CONTACTS)

        val contacts = findContacts(contactName)
        if (contacts.isEmpty()) return WhatsAppActionResult.ContactNotFound(contactName)
        if (contacts.size > 1) return WhatsAppActionResult.MultipleContactsFound(contacts.map { it.name })

        val contact = contacts.first()
        val cleanNumber = contact.phoneNumber.replace(Regex("[^0-9+]"), "").removePrefix("+")
        try {
            val encodedMsg = URLEncoder.encode(messageText, "UTF-8")
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber&text=$encodedMsg"
            AdisAccessibilityService.triggerPendingAutoSend(contact.name, messageText)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(WHATSAPP_PACKAGE)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            if (intent.resolveActivity(context.packageManager) == null) intent.setPackage(WHATSAPP_BUSINESS_PACKAGE)
            context.startActivity(intent)
            return WhatsAppActionResult.Success("Enviando mensaje a ${contact.name}")
        } catch (e: Exception) {
            AdisAccessibilityService.cancelPendingAutoSend()
            return WhatsAppActionResult.Error("Error al abrir WhatsApp: ${e.message}")
        }
    }

    fun makeVoiceCall(contactName: String): Pair<WhatsAppActionResult, Boolean> {
        if (!isWhatsAppInstalled()) return WhatsAppActionResult.WhatsAppNotInstalled("WhatsApp no está instalado.") to false
        val contacts = findContacts(contactName)
        if (contacts.isEmpty()) return WhatsAppActionResult.ContactNotFound(contactName) to false
        if (contacts.size > 1) return WhatsAppActionResult.MultipleContactsFound(contacts.map { it.name }) to false

        val contact = contacts.first()
        if (contact.voipDataId != null) {
            try {
                val dataUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, contact.voipDataId)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataUri, MIMETYPE_WHATSAPP_VOIP)
                    setPackage(WHATSAPP_PACKAGE)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                if (AdisAccessibilityService.isAccessibilityEnabled(context)) {
                    AdisAccessibilityService.expectCallConfirmation(AdisAccessibilityService.PendingCallType.VOICE, contact.name)
                }
                return WhatsAppActionResult.Success("Llamando a ${contact.name}") to false
            } catch (e: Exception) { Log.w(TAG, "Fallback...") }
        }

        if (AdisAccessibilityService.isAccessibilityEnabled(context)) {
            val cleanNumber = contact.phoneNumber.replace(Regex("[^0-9+]"), "").removePrefix("+")
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber"
            AdisAccessibilityService.triggerPendingCall(AdisAccessibilityService.PendingCallType.VOICE, contact.name)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(WHATSAPP_PACKAGE)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            return WhatsAppActionResult.Success("Abriendo chat para llamar a ${contact.name}") to true
        }
        return WhatsAppActionResult.Error("Para llamar automáticamente por WhatsApp activa la accesibilidad de Adis en el panel.") to false
    }

    fun makeVideoCall(contactName: String): Pair<WhatsAppActionResult, Boolean> {
        if (!isWhatsAppInstalled()) return WhatsAppActionResult.WhatsAppNotInstalled("WhatsApp no está instalado.") to false
        val contacts = findContacts(contactName)
        if (contacts.isEmpty()) return WhatsAppActionResult.ContactNotFound(contactName) to false
        if (contacts.size > 1) return WhatsAppActionResult.MultipleContactsFound(contacts.map { it.name }) to false

        val contact = contacts.first()
        if (contact.videoDataId != null) {
            try {
                val dataUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, contact.videoDataId)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataUri, MIMETYPE_WHATSAPP_VIDEO)
                    setPackage(WHATSAPP_PACKAGE)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                if (AdisAccessibilityService.isAccessibilityEnabled(context)) {
                    AdisAccessibilityService.expectCallConfirmation(AdisAccessibilityService.PendingCallType.VIDEO, contact.name)
                }
                return WhatsAppActionResult.Success("Videollamando a ${contact.name}") to false
            } catch (e: Exception) { Log.w(TAG, "Fallback...") }
        }

        if (AdisAccessibilityService.isAccessibilityEnabled(context)) {
            val cleanNumber = contact.phoneNumber.replace(Regex("[^0-9+]"), "").removePrefix("+")
            val url = "https://api.whatsapp.com/send?phone=$cleanNumber"
            AdisAccessibilityService.triggerPendingCall(AdisAccessibilityService.PendingCallType.VIDEO, contact.name)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(WHATSAPP_PACKAGE)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            return WhatsAppActionResult.Success("Abriendo chat para videollamar a ${contact.name}") to true
        }
        return WhatsAppActionResult.Error("Para llamar automáticamente por WhatsApp activa la accesibilidad de Adis en el panel.") to false
    }
}
