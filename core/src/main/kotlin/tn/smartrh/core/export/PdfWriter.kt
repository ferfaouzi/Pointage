package tn.smartrh.core.export

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * Générateur PDF autonome (PDF 1.4, polices standard Helvetica, encodage WinAnsi) :
 * aucune dépendance externe, fonctionne à l'identique sur Android et sur serveur, et testable sur JVM.
 * Coordonnées en points, origine en HAUT à gauche (converties en interne).
 */
class PdfWriter(val pageWidth: Float = 595f, val pageHeight: Float = 842f) {
    private val pages = mutableListOf<StringBuilder>()
    private var cur = StringBuilder()
    var title: String = ""

    init { newPage() }

    fun newPage() {
        cur = StringBuilder(); pages += cur
    }

    val pageCount get() = pages.size

    private fun y(top: Float) = pageHeight - top
    private fun n(v: Float) = String.format(java.util.Locale.US, "%.2f", v)

    fun text(x: Float, top: Float, s: String, size: Float = 10f, bold: Boolean = false, gray: Float = 0f) {
        cur.append("BT /${if (bold) "F2" else "F1"} ${n(size)} Tf ${n(gray)} g ${n(x)} ${n(y(top))} Td (${escape(s)}) Tj ET 0 g\n")
    }

    fun textRight(xRight: Float, top: Float, s: String, size: Float = 10f, bold: Boolean = false) =
        text(xRight - width(s, size, bold), top, s, size, bold)

    fun textCenter(xCenter: Float, top: Float, s: String, size: Float = 10f, bold: Boolean = false) =
        text(xCenter - width(s, size, bold) / 2, top, s, size, bold)

    /** Texte avec retour à la ligne automatique ; retourne la position verticale suivante. */
    fun paragraph(x: Float, top: Float, maxWidth: Float, s: String, size: Float = 10f, bold: Boolean = false, leading: Float = size * 1.4f): Float {
        var t = top
        for (para in s.split("\n")) {
            var line = ""
            for (word in para.split(" ")) {
                val cand = if (line.isEmpty()) word else "$line $word"
                if (width(cand, size, bold) > maxWidth && line.isNotEmpty()) { text(x, t, line, size, bold); t += leading; line = word } else line = cand
            }
            text(x, t, line, size, bold); t += leading
        }
        return t
    }

    fun line(x1: Float, top1: Float, x2: Float, top2: Float, width: Float = 0.5f) {
        cur.append("${n(width)} w ${n(x1)} ${n(y(top1))} m ${n(x2)} ${n(y(top2))} l S\n")
    }

    fun rect(x: Float, top: Float, w: Float, h: Float, fillGray: Float? = null, stroke: Boolean = true) {
        val op = when { fillGray != null && stroke -> "B"; fillGray != null -> "f"; else -> "S" }
        cur.append("${if (fillGray != null) "${n(fillGray)} g " else ""}0.5 w ${n(x)} ${n(y(top + h))} ${n(w)} ${n(h)} re $op 0 g\n")
    }

    fun toBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun w(s: String) = out.write(s.toByteArray(CP1252))
        fun obj(body: String) { offsets += out.size(); w("${offsets.size} 0 obj\n$body\nendobj\n") }
        w("%PDF-1.4\n%âãÏÓ\n")
        // 1 catalog, 2 pages, 3 font F1, 4 font F2, 5 info, then (content, page) pairs
        val n = pages.size
        val pageObjIds = (0 until n).map { 6 + it * 2 + 1 }
        obj("<< /Type /Catalog /Pages 2 0 R >>")
        obj("<< /Type /Pages /Kids [${pageObjIds.joinToString(" ") { "$it 0 R" }}] /Count $n >>")
        obj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
        obj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
        obj("<< /Title (${escape(title)}) /Producer (Smart RH & Payroll 2027) >>")
        for ((i, p) in pages.withIndex()) {
            val content = p.toString().toByteArray(CP1252)
            offsets += out.size()
            w("${offsets.size} 0 obj\n<< /Length ${content.size} >>\nstream\n"); out.write(content); w("\nendstream\nendobj\n")
            obj("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(pageWidth)} ${n(pageHeight)}] " +
                "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents ${6 + i * 2} 0 R >>")
        }
        val xref = out.size()
        w("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { w(String.format("%010d 00000 n \n", it)) }
        w("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R /Info 5 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    companion object {
        val CP1252: Charset = Charset.forName("windows-1252")
        private val replacements = mapOf('→' to "->", '←' to "<-", '−' to "-", '≥' to ">=", '≤' to "<=", '✓' to "v", '•' to "•", ' ' to " ", ' ' to " ")

        fun sanitize(s: String): String {
            val sb = StringBuilder()
            val enc = CP1252.newEncoder()
            for (c in s) {
                val r = replacements[c]
                when {
                    r != null && enc.canEncode(r) -> sb.append(r)
                    enc.canEncode(c) -> sb.append(c)
                    else -> sb.append('?')
                }
            }
            return sb.toString()
        }

        fun escape(s: String): String = sanitize(s).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

        private val helv = intArrayOf(
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556,
            278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667,
            611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556, 333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833,
            556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
        )

        fun width(s: String, size: Float, bold: Boolean = false): Float {
            var t = 0
            for (c in sanitize(s)) t += if (c.code in 32..126) helv[c.code - 32] else if (c in "éèêàâùûîôç") 556 else 600
            return t * size / 1000f * (if (bold) 1.06f else 1f)
        }
    }
}
