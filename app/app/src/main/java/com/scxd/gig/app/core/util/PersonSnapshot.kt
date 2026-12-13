package com.scxd.gig.app.core.util

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 展示操作时保存的姓名或工号，兼容早期直接保存的人员称呼。 */
fun String?.snapshotDisplayName(): String? {
    val snapshot = this?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (!snapshot.startsWith('{')) return snapshot

    val person = try {
        Json.parseToJsonElement(snapshot) as? JsonObject
    } catch (_: SerializationException) {
        null
    } ?: return null

    return sequenceOf("name", "displayName", "employeeNo", "username")
        .mapNotNull { field ->
            (person[field] as? JsonPrimitive)?.takeIf { it.isString }
                ?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        }
        .firstOrNull()
}
