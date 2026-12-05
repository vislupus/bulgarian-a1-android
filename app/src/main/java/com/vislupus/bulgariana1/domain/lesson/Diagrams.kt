package com.vislupus.bulgariana1.domain.lesson

import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Diagrams written as fenced blocks in the lesson files. They are drawn with HTML/inline SVG;
 * all colours come from CSS classes so light and dark themes work.
 *
 *  - ```букви      letter cards:        "А а | sound | word"
 *  - ```схема      boxes and arrows:    "node → node", "!hot", "node // note", "# caption"
 *  - ```часовник   clock faces:         "3:15 | label"
 *  - ```предлози   position pictures:   "под | under"
 *  - ```варианти   one letter in print, Bulgarian and italic style
 */
internal object Diagrams {

    fun render(fence: Fence, fields: FieldWriter): String = when (fence.language) {
        "букви" -> letters(fence.content, fields)
        "схема" -> schema(fence.content, fields)
        "часовник" -> clocks(fence.content, fields)
        "предлози" -> prepositions(fence.content)
        "варианти" -> variants(fence.content)
        else -> "<pre class=\"plain\">${Html.escape(fence.content.trimEnd())}</pre>"
    }

    private fun lines(content: String) = content.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun cells(line: String, count: Int): List<String> {
        val parts = line.split('|').map { it.trim() }
        return if (parts.size >= count) parts else parts + List(count - parts.size) { "" }
    }

    // ---- letter cards -------------------------------------------------------------------------

    private fun letters(content: String, fields: FieldWriter): String {
        val cards = lines(content).map { cells(it, 3) }.filter { it[0].isNotEmpty() }
        val n = cards.size
        val columns = when {
            n in setOf(3, 5, 6, 9) -> 3
            n >= 7 -> 4
            else -> n.coerceAtLeast(1)
        }
        val sb = StringBuilder("<div class=\"letters\" style=\"grid-template-columns:repeat($columns,1fr)\">")
        for ((glyph, sound, word) in cards) {
            sb.append("<div class=\"lcard\"><div class=\"lglyph\">").append(Html.escape(glyph))
                .append("</div><div class=\"lsound\">").append(Inline.render(sound, fields))
                .append("</div><div class=\"lword\">").append(Inline.render(word, fields)).append("</div></div>")
        }
        return sb.append("</div>").toString()
    }

    // ---- schema -------------------------------------------------------------------------------

    private const val OPERATORS = "→←↔+=≠↓↑·"
    private val operatorSplit = Regex("\\s+([$OPERATORS])\\s+")

    private fun schema(content: String, fields: FieldWriter): String {
        val sb = StringBuilder("<div class=\"schema\">")
        for (line in lines(content)) {
            if (line.startsWith("#")) {
                sb.append("<div class=\"srow scap\">").append(Inline.render(line.trimStart('#', ' '), fields)).append("</div>")
                continue
            }
            sb.append("<div class=\"srow\">")
            val padded = " $line "
            var last = 0
            val tokens = ArrayList<String>()
            for (m in operatorSplit.findAll(padded)) {
                tokens += padded.substring(last, m.range.first)
                tokens += m.groupValues[1]
                last = m.range.last + 1
            }
            tokens += padded.substring(last)
            for (raw in tokens) {
                val t = raw.trim()
                if (t.isEmpty()) continue
                if (t.length == 1 && t[0] in OPERATORS) {
                    sb.append(if (t == "·") "<span class=\"sgap\"></span>" else "<span class=\"sop\">${Html.escape(t)}</span>")
                    continue
                }
                val sep = t.indexOf("//")
                var main = if (sep < 0) t else t.substring(0, sep).trim()
                val note = if (sep < 0) "" else t.substring(sep + 2).trim()
                var css = "snode"
                if (main.startsWith("!")) {
                    css += " hot"
                    main = main.substring(1)
                }
                sb.append("<span class=\"").append(css).append("\"><span>").append(Inline.render(main.trim(), fields)).append("</span>")
                if (note.isNotEmpty()) sb.append("<small>").append(Inline.render(note, fields)).append("</small>")
                sb.append("</span>")
            }
            sb.append("</div>")
        }
        return sb.append("</div>").toString()
    }

    // ---- clocks -------------------------------------------------------------------------------

    private val time = Regex("^(\\d{1,2})[:.](\\d{2})")

    private fun clocks(content: String, fields: FieldWriter): String {
        val sb = StringBuilder("<div class=\"clocks\">")
        for (line in lines(content)) {
            val (timeText, label) = cells(line, 2)
            val m = time.find(timeText) ?: continue
            sb.append("<div class=\"clk\">").append(clockSvg(m.groupValues[1].toInt(), m.groupValues[2].toInt()))
                .append("<div class=\"clkt\">").append(Html.escape(timeText)).append("</div><div class=\"clkl\">")
                .append(Inline.render(label, fields)).append("</div></div>")
        }
        return sb.append("</div>").toString()
    }

    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    private fun clockSvg(hours: Int, minutes: Int): String {
        val sb = StringBuilder("<svg viewBox=\"0 0 100 100\" class=\"clock\" role=\"img\" aria-label=\"")
            .append(String.format(Locale.ROOT, "%d:%02d", hours, minutes))
            .append("\"><circle cx=\"50\" cy=\"50\" r=\"46\" class=\"ck-face\"/>")
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            sb.append("<line x1=\"").append(f(50 + 38 * sin(a))).append("\" y1=\"").append(f(50 - 38 * cos(a)))
                .append("\" x2=\"").append(f(50 + 44 * sin(a))).append("\" y2=\"").append(f(50 - 44 * cos(a)))
                .append("\" class=\"ck-tick\" stroke-width=\"").append(if (i % 3 == 0) 3 else 1.5).append("\"/>")
        }
        for ((n, x, y) in listOf(Triple(12, 50, 21), Triple(3, 82, 54), Triple(6, 50, 87), Triple(9, 18, 54))) {
            sb.append("<text x=\"$x\" y=\"$y\" class=\"ck-num\" text-anchor=\"middle\">$n</text>")
        }
        val minuteAngle = Math.toRadians(minutes * 6.0)
        val hourAngle = Math.toRadians((hours % 12) * 30.0 + minutes * 0.5)
        sb.append("<line x1=\"50\" y1=\"50\" x2=\"").append(f(50 + 24 * sin(hourAngle))).append("\" y2=\"")
            .append(f(50 - 24 * cos(hourAngle))).append("\" class=\"ck-hour\"/>")
            .append("<line x1=\"50\" y1=\"50\" x2=\"").append(f(50 + 35 * sin(minuteAngle))).append("\" y2=\"")
            .append(f(50 - 35 * cos(minuteAngle))).append("\" class=\"ck-min\"/>")
            .append("<circle cx=\"50\" cy=\"50\" r=\"3\" class=\"ck-pin\"/></svg>")
        return sb.toString()
    }

    // ---- prepositions -------------------------------------------------------------------------

    private fun prepositions(content: String): String {
        val sb = StringBuilder("<div class=\"preps\">")
        for (line in lines(content)) {
            val (word, gloss) = cells(line, 2)
            if (word.isEmpty()) continue
            sb.append("<div class=\"prp\">").append(prepositionSvg(word)).append("<div class=\"prpk\">")
                .append(Html.escape(word)).append("</div><div class=\"prpg\">").append(Html.escape(gloss)).append("</div></div>")
        }
        return sb.append("</div>").toString()
    }

    private fun box(x: Int = 30, y: Int = 34, w: Int = 40, h: Int = 34) =
        "<rect x=\"$x\" y=\"$y\" width=\"$w\" height=\"$h\" rx=\"3\" class=\"pp-box\"/>"

    private fun ball(x: Int, y: Int) = "<circle cx=\"$x\" cy=\"$y\" r=\"9\" class=\"pp-ball\"/>"

    private fun prepositionSvg(word: String): String {
        val inner = when (word.lowercase(Locale.ROOT)) {
            "в" -> box() + ball(50, 52)
            "на" -> box() + ball(50, 24)
            "под" -> "<rect x=\"26\" y=\"26\" width=\"48\" height=\"8\" rx=\"2\" class=\"pp-box\"/>" +
                "<line x1=\"31\" y1=\"34\" x2=\"31\" y2=\"82\" class=\"pp-leg\"/><line x1=\"69\" y1=\"34\" x2=\"69\" y2=\"82\" class=\"pp-leg\"/>" +
                ball(50, 72)
            "над" -> box(y = 46) + ball(50, 20) + "<path d=\"M50 31v9\" class=\"pp-dash\"/>"
            "до" -> box(x = 18) + ball(74, 59)
            "пред" -> box(y = 26) + ball(50, 68)
            "зад" -> ball(50, 30) + box(y = 38)
            "между" -> box(8, 38, 26, 30) + box(66, 38, 26, 30) + ball(50, 59)
            "срещу" -> box(8, 38, 26, 30) + ball(80, 59) +
                "<path d=\"M40 56h24M58 51l6 5-6 5M46 51l-6 5 6 5\" class=\"pp-arrow\"/>"
            else -> box()
        }
        return "<svg viewBox=\"0 0 100 90\" class=\"prep\" aria-hidden=\"true\">" +
            "<line x1=\"6\" y1=\"82\" x2=\"94\" y2=\"82\" class=\"pp-ground\"/>$inner</svg>"
    }

    // ---- letter variants (lesson 6) ------------------------------------------------------------

    private fun variants(content: String): String {
        val letters = content.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val sb = StringBuilder("<div class=\"tw\"><table class=\"variants\"><tbody>")
        sb.append("<tr><th scope=\"row\">Print</th>")
        for (l in letters) sb.append("<td>").append(Html.escape(l)).append("</td>")
        sb.append("</tr><tr><th scope=\"row\">Bulgarian style</th>")
        for (l in letters) sb.append("<td>").append(shape(l, LetterShapes.bulgarian, LetterShapes.BULGARIAN_HEIGHT)).append("</td>")
        sb.append("</tr><tr><th scope=\"row\">Italic</th>")
        for (l in letters) sb.append("<td>").append(shape(l, LetterShapes.italic, LetterShapes.ITALIC_HEIGHT)).append("</td>")
        return sb.append("</tr></tbody></table></div>").toString()
    }

    private fun shape(letter: String, shapes: Map<Char, LetterShape>, height: Int): String {
        val s = letter.singleOrNull()?.let { shapes[it] } ?: return Html.escape(letter)
        return "<svg class=\"glyph\" viewBox=\"0 0 ${s.advance} $height\" role=\"img\" aria-label=\"${Html.escape(letter)}\">" +
            "<path d=\"${s.path}\"/></svg>"
    }
}
