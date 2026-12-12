package com.lyricaod.domain.usecase

import com.lyricaod.domain.model.LyricLine
import com.lyricaod.domain.model.LyricWord
import com.lyricaod.domain.model.LyricsSource
import com.lyricaod.domain.model.SynchronizedLyrics
import com.lyricaod.util.AppLogger
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong

/**
 * Parses Apple Music / BetterLyrics TTML payloads supporting both `itunes:timing="Word"`
 * (with `<span begin="..." end="...">` word/syllable timings and preserved whitespace text nodes)
 * and `itunes:timing="Line"`.
 */
object TtmlLyricsParser {

    private const val TAG = "TtmlLyricsParser"
    private const val DEFAULT_FINAL_WORD_MS = 600L

    fun parse(
        ttmlXml: String?,
        trackDurationMs: Long = 0L,
        source: LyricsSource = LyricsSource.BETTER_LYRICS
    ): SynchronizedLyrics {
        if (ttmlXml.isNullOrBlank()) {
            return SynchronizedLyrics(emptyList(), LyricsSource.NONE, isWordSynchronized = false)
        }

        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val builder = factory.newDocumentBuilder()
            val document = builder.parse(InputSource(StringReader(ttmlXml)))
            val root = document.documentElement

            val timingAttr = root.getAttributeNS("http://music.apple.com/lyric-ttml-internal", "timing")
                .ifBlank { root.getAttribute("itunes:timing") }
            val explicitWordTiming = timingAttr.equals("Word", ignoreCase = true)

            val paragraphs = document.getElementsByTagName("p")
            val parsedLines = mutableListOf<LyricLine>()
            var anyTimedSpans = false

            for (i in 0 until paragraphs.length) {
                val pNode = paragraphs.item(i) as? Element ?: continue
                val lineStartMs = parseTimestampMs(pNode.getAttribute("begin")) ?: continue
                val rawLineEndMs = parseTimestampMs(pNode.getAttribute("end"))

                val extractedWords = mutableListOf<LyricWord>()
                var lineHasTimedSpan = false

                fun collectNodes(node: Node, inheritedStartMs: Long, inheritedEndMs: Long) {
                    val children = node.childNodes
                    for (c in 0 until children.length) {
                        val child = children.item(c)
                        when (child.nodeType) {
                            Node.TEXT_NODE -> {
                                val textValue = child.nodeValue.orEmpty()
                                if (textValue.isEmpty()) continue
                                if (textValue.isBlank()) {
                                    // Preserve whitespace between spans by attaching it to the preceding word.
                                    if (extractedWords.isNotEmpty()) {
                                        val prev = extractedWords.removeAt(extractedWords.lastIndex)
                                        extractedWords += prev.copy(text = prev.text + textValue)
                                    }
                                } else if (!lineHasTimedSpan && extractedWords.isEmpty()) {
                                    extractedWords += LyricWord(
                                        text = textValue.trim(),
                                        startTimeMs = inheritedStartMs,
                                        endTimeMs = inheritedEndMs
                                    )
                                } else if (extractedWords.isNotEmpty()) {
                                    val prev = extractedWords.removeAt(extractedWords.lastIndex)
                                    extractedWords += prev.copy(text = prev.text + textValue)
                                }
                            }

                            Node.ELEMENT_NODE -> {
                                val el = child as Element
                                val local = el.localName ?: el.tagName.substringAfter(':')
                                if (local.equals("span", ignoreCase = true)) {
                                    val role = el.getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")
                                        .ifBlank { el.getAttribute("ttm:role") }
                                    if (role.equals("x-translation", ignoreCase = true) ||
                                        role.equals("x-roman", ignoreCase = true)
                                    ) {
                                        continue
                                    }

                                    val spanStart = parseTimestampMs(el.getAttribute("begin"))
                                    val spanEnd = parseTimestampMs(el.getAttribute("end"))
                                    if (spanStart != null) {
                                        lineHasTimedSpan = true
                                        anyTimedSpans = true
                                        val resolvedEnd = (spanEnd ?: (spanStart + DEFAULT_FINAL_WORD_MS))
                                            .coerceAtLeast(spanStart)
                                        if (hasChildElements(el)) {
                                            collectNodes(el, spanStart, resolvedEnd)
                                        } else {
                                            val tokenText = el.textContent.orEmpty()
                                            if (tokenText.isNotEmpty()) {
                                                if (tokenText.isBlank() && extractedWords.isNotEmpty()) {
                                                    val prev = extractedWords.removeAt(extractedWords.lastIndex)
                                                    extractedWords += prev.copy(text = prev.text + tokenText)
                                                } else if (tokenText.isNotBlank()) {
                                                    extractedWords += LyricWord(
                                                        text = tokenText,
                                                        startTimeMs = spanStart,
                                                        endTimeMs = resolvedEnd
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        collectNodes(el, inheritedStartMs, inheritedEndMs)
                                    }
                                } else {
                                    collectNodes(el, inheritedStartMs, inheritedEndMs)
                                }
                            }
                        }
                    }
                }

                val fallbackEnd = (rawLineEndMs ?: (lineStartMs + 4_000L)).coerceAtLeast(lineStartMs)
                collectNodes(pNode, lineStartMs, fallbackEnd)

                val words = if (extractedWords.isNotEmpty()) {
                    // Trim trailing spaces on the final token for clean display alignment.
                    val last = extractedWords.last()
                    extractedWords[extractedWords.lastIndex] = last.copy(text = last.text.trimEnd())
                    extractedWords.filter { it.text.isNotEmpty() }
                } else {
                    val plain = pNode.textContent?.trim().orEmpty()
                    if (plain.isEmpty()) emptyList()
                    else listOf(LyricWord(plain, lineStartMs, fallbackEnd))
                }

                if (words.isEmpty()) continue

                val resolvedLineEnd = (rawLineEndMs ?: words.maxOf { it.endTimeMs }).coerceAtLeast(lineStartMs)
                parsedLines += LyricLine(
                    words = words.sortedBy { it.startTimeMs },
                    startTimeMs = lineStartMs,
                    endTimeMs = resolvedLineEnd
                )
            }

            if (parsedLines.isEmpty()) {
                return SynchronizedLyrics(emptyList(), LyricsSource.NONE, isWordSynchronized = false)
            }

            val sorted = parsedLines.sortedBy { it.startTimeMs }.mapIndexed { index, line ->
                val nextStart = parsedLines.getOrNull(index + 1)?.startTimeMs
                val endMs = when {
                    line.endTimeMs > line.startTimeMs -> line.endTimeMs
                    nextStart != null && nextStart >= line.startTimeMs -> nextStart
                    trackDurationMs > line.startTimeMs -> trackDurationMs
                    else -> line.startTimeMs + 4_000L
                }
                line.copy(endTimeMs = endMs)
            }

            val isWordSync = explicitWordTiming || (anyTimedSpans && sorted.any { it.words.size > 1 })

            SynchronizedLyrics(
                lines = sorted,
                source = source,
                isWordSynchronized = isWordSync
            )
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed parsing TTML lyrics", e)
            SynchronizedLyrics(emptyList(), LyricsSource.NONE, isWordSynchronized = false)
        }
    }

    private fun hasChildElements(element: Element): Boolean {
        val children = element.childNodes
        for (i in 0 until children.length) {
            if (children.item(i).nodeType == Node.ELEMENT_NODE) return true
        }
        return false
    }

    internal fun parseTimestampMs(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.endsWith("s", ignoreCase = true)) {
            val sec = value.dropLast(1).toDoubleOrNull() ?: return null
            return (sec * 1000.0).roundToLong().coerceAtLeast(0L)
        }
        val parts = value.split(":")
        return when (parts.size) {
            1 -> {
                val sec = parts[0].toDoubleOrNull() ?: return null
                (sec * 1000.0).roundToLong().coerceAtLeast(0L)
            }
            2 -> {
                val min = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                ((min * 60_000.0) + (sec * 1000.0)).roundToLong().coerceAtLeast(0L)
            }
            3 -> {
                val hrs = parts[0].toLongOrNull() ?: return null
                val min = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                ((hrs * 3_600_000.0) + (min * 60_000.0) + (sec * 1000.0)).roundToLong().coerceAtLeast(0L)
            }
            else -> null
        }
    }
}
