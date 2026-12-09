package com.scxd.gig.app.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * 数值字段按文本读取。
 * 后端数量、金额等字段是 BigDecimal，Jackson 输出为 JSON 数字；直接声明成 Double 会丢精度，
 * 声明成 String 又会在数字入参上反序列化失败，所以这里两种形态都收成本地文本。
 */
object DecimalTextSerializer : KSerializer<String?> {

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("DecimalText", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonNull -> null
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

/** 布尔字段可能以 0/1 或 true/false 出现时按文本容错读取；当前后端只输出布尔，保留作兜底。 */
object BooleanOrNumberSerializer : KSerializer<Boolean?> {

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("BooleanOrNumber", PrimitiveKind.BOOLEAN).nullable

    override fun deserialize(decoder: Decoder): Boolean? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonNull -> null
            is JsonPrimitive -> when {
                element.isString -> element.content.toBooleanStrictOrNull()
                else -> element.content.toIntOrNull()?.let { it != 0 } ?: element.content.toBooleanStrictOrNull()
            }
            else -> null
        }
    }

    override fun serialize(encoder: Encoder, value: Boolean?) {
        if (value == null) encoder.encodeNull() else encoder.encodeBoolean(value)
    }
}
