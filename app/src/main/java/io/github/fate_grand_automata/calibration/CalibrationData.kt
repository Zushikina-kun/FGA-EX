package io.github.fate_grand_automata.calibration

import android.content.Context
import android.graphics.Rect
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.encoding.encodeStructure
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private object RectSerializer : KSerializer<Rect> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("Rect") {
        element<Int>("left")
        element<Int>("top")
        element<Int>("right")
        element<Int>("bottom")
    }

    override fun serialize(encoder: Encoder, value: Rect) {
        encoder.encodeStructure(descriptor) {
            encodeIntElement(descriptor, 0, value.left)
            encodeIntElement(descriptor, 1, value.top)
            encodeIntElement(descriptor, 2, value.right)
            encodeIntElement(descriptor, 3, value.bottom)
        }
    }

    override fun deserialize(decoder: Decoder): Rect {
        var left = 0
        var top = 0
        var right = 0
        var bottom = 0
        decoder.decodeStructure(descriptor) {
            loop@ while (true) {
                when (val index = decodeElementIndex(descriptor)) {
                    CompositeDecoder.DECODE_DONE -> break@loop
                    0 -> left = decodeIntElement(descriptor, 0)
                    1 -> top = decodeIntElement(descriptor, 1)
                    2 -> right = decodeIntElement(descriptor, 2)
                    3 -> bottom = decodeIntElement(descriptor, 3)
                }
            }
        }
        return Rect(left, top, right, bottom)
    }
}

@Serializable
data class CalibrationData(
    val deviceWidth: Int,
    val deviceHeight: Int,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    @Serializable(with = RectSerializer::class)
    val npGaugeRegionA: Rect,
    @Serializable(with = RectSerializer::class)
    val npGaugeRegionB: Rect,
    @Serializable(with = RectSerializer::class)
    val npGaugeRegionC: Rect,
    @Serializable(with = RectSerializer::class)
    val enemyRegion1: Rect,
    @Serializable(with = RectSerializer::class)
    val enemyRegion2: Rect,
    @Serializable(with = RectSerializer::class)
    val enemyRegion3: Rect,
    val calibratedAt: Long,
    val configId: String = "global",
) {
    companion object {
        private const val FILE_NAME = "calibration_data.json"

        private fun file(context: Context) = File(context.filesDir, FILE_NAME)

        fun load(context: Context): CalibrationData? {
            val f = file(context)
            if (!f.exists()) return null
            return try {
                json.decodeFromString<CalibrationData>(f.readText(Charsets.UTF_8))
            } catch (e: SerializationException) {
                Timber.w(e, "CalibrationData: failed to parse saved file — ignoring")
                null
            } catch (e: Exception) {
                Timber.w(e, "CalibrationData: failed to read saved file — ignoring")
                null
            }
        }

        fun delete(context: Context) {
            file(context).delete()
        }
    }

    fun save(context: Context) {
        val f = file(context)
        f.writeText(json.encodeToString(this), Charsets.UTF_8)
    }
}
