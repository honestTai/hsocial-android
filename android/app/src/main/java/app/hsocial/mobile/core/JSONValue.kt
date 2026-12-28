package app.hsocial.mobile.core

import kotlinx.serialization.*
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

val wireJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** Dynamic bridge values have no discriminator on the wire. */
@Serializable(with = JSONValue.Serializer::class)
sealed class JSONValue {
    data object Null : JSONValue()
    data class Bool(val value: Boolean) : JSONValue()
    data class Number(val value: Double) : JSONValue() {
        constructor(value: Int) : this(value.toDouble())
        constructor(value: Long) : this(value.toDouble())
    }
    data class Str(val value: String) : JSONValue()
    data class Array(val values: List<JSONValue>) : JSONValue()
    data class Object(val values: Map<String, JSONValue>) : JSONValue()

    val string: String? get() = when (this) {
        is Str -> value
        is Bool -> value.toString()
        is Number -> if (value.toLong().toDouble() == value) value.toLong().toString() else value.toString()
        else -> null
    }
    val double: Double? get() = when (this) {
        is Number -> value
        is Str -> value.toDoubleOrNull()
        else -> null
    }
    val int: Int? get() = double?.toInt()
    val bool: Boolean? get() = (this as? Bool)?.value
    val array: List<JSONValue>? get() = (this as? Array)?.values
    val `object`: Map<String, JSONValue>? get() = (this as? Object)?.values
    operator fun get(key: String) = `object`?.get(key)

    fun element(): JsonElement = when (this) {
        Null -> JsonNull
        is Str -> JsonPrimitive(value)
        is Bool -> JsonPrimitive(value)
        is Number -> if (value.toLong().toDouble() == value) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
        is Array -> JsonArray(values.map { it.element() })
        is Object -> JsonObject(values.mapValues { it.value.element() })
    }
    inline fun <reified T> decode(): T = wireJson.decodeFromJsonElement(element())
    fun encodeToByteArray() = wireJson.encodeToString(element()).encodeToByteArray()

    companion object {
        fun fromElement(element: JsonElement): JSONValue = when (element) {
            JsonNull -> Null
            is JsonObject -> Object(element.mapValues { fromElement(it.value) })
            is JsonArray -> Array(element.map(::fromElement))
            is JsonPrimitive -> when {
                element.isString -> Str(element.content)
                element.booleanOrNull != null -> Bool(element.boolean)
                else -> Number(element.double)
            }
        }
        // Concrete subclasses do not need their own serializers when nested in a map or list.
        fun from(value: JSONValue): JSONValue = value
        fun from(value: Map<String, JSONValue>): JSONValue = Object(value.toMap())
        fun from(value: List<JSONValue>): JSONValue = Array(value.toList())
        inline fun <reified T> from(value: T): JSONValue = try {
            fromElement(wireJson.encodeToJsonElement(value))
        } catch (_: IllegalArgumentException) { Null }
        fun decodeFromByteArray(bytes: ByteArray) = fromElement(Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)))
    }

    object Serializer : KSerializer<JSONValue> {
        override val descriptor = JsonElement.serializer().descriptor
        override fun serialize(encoder: Encoder, value: JSONValue) = (encoder as JsonEncoder).encodeJsonElement(value.element())
        override fun deserialize(decoder: Decoder) = fromElement((decoder as JsonDecoder).decodeJsonElement())
    }
}

typealias JsonValue = JSONValue
val String?.json: JSONValue get() = this?.let { JSONValue.Str(it) } ?: JSONValue.Null
