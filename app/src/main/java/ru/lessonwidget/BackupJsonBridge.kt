package ru.lessonwidget

import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.toCborMap(): Map<String, Any?> =
    keys().asSequence().associateWith { key -> get(key).toCborValue() }

private fun Any?.toCborValue(): Any? = when (this) {
    null, JSONObject.NULL -> null
    is JSONObject -> toCborMap()
    is JSONArray -> (0 until length()).map { get(it).toCborValue() }
    is Number -> {
        val longValue = toLong()
        if (toDouble() == longValue.toDouble()) longValue else toDouble()
    }
    is String, is Boolean -> this
    else -> throw IllegalArgumentException("Тип поля резервной копии не поддерживается.")
}

internal fun Map<String, Any?>.toBackupJson(): JSONObject =
    JSONObject().also { json ->
        forEach { (key, value) -> json.put(key, value.toJsonValue()) }
    }

private fun Any?.toJsonValue(): Any = when (this) {
    null -> JSONObject.NULL
    is Map<*, *> -> {
        val fields = entries.associate { (key, value) ->
            (key as? String ?: throw IllegalArgumentException("В файле найдено поле без строкового имени.")) to value
        }
        fields.toBackupJson()
    }
    is Iterable<*> -> JSONArray().also { array -> forEach { array.put(it.toJsonValue()) } }
    is ByteArray -> throw IllegalArgumentException(
        "Бинарное поле нельзя импортировать из .lessonly без поддерживающего его компонента.",
    )
    else -> this
}
