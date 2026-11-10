package com.azeyn.player.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.text.ParsePosition
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EpgChannel(
    val id: String,
    val name: String,
    val iconUrl: String? = null
)

data class EpgProgramme(
    val channelId: String,
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val startTime: Date,
    val endTime: Date
)

data class XmlTvGuide(
    val channels: List<EpgChannel>,
    val programmes: List<EpgProgramme>
)

/** Streaming XMLTV parser; consumes the supplied stream and does not retain raw XML. */
object XmlTvParser {
    private const val MAX_CHANNELS = 20_000
    private const val MAX_PROGRAMMES = 100_000

    fun parse(input: InputStream): XmlTvGuide {
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        val channels = mutableListOf<EpgChannel>()
        val programmes = mutableListOf<EpgProgramme>()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> parseChannel(parser)?.let {
                        if (channels.size >= MAX_CHANNELS) throw IllegalArgumentException("Die EPG-Datei enthält zu viele Sender.")
                        channels.add(it)
                    }
                    "programme" -> parseProgramme(parser)?.let {
                        if (programmes.size >= MAX_PROGRAMMES) throw IllegalArgumentException("Die EPG-Datei enthält zu viele Sendungen.")
                        programmes.add(it)
                    }
                }
            }
            event = parser.next()
        }
        return XmlTvGuide(channels, programmes)
    }

    private fun parseChannel(parser: XmlPullParser): EpgChannel? {
        val id = parser.getAttributeValue(null, "id")?.takeIf(String::isNotBlank) ?: run {
            skipElement(parser)
            return null
        }
        var name = id
        var icon: String? = null
        val depth = parser.depth
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth)) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "display-name" -> name = parser.nextText().trim().ifBlank { name }
                    "icon" -> icon = parser.getAttributeValue(null, "src")
                }
            }
            event = parser.next()
        }
        return EpgChannel(id, name, icon)
    }

    private fun parseProgramme(parser: XmlPullParser): EpgProgramme? {
        val channelId = parser.getAttributeValue(null, "channel")?.takeIf(String::isNotBlank)
        val start = parseXmlTvDate(parser.getAttributeValue(null, "start"))
        val end = parseXmlTvDate(parser.getAttributeValue(null, "stop"))
        if (channelId == null || start == null || end == null) {
            skipElement(parser)
            return null
        }
        var title = ""
        var description: String? = null
        var category: String? = null
        val depth = parser.depth
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth)) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "title" -> title = parser.nextText().trim()
                    "desc" -> description = parser.nextText().trim().takeIf(String::isNotBlank)
                    "category" -> category = parser.nextText().trim().takeIf(String::isNotBlank)
                }
            }
            event = parser.next()
        }
        if (title.isBlank() || !end.after(start)) return null
        return EpgProgramme(channelId, title, description, category, start, end)
    }

    private fun skipElement(parser: XmlPullParser) {
        val depth = parser.depth
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == depth)) {
            if (event == XmlPullParser.END_DOCUMENT) return
            event = parser.next()
        }
    }

    private fun parseXmlTvDate(value: String?): Date? {
        if (value.isNullOrBlank()) return null
        val patterns = listOf("yyyyMMddHHmmss Z", "yyyyMMddHHmmss")
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val input = value.trim()
                val position = ParsePosition(0)
                format.parse(input, position)?.takeIf { position.index == input.length }?.let { return it }
            } catch (_: IllegalArgumentException) {
                // Try the next common XMLTV timestamp form.
            }
        }
        return null
    }
}
