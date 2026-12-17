package tn.smartrh.core.payroll.conformity

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.export.Cell
import tn.smartrh.core.export.PdfWriter
import tn.smartrh.core.export.XlsxWriter
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.util.Ids
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

@Serializable
enum class RefColumn { GAIN, RETENUE, TOTAL }

/** Ligne d'un bulletin original (saisie à partir du papier). */
@Serializable
data class ReferenceLine(
    val code: String,
    val label: String,
    @Contextual val quantity: BigDecimal? = null,
    @Contextual val amount: BigDecimal,
    val column: RefColumn = RefColumn.GAIN,
)

/** Bulletin original de l'entreprise, conservé pour les tests de conformité. Données personnelles à ne pas saisir ici. */
@Serializable
data class ReferencePayslip(
    val id: String = Ids.new(),
    val label: String,
    val employeeId: String? = null,
    @Contextual val month: YearMonth,
    @Contextual val hourlyRate: BigDecimal? = null,
    val lines: List<ReferenceLine>,
    val notes: String = "",
)

enum class RowStatus(val label: String) { IDENTIQUE("Identique"), ECART("Écart"), ABSENTE_GENEREE("Absente du bulletin généré"), ABSENTE_REFERENCE("Absente de l'original") }

data class ConformityRow(
    val code: String,
    val label: String,
    val refQty: BigDecimal?,
    val genQty: BigDecimal?,
    val refAmount: BigDecimal?,
    val genAmount: BigDecimal?,
    val status: RowStatus,
    val explanation: String,
) { val diff: BigDecimal? get() = if (refAmount != null && genAmount != null) genAmount - refAmount else null }

data class ConformityReport(val title: String, val month: YearMonth, val rows: List<ConformityRow>) {
    val identical get() = rows.count { it.status == RowStatus.IDENTIQUE }
    val differences get() = rows.filter { it.status != RowStatus.IDENTIQUE }
    val conform get() = differences.isEmpty()
    val netDiff get() = rows.firstOrNull { it.code == "NET_A_PAYER" }?.diff
}

/**
 * Compare un bulletin original et le bulletin généré, rubrique par rubrique et montant par montant,
 * et explique chaque écart (quantité, taux implicite, rubrique manquante, report d'un écart amont, saisie manuelle).
 */
object ConformityChecker {
    /** Codes des totaux et cotisations, communs à tous les profils. */
    val TOTAL_CODES = listOf("BRUT", "CNSS", "IMPOSABLE", "IRPP", "CSS", "NET", "NET_A_PAYER")
    /** Montants entièrement déduits des lignes précédentes. */
    private val DERIVED = setOf("BRUT", "CNSS", "IMPOSABLE", "NET", "NET_A_PAYER")

    fun compare(ref: ReferencePayslip, gen: Payslip, title: String = ref.label): ConformityReport {
        val rows = mutableListOf<ConformityRow>()
        val genLines = gen.lines.filter { it.kind != LineKind.INFO && it.kind != LineKind.PATRONAL }
        val upstreamDiffs = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val refCounts = ref.lines.groupingBy { it.code }.eachCount()
        val extras = genLines.groupBy { it.code }.flatMap { (code, list) -> list.takeLast((list.size - (refCounts[code] ?: 0)).coerceAtLeast(0)) }
        extras.filter { it.code !in DERIVED }.forEach { upstreamDiffs += "${it.label} (absente de l'original)" }

        // Rubriques de l'original, dans son ordre
        for (r in ref.lines) {
            val g = genLines.filter { it.code == r.code && it.code !in seen }.let { list ->
                // Codes répétés (ex. deux prêts « 02 ») : appariement par montant puis par ordre
                list.firstOrNull { it.amount.compareTo(r.amount) == 0 } ?: list.firstOrNull()
            }
            if (g == null) {
                rows += ConformityRow(r.code, r.label, r.quantity, null, r.amount, null, RowStatus.ABSENTE_GENEREE,
                    "Rubrique non produite par le calcul : l'ajouter au profil de paie, saisir sa quantité ou son montant du mois.")
                if (r.code !in DERIVED) upstreamDiffs += r.label
                continue
            }
            if (genLines.count { it.code == r.code } <= 1) seen += r.code
            val same = g.amount.compareTo(r.amount) == 0 && (r.quantity == null || g.quantity == null || g.quantity.compareTo(r.quantity) == 0)
            val expl = if (same) "Montant identique" + (g.explanation.takeIf { it.isNotBlank() }?.let { " — $it" } ?: "")
            else explain(r, g.quantity, g.amount, g.explanation, gen, upstreamDiffs)
            rows += ConformityRow(r.code, r.label, r.quantity, g.quantity, r.amount, g.amount, if (same) RowStatus.IDENTIQUE else RowStatus.ECART, expl)
            if (!same && r.code !in DERIVED) upstreamDiffs += r.label
        }
        // Rubriques calculées absentes de l'original
        extras.forEach { g ->
            rows += ConformityRow(g.code, g.label, null, g.quantity, null, g.amount, RowStatus.ABSENTE_REFERENCE,
                "Rubrique calculée mais absente de l'original : vérifier les données du mois (pointage, jours fériés, saisie) ou désactiver la rubrique." +
                    (g.explanation.takeIf { it.isNotBlank() }?.let { " Calcul : $it" } ?: ""))
        }
        return ConformityReport(title, ref.month, rows)
    }

