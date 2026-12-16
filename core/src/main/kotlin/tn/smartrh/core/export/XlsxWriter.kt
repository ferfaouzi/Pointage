package tn.smartrh.core.export

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed class Cell {
    data class Text(val v: String, val bold: Boolean = false) : Cell()
    data class Num(val v: BigDecimal, val style: NumStyle = NumStyle.MONEY, val bold: Boolean = false) : Cell()
    object Empty : Cell()
}

enum class NumStyle { MONEY, DECIMAL2, INTEGER, PERCENT }

data class Sheet(val name: String, val rows: List<List<Cell>>, val columnWidths: List<Double> = emptyList(), val freezeHeader: Boolean = true)

/** Écrit un classeur Excel (.xlsx, Office Open XML) sans dépendance externe. */
object XlsxWriter {
    fun t(s: String?, bold: Boolean = false): Cell = if (s == null) Cell.Empty else Cell.Text(s, bold)
    fun m(v: BigDecimal?, bold: Boolean = false): Cell = if (v == null) Cell.Empty else Cell.Num(v, NumStyle.MONEY, bold)
    fun d2(v: BigDecimal?): Cell = if (v == null) Cell.Empty else Cell.Num(v, NumStyle.DECIMAL2)
    fun i(v: Number): Cell = Cell.Num(BigDecimal(v.toString()), NumStyle.INTEGER)

    fun write(sheets: List<Sheet>): ByteArray {
        require(sheets.isNotEmpty())
        val names = sheets.mapIndexed { idx, s -> safeName(s.name, idx) }
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(path: String, content: String) { z.putNextEntry(ZipEntry(path)); z.write(content.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>${
                sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" }
            }</Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${
                names.mapIndexed { i, n -> """<sheet name="${esc(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("")
            }</sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${
                sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" }
            }<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
        return bos.toByteArray()
    }

    // Styles : 0 normal, 1 gras, 2 montant 0.000, 3 décimal 0.00, 4 entier, 5 pourcentage, 6 montant gras
    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="3"><numFmt numFmtId="164" formatCode="#,##0.000"/><numFmt numFmtId="165" formatCode="#,##0.00"/><numFmt numFmtId="166" formatCode="0.00&quot; %&quot;"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="7"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="1" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="164" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

    private fun sheetXml(s: Sheet): String {
        val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (s.freezeHeader && s.rows.size > 1) sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        if (s.columnWidths.isNotEmpty()) {
            sb.append("<cols>")
            s.columnWidths.forEachIndexed { i, w -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
            sb.append("</cols>")
        }
        sb.append("<sheetData>")
        s.rows.forEachIndexed { r, row ->
            sb.append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, cell ->
                val ref = colName(c) + (r + 1)
                when (cell) {
                    is Cell.Text -> sb.append("""<c r="$ref" t="inlineStr"${if (cell.bold) " s=\"1\"" else ""}><is><t xml:space="preserve">${esc(cell.v)}</t></is></c>""")
                    is Cell.Num -> {
                        val st = when (cell.style) { NumStyle.MONEY -> if (cell.bold) 6 else 2; NumStyle.DECIMAL2 -> 3; NumStyle.INTEGER -> 4; NumStyle.PERCENT -> 5 }
                        sb.append("""<c r="$ref" s="$st"><v>${cell.v.toPlainString()}</v></c>""")
                    }
                    Cell.Empty -> {}
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun colName(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val m = (n - 1) % 26; sb.insert(0, ('A' + m)); n = (n - 1) / 26 }; return sb.toString() }

    private fun safeName(n: String, idx: Int): String {
        val clean = n.replace(Regex("[\\\\/?*\\[\\]:]"), "-").take(31)
        return clean.ifBlank { "Feuille${idx + 1}" }
    }

    private fun esc(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c.code < 0x20 && c != '\n' && c != '\t' && c != '\r' -> {}
            else -> append(c)
        }
    }
}

object CsvWriter {
    fun write(rows: List<List<String>>, sep: Char = ';'): ByteArray {
        val sb = StringBuilder("﻿")
        rows.forEach { r -> sb.append(r.joinToString(sep.toString()) { v -> if (v.contains(sep) || v.contains('"') || v.contains('\n')) "\"" + v.replace("\"", "\"\"") + "\"" else v }).append("\r\n") }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}
