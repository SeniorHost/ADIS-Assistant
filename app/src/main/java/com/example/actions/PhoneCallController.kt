package com.example.actions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat

sealed class PhoneCallResult {
    data class Success(val message: String, val usedDirectCall: Boolean) : PhoneCallResult()
    data class MultipleContactsFound(val contacts: List<String>) : PhoneCallResult()
    data class ContactNotFound(val name: String) : PhoneCallResult()
    data class MissingPermission(val permission: String) : PhoneCallResult()
    data class Error(val message: String) : PhoneCallResult()
}

class PhoneCallController(private val context: Context) {
    private val whatsAppController = WhatsAppController(context)

    fun makePhoneCall(contactName: String): PhoneCallResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return PhoneCallResult.MissingPermission(Manifest.permission.READ_CONTACTS)
        }
        val contacts = whatsAppController.findContacts(contactName)
        if (contacts.isEmpty()) return PhoneCallResult.ContactNotFound(contactName)
        if (contacts.size > 1) return PhoneCallResult.MultipleContactsFound(contacts.map { it.name })

        val target = contacts.first()
        val number = target.phoneNumber
        val uri = Uri.fromParts("tel", number, null)
        val hasCallPhone = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

        if (hasCallPhone) {
            try {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                tm.placeCall(uri, Bundle())
                return PhoneCallResult.Success("Llamando a ${target.name}", true)
            } catch (e: Exception) {
                Log.w("PhoneCallController", "placeCall falló, probando ACTION_CALL: ${e.message}")
                try {
                    context.startActivity(Intent(Intent.ACTION_CALL, uri).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
                    return PhoneCallResult.Success("Llamando a ${target.name}", true)
                } catch (e2: Exception) {
                    Log.w("PhoneCallController", "ACTION_CALL falló: ${e2.message}")
                }
            }
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_DIAL, uri).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            PhoneCallResult.Success("Te abrí el marcador con el número de ${target.name}", false)
        } catch (e: Exception) {
            PhoneCallResult.Error("No se pudo iniciar la llamada: ${e.message}")
        }
    }
}
