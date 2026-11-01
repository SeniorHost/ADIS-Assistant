package com.example.engine

import com.example.commands.CommandRegistry
import com.example.data.model.ActionType

data class ParsedCallIntent(val actionType: ActionType, val contactName: String?)

object CallIntentParser {
    fun parse(commandText: String): ParsedCallIntent? = CommandRegistry.parseCall(commandText)
}