    private fun explain(r: ReferenceLine, gq: BigDecimal?, ga: BigDecimal, gExpl: String, gen: Payslip, upstream: List<String>): String {
        val d = (ga - r.amount).setScale(3, RoundingMode.HALF_UP)
        val parts = mutableListOf("Écart ${sign(d)} DT")
        when {
            r.code in DERIVED && upstream.isNotEmpty() ->
                parts += "conséquence des écarts sur : ${upstream.joinToString()}"
            r.code == "IRPP" || r.code == "CSS" ->
                parts += "méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls " +
                    "de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : $gExpl"
            r.quantity != null && gq != null && gq.compareTo(r.quantity) != 0 ->
                parts += "quantité différente (${r.quantity.toPlainString()} sur l'original, ${gq.toPlainString()} calculée) : vérifier le pointage ou saisir la quantité"
            r.quantity != null && r.quantity.signum() != 0 && gq != null -> {
                val implied = r.amount.divide(r.quantity, 4, RoundingMode.HALF_UP)
                val calc = ga.divide(gq, 4, RoundingMode.HALF_UP)
                parts += "même quantité ; taux implicite de l'original ${implied.toPlainString()} / h contre ${calc.toPlainString()} / h calculé : vérifier le pourcentage de la rubrique ou le taux horaire (${gen.hourlyRate.toPlainString()})"
            }
            else -> parts += "montant fixe ou saisi différent : mettre à jour le montant de la rubrique ou la saisie du mois"
        }
        if (gExpl.contains("repris", ignoreCase = true)) parts += "montant repris manuellement"
        return parts.joinToString(" ; ")
    }

    private fun sign(d: BigDecimal) = (if (d.signum() > 0) "+" else "") + d.toPlainString().replace('.', ',')

    // ------------------------------------------------------------------ Rapports
    private fun a(v: BigDecimal?) = v?.setScale(3, RoundingMode.HALF_UP)?.toPlainString()?.replace('.', ',') ?: "—"
    private fun q(v: BigDecimal?) = v?.stripTrailingZeros()?.toPlainString()?.replace('.', ',') ?: ""

    fun markdown(reports: List<ConformityReport>, intro: String = ""): String = buildString {
        appendLine("# Rapport de conformité — bulletins originaux vs bulletins générés")
        appendLine()
        if (intro.isNotBlank()) { appendLine(intro); appendLine() }
        appendLine("| Comparaison | Rubriques identiques | Écarts | Écart sur le net à payer |")
        appendLine("|---|---|---|---|")
        reports.forEach { appendLine("| ${it.title} | ${it.identical} / ${it.rows.size} | ${it.differences.size} | ${a(it.netDiff)} |") }
        reports.forEach { r ->
            appendLine(); appendLine("## ${r.title}"); appendLine()
            appendLine("| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |")
            appendLine("|---|---|---|---|---|---|---|---|")
            r.rows.forEach { appendLine("| ${it.code} | ${it.label} | ${q(it.refQty)} | ${q(it.genQty)} | ${a(it.refAmount)} | ${a(it.genAmount)} | ${a(it.diff)} | ${it.status.label} |") }
            if (r.differences.isNotEmpty()) {
                appendLine(); appendLine("**Explication des écarts**"); appendLine()
                r.differences.forEach { appendLine("- **${it.label}** : ${it.explanation}") }
            }
        }
    }

    fun xlsx(reports: List<ConformityReport>): ByteArray {
        val sheets = mutableListOf<tn.smartrh.core.export.Sheet>()
        val sum = mutableListOf(listOf<Cell>(Cell.Text("Comparaison", true), Cell.Text("Identiques", true), Cell.Text("Rubriques", true), Cell.Text("Écarts", true), Cell.Text("Écart net à payer", true)))
        reports.forEach { sum += listOf(Cell.Text(it.title), XlsxWriter.i(it.identical), XlsxWriter.i(it.rows.size), XlsxWriter.i(it.differences.size), it.netDiff?.let { d -> Cell.Num(d) } ?: Cell.Empty) }
        sheets += tn.smartrh.core.export.Sheet("Synthèse", sum, listOf(40.0, 12.0, 12.0, 10.0, 18.0))
        reports.forEachIndexed { i, r ->
            val rows = mutableListOf<List<Cell>>(listOf("Code", "Rubrique", "Qté originale", "Qté générée", "Montant original", "Montant généré", "Écart", "Statut", "Explication").map { Cell.Text(it, true) })
            r.rows.forEach { x ->
                rows += listOf(Cell.Text(x.code), Cell.Text(x.label), x.refQty?.let { Cell.Num(it, tn.smartrh.core.export.NumStyle.DECIMAL2) } ?: Cell.Empty, x.genQty?.let { Cell.Num(it, tn.smartrh.core.export.NumStyle.DECIMAL2) } ?: Cell.Empty,
                    x.refAmount?.let { Cell.Num(it) } ?: Cell.Empty, x.genAmount?.let { Cell.Num(it) } ?: Cell.Empty, x.diff?.let { Cell.Num(it) } ?: Cell.Empty,
                    Cell.Text(x.status.label), Cell.Text(x.explanation))
            }
            sheets += tn.smartrh.core.export.Sheet("Fiche ${i + 1}", rows, listOf(14.0, 26.0, 11.0, 11.0, 14.0, 14.0, 10.0, 16.0, 90.0))
        }
        return XlsxWriter.write(sheets)
    }

    fun pdf(reports: List<ConformityReport>, intro: String = ""): ByteArray {
        val pdf = PdfWriter().apply { title = "Rapport de conformité" }
        var y = 50f
        pdf.text(40f, y, "Rapport de conformité — bulletins originaux vs générés", 14f, true); y += 18f
        if (intro.isNotBlank()) y = pdf.paragraph(40f, y, 515f, intro, 8.5f) + 4f
        reports.forEach { r ->
            if (y > 640f) { pdf.newPage(); y = 50f }
            y += 10f
            pdf.text(40f, y, r.title, 11f, true)
            pdf.textRight(555f, y, "${r.identical}/${r.rows.size} identiques — écart net à payer ${a(r.netDiff)}", 8.5f); y += 8f
            val cols = floatArrayOf(40f, 210f, 265f, 320f, 390f, 460f, 555f)
            pdf.rect(40f, y, 515f, 14f, fillGray = 0.9f)
            listOf("Rubrique", "Qté orig.", "Qté gén.", "Original", "Généré", "Écart").forEachIndexed { i, hd ->
                if (i == 0) pdf.text(44f, y + 10f, hd, 8f, true) else pdf.textRight(cols[i + 1] - 4f, y + 10f, hd, 8f, true)
            }
            y += 14f
            r.rows.forEach { x ->
                if (y > 790f) { pdf.newPage(); y = 50f }
                val bad = x.status != RowStatus.IDENTIQUE
                if (bad) pdf.rect(40f, y, 515f, 12f, fillGray = 0.94f, stroke = false)
                pdf.text(44f, y + 9f, x.label.take(34), 8f, bad)
                pdf.textRight(cols[2] - 4f, y + 9f, q(x.refQty), 8f); pdf.textRight(cols[3] - 4f, y + 9f, q(x.genQty), 8f)
                pdf.textRight(cols[4] - 4f, y + 9f, a(x.refAmount), 8f); pdf.textRight(cols[5] - 4f, y + 9f, a(x.genAmount), 8f)
                pdf.textRight(cols[6] - 4f, y + 9f, if (bad) a(x.diff) else "0", 8f, bad)
                y += 12f
            }
            if (r.differences.isNotEmpty()) {
                y += 4f
                r.differences.forEach { x ->
                    if (y > 780f) { pdf.newPage(); y = 50f }
                    y = pdf.paragraph(44f, y + 8f, 505f, "• ${x.label} : ${x.explanation}", 7.5f) - 4f
                }
            }
        }
        return pdf.toBytes()
    }
}
