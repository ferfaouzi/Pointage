package tn.smartrh.core.docs

import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.CompanyProfile
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.export.Cell
import tn.smartrh.core.export.CsvWriter
import tn.smartrh.core.export.PdfWriter
import tn.smartrh.core.export.Sheet
import tn.smartrh.core.export.XlsxWriter
import tn.smartrh.core.export.XlsxWriter.d2
import tn.smartrh.core.export.XlsxWriter.i
import tn.smartrh.core.export.XlsxWriter.m
import tn.smartrh.core.export.XlsxWriter.t
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.PayslipStatus
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.Money.format as f
import tn.smartrh.core.util.sumMoney
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FR = Locale.FRANCE
private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private fun monthLabel(m: YearMonth) = m.month.getDisplayName(java.time.format.TextStyle.FULL, FR).replaceFirstChar { it.uppercase() } + " " + m.year
private fun LocalDate.fr() = format(DATE)
private fun v(s: String) = s.ifBlank { "[à renseigner]" }

/** Comptes de l'export comptable : proposition à faire valider par l'expert-comptable de l'entreprise. */
@Serializable
data class AccountingConfig(
    val journalCode: String = "PAIE",
    val salaries: String = "640",
    val employerCharges: String = "647",
    val netDue: String = "421",
    val advances: String = "425",
    val cnss: String = "453",
    val taxWithheld: String = "436",
    val loans: String = "2752",
    val validatedByAccountant: Boolean = false,
)

object DocumentGenerator {

    private fun header(pdf: PdfWriter, c: CompanyProfile, title: String): Float {
        pdf.text(40f, 50f, v(c.name), 14f, true)
        pdf.text(40f, 66f, listOf(c.legalForm, c.address, c.city).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { "[adresse à renseigner]" }, 9f)
        pdf.text(40f, 78f, "Matricule fiscal : ${v(c.taxId)}    N° employeur CNSS : ${v(c.cnssEmployerNumber)}", 9f)
        pdf.line(40f, 88f, 555f, 88f, 1f)
        pdf.textCenter(297f, 115f, title, 15f, true)
        return 140f
    }

    private fun footer(pdf: PdfWriter, text: String) {
        pdf.line(40f, 800f, 555f, 800f)
        pdf.text(40f, 812f, text, 7f, gray = 0.4f)
    }

    // ------------------------------------------------------------------ Bulletin de paie
    fun payslipPdf(p: Payslip, e: Employee, c: CompanyProfile): ByteArray {
        val pdf = PdfWriter().apply { title = "Bulletin de paie ${p.matricule} ${p.month}" }
        var y = header(pdf, c, "BULLETIN DE PAIE — ${monthLabel(p.month).uppercase(FR)}")
        if (p.status == PayslipStatus.SIMULATION) pdf.textCenter(297f, y - 8f, "SIMULATION — DOCUMENT NON VALIDÉ", 10f, true)
        y += 6f
        pdf.rect(40f, y, 515f, 76f)
        pdf.text(48f, y + 14f, "Matricule : ${p.matricule}", 9f); pdf.text(300f, y + 14f, "Nom et prénom : ${p.employeeName}", 9f, true)
        pdf.text(48f, y + 28f, "CIN : ${v(e.cin)}", 9f); pdf.text(300f, y + 28f, "N° CNSS : ${v(e.cnssNumber)}", 9f)
        pdf.text(48f, y + 42f, "Position : ${p.positionLabel}", 9f)
        pdf.text(48f, y + 56f, "Embauche : ${e.hireDate.fr()} — Ancienneté : ${p.seniorityYears} an(s) — ${p.regimeLabel}", 9f)
        pdf.text(48f, y + 70f, "Situation familiale : ${if (e.headOfFamily) "chef de famille" else "—"}, ${e.dependentChildren} enfant(s) à charge", 9f)
        y += 92f
        val cols = floatArrayOf(40f, 230f, 300f, 370f, 430f, 495f, 555f)
        pdf.rect(40f, y, 515f, 16f, fillGray = 0.88f)
        listOf("Rubrique", "Nombre", "Base", "Taux", "Gains", "Retenues").forEachIndexed { idx, h ->
            if (idx == 0) pdf.text(cols[0] + 4, y + 11f, h, 8.5f, true) else pdf.textRight(cols[idx + 1] - 4, y + 11f, h, 8.5f, true)
        }
        y += 16f
        for (l in p.lines.filter { it.kind == LineKind.GAIN || it.kind == LineKind.RETENUE_SALARIALE || it.kind == LineKind.RETENUE_DIVERSE || it.code in setOf("BRUT", "NET") }) {
            if (y > 700f) { footer(pdf, "Suite page suivante"); pdf.newPage(); y = 50f }
            val bold = l.kind == LineKind.TOTAL
            if (bold) pdf.rect(40f, y, 515f, 14f, fillGray = 0.95f, stroke = false)
            pdf.text(cols[0] + 4, y + 10f, l.label, 8.5f, bold)
            l.quantity?.let { pdf.textRight(cols[2] - 4, y + 10f, it.stripTrailingZeros().toPlainString(), 8.5f) }
            l.base?.let { pdf.textRight(cols[3] - 4, y + 10f, f(it), 8.5f) }
            l.rate?.let { pdf.textRight(cols[4] - 4, y + 10f, it.stripTrailingZeros().toPlainString() + " %", 8.5f) }
            when (l.kind) {
                LineKind.GAIN, LineKind.TOTAL -> pdf.textRight(cols[5] - 4, y + 10f, f(l.amount), 8.5f, bold)
                else -> pdf.textRight(cols[6] - 4, y + 10f, f(l.amount), 8.5f)
            }
            y += 14f
        }
        pdf.line(40f, y + 2f, 555f, y + 2f)
        y += 18f
        pdf.rect(330f, y, 225f, 24f, fillGray = 0.85f)
        pdf.text(338f, y + 16f, "NET À PAYER", 11f, true)
        pdf.textRight(549f, y + 16f, "${f(p.netToPay)} DT", 11f, true)
        pdf.text(40f, y + 10f, "Brut : ${f(p.gross)}   Imposable : ${f(p.taxableMonthly)}", 8.5f)
        pdf.text(40f, y + 22f, "Coût employeur : ${f(p.totalCost)} (charges ${f(p.employerCharges)})", 8.5f)
        y += 44f
        p.hours?.let { h ->
            pdf.text(40f, y, "Temps : ${h.workedDays} j, normales ${Money.formatHours(h.normalMinutes)}, HS ${Money.formatHours(h.overtimeMinutes)}, " +
                "nuit ${Money.formatHours(h.nightMinutesTotal)}, férié ${Money.formatHours(h.holidayMinutes)}, retards ${h.lateCount}", 8f)
            y += 14f
        }
        pdf.paragraph(40f, y, 515f, "Règles appliquées : " + p.rulesUsed.values.joinToString(", ") { it.substringBefore('|') }, 6.5f)
        footer(pdf, "Statut : ${p.status.label}${p.validatedBy?.let { " par $it le ${p.validatedAt?.toLocalDate()?.fr()}" } ?: ""}" +
            (if (p.hash.isNotBlank()) " — Empreinte ${p.hash.take(16)}" else "") + " — Smart RH & Payroll 2027")
        return pdf.toBytes()
    }

    // ------------------------------------------------------------------ Attestations
    private fun letter(c: CompanyProfile, title: String, body: String, at: LocalDate, ref: String): ByteArray {
        val pdf = PdfWriter().apply { this.title = title }
        var y = header(pdf, c, title.uppercase(FR))
        pdf.textRight(555f, y, "Réf. : $ref", 9f)
        y += 30f
        y = pdf.paragraph(60f, y, 475f, body, 11f, leading = 17f)
        y += 20f
        pdf.text(330f, y, "Fait à ${v(c.city)}, le ${at.fr()}", 10.5f)
        pdf.text(330f, y + 20f, v(c.signatoryName), 10.5f, true)
        pdf.text(330f, y + 34f, v(c.signatoryTitle), 10f)
        pdf.text(330f, y + 54f, "Signature et cachet", 9f, gray = 0.4f)
        footer(pdf, "Document généré par Smart RH & Payroll 2027 — à signer pour être valable")
        return pdf.toBytes()
    }

    private fun civ(e: Employee) = "M./Mme ${e.lastName.uppercase(FR)} ${e.firstName}"

    fun attestationTravail(e: Employee, c: CompanyProfile, positionTitle: String, at: LocalDate, ref: String): ByteArray {
        val still = e.exitDate == null || e.exitDate.isAfter(at)
        val body = "Nous soussignés, ${v(c.name)}, attestons que ${civ(e)}, titulaire de la CIN n° ${v(e.cin)}, " +
            (if (still) "est employé(e) au sein de notre entreprise depuis le ${e.hireDate.fr()} " else "a été employé(e) au sein de notre entreprise du ${e.hireDate.fr()} au ${e.exitDate!!.fr()} ") +
            "en qualité de $positionTitle, sous contrat ${e.contractType.label}.\n\nLa présente attestation est délivrée à l'intéressé(e) pour servir et valoir ce que de droit."
        return letter(c, "Attestation de travail", body, at, ref)
    }

    fun attestationSalaire(e: Employee, c: CompanyProfile, positionTitle: String, slips: List<Payslip>, at: LocalDate, ref: String): ByteArray {
        val valid = slips.filter { it.status != PayslipStatus.SIMULATION }.sortedBy { it.month }
        val sb = StringBuilder("Nous soussignés, ${v(c.name)}, attestons que ${civ(e)}, CIN n° ${v(e.cin)}, employé(e) depuis le ${e.hireDate.fr()} en qualité de $positionTitle, a perçu les rémunérations suivantes :\n\n")
        valid.forEach { sb.append("• ${monthLabel(it.month)} : brut ${f(it.gross)} DT — net à payer ${f(it.netToPay)} DT\n") }
        if (valid.isNotEmpty()) {
            sb.append("\nTotal brut : ${f(valid.map { it.gross }.sumMoney())} DT — Total net : ${f(valid.map { it.netToPay }.sumMoney())} DT.\n")
            sb.append("Salaire brut mensuel moyen : ${f(valid.map { it.gross }.sumMoney().divide(BigDecimal(valid.size), 3, java.math.RoundingMode.HALF_UP))} DT.\n")
        } else sb.append("Aucun bulletin validé sur la période demandée.\n")
        sb.append("\nLa présente attestation est délivrée à l'intéressé(e) pour servir et valoir ce que de droit.")
        return letter(c, "Attestation de salaire", sb.toString(), at, ref)
    }

    fun certificatPresence(e: Employee, c: CompanyProfile, from: LocalDate, to: LocalDate, workedDays: Int, at: LocalDate, ref: String): ByteArray {
        val body = "Nous soussignés, ${v(c.name)}, certifions que ${civ(e)}, matricule ${e.matricule}, CIN n° ${v(e.cin)}, " +
            "a été présent(e) à son poste de travail pendant $workedDays jour(s) sur la période du ${from.fr()} au ${to.fr()}, " +
            "selon les relevés de pointage validés.\n\nLe présent certificat est délivré pour servir et valoir ce que de droit."
        return letter(c, "Certificat de présence", body, at, ref)
    }

    // ------------------------------------------------------------------ États mensuels
    private val etatHeader = listOf("Matricule", "Nom et prénom", "Position", "Salaire de base", "HS", "Primes/indemnités", "Brut", "Cotisable",
        "CNSS sal.", "Imposable", "IRPP", "CSS", "Net", "Avances/prêts", "Net à payer", "Charges patronales", "Coût total", "Statut")

    private fun etatRow(p: Payslip): List<Cell> {
        val hs = p.lines.filter { it.code in setOf("HS_JOUR", "HS_NUIT", "H_REPOS", "H_FERIE", "PRIME_NUIT") }.map { it.amount }.sumMoney()
        val primes = (p.gross - p.lines.filter { it.code in setOf("SALAIRE_BASE", "ABSENCE", "HS_JOUR", "HS_NUIT", "H_REPOS", "H_FERIE", "PRIME_NUIT") }.map { it.amount }.sumMoney())
        return listOf(t(p.matricule), t(p.employeeName), t(p.positionLabel), m(p.baseSalary), m(hs), m(primes), m(p.gross), m(p.cotisableBase), m(p.cnssEmployee),
            m(p.taxableMonthly), m(p.irpp), m(p.css), m(p.net), m(p.otherDeductions), m(p.netToPay), m(p.employerCharges), m(p.totalCost), t(p.status.label))
    }

    private fun totalsRow(slips: List<Payslip>): List<Cell> {
        fun s(sel: (Payslip) -> BigDecimal) = m(slips.map(sel).sumMoney(), true)
        return listOf(t("TOTAL", true), t("${slips.size} salarié(s)", true), Cell.Empty, s { it.baseSalary }, Cell.Empty, Cell.Empty, s { it.gross }, s { it.cotisableBase },
            s { it.cnssEmployee }, s { it.taxableMonthly }, s { it.irpp }, s { it.css }, s { it.net }, s { it.otherDeductions }, s { it.netToPay }, s { it.employerCharges }, s { it.totalCost })
    }

    fun etatMensuelXlsx(month: YearMonth, slips: List<Payslip>, c: CompanyProfile): ByteArray {
        val sorted = slips.sortedBy { it.matricule }
        val rows = mutableListOf<List<Cell>>(etatHeader.map { t(it, true) })
        sorted.forEach { rows += etatRow(it) }
        rows += totalsRow(sorted)
        val info = listOf(
            listOf(t("Entreprise", true), t(v(c.name))), listOf(t("Période", true), t(monthLabel(month))),
            listOf(t("Bulletins", true), i(sorted.size)), listOf(t("Généré le", true), t(LocalDate.now().fr())),
        )
        return XlsxWriter.write(listOf(Sheet("État ${month}", rows, listOf(11.0, 26.0, 30.0) + List(15) { 14.0 }), Sheet("Informations", info, listOf(18.0, 40.0), false)))
    }

    fun etatMensuelPdf(month: YearMonth, slips: List<Payslip>, c: CompanyProfile): ByteArray {
        val pdf = PdfWriter(842f, 595f).apply { title = "État des salaires $month" }
        pdf.text(30f, 40f, v(c.name), 13f, true)
        pdf.textCenter(421f, 40f, "ÉTAT MENSUEL DES SALAIRES — ${monthLabel(month).uppercase(FR)}", 13f, true)
        val cols = listOf("Matr." to 45f, "Nom et prénom" to 140f, "Base" to 65f, "Brut" to 65f, "CNSS" to 60f, "Imposable" to 65f, "IRPP" to 55f, "CSS" to 45f,
            "Net" to 65f, "Retenues" to 55f, "Net à payer" to 70f, "Coût total" to 70f)
        var y = 70f
        fun headerRow() {
            pdf.rect(30f, y, 800f, 16f, fillGray = 0.88f); var x = 30f
            cols.forEachIndexed { idx, (h, w) -> if (idx < 2) pdf.text(x + 3, y + 11f, h, 8f, true) else pdf.textRight(x + w - 3, y + 11f, h, 8f, true); x += w }
            y += 16f
        }
        headerRow()
        fun row(vals: List<String>, bold: Boolean) {
            if (y > 550f) { pdf.newPage(); y = 40f; headerRow() }
            var x = 30f
            cols.forEachIndexed { idx, (_, w) -> if (idx < 2) pdf.text(x + 3, y + 10f, vals[idx], 8f, bold) else pdf.textRight(x + w - 3, y + 10f, vals[idx], 8f, bold); x += w }
            y += 13f
        }
        val sorted = slips.sortedBy { it.matricule }
        sorted.forEach { p -> row(listOf(p.matricule, p.employeeName.take(28), f(p.baseSalary), f(p.gross), f(p.cnssEmployee), f(p.taxableMonthly), f(p.irpp), f(p.css), f(p.net), f(p.otherDeductions), f(p.netToPay), f(p.totalCost)), false) }
        fun s(sel: (Payslip) -> BigDecimal) = f(sorted.map(sel).sumMoney())
        pdf.line(30f, y + 1f, 830f, y + 1f)
        row(listOf("TOTAL", "${sorted.size} salarié(s)", s { it.baseSalary }, s { it.gross }, s { it.cnssEmployee }, s { it.taxableMonthly }, s { it.irpp }, s { it.css },
            s { it.net }, s { it.otherDeductions }, s { it.netToPay }, s { it.totalCost }), true)
        return pdf.toBytes()
    }

    /** Livre de paie : une feuille par mois + récapitulatif annuel par salarié. */
    fun livreDePaieXlsx(year: Int, slips: List<Payslip>, c: CompanyProfile): ByteArray {
        val sheets = mutableListOf<Sheet>()
        val byMonth = slips.filter { it.month.year == year && it.status != PayslipStatus.SIMULATION }.groupBy { it.month }.toSortedMap()
        for ((mo, list) in byMonth) {
            val rows = mutableListOf<List<Cell>>(listOf("Matricule", "Nom et prénom", "Code", "Rubrique", "Nombre", "Base", "Taux %", "Gain", "Retenue", "Patronal").map { t(it, true) })
            list.sortedBy { it.matricule }.forEach { p ->
                p.lines.filter { it.kind != LineKind.INFO }.forEach { l ->
                    rows += listOf(t(p.matricule), t(p.employeeName), t(l.code), t(l.label), d2(l.quantity), m(l.base), d2(l.rate),
                        if (l.kind == LineKind.GAIN || l.kind == LineKind.TOTAL) m(l.amount, l.kind == LineKind.TOTAL) else Cell.Empty,
                        if (l.kind == LineKind.RETENUE_SALARIALE || l.kind == LineKind.RETENUE_DIVERSE) m(l.amount) else Cell.Empty,
                        if (l.kind == LineKind.PATRONAL) m(l.amount) else Cell.Empty)
                }
            }
            sheets += Sheet(mo.toString(), rows, listOf(11.0, 26.0, 14.0, 36.0, 9.0, 12.0, 8.0, 13.0, 13.0, 13.0))
        }
        val recap = mutableListOf<List<Cell>>(listOf("Matricule", "Nom et prénom", "Mois", "Brut annuel", "CNSS", "Imposable", "IRPP", "CSS", "Net à payer", "Coût total").map { t(it, true) })
        slips.filter { it.month.year == year && it.status != PayslipStatus.SIMULATION }.groupBy { it.employeeId }.values.sortedBy { it.first().matricule }.forEach { l ->
            fun s(sel: (Payslip) -> BigDecimal) = m(l.map(sel).sumMoney())
            recap += listOf(t(l.first().matricule), t(l.first().employeeName), i(l.size), s { it.gross }, s { it.cnssEmployee }, s { it.taxableMonthly }, s { it.irpp }, s { it.css }, s { it.netToPay }, s { it.totalCost })
        }
        sheets += Sheet("Récapitulatif $year", recap, listOf(11.0, 26.0, 6.0) + List(7) { 14.0 })
        sheets += Sheet("Entreprise", listOf(listOf(t("Raison sociale", true), t(v(c.name))), listOf(t("Matricule fiscal", true), t(v(c.taxId))), listOf(t("Exercice", true), i(year))), listOf(20.0, 40.0), false)
        return XlsxWriter.write(sheets)
    }

    data class JournalLine(val date: LocalDate, val account: String, val label: String, val debit: BigDecimal, val credit: BigDecimal)

    /** Écriture de paie équilibrée (débit = crédit). */
    fun accountingEntries(month: YearMonth, slips: List<Payslip>, cfg: AccountingConfig): List<JournalLine> {
        val d = month.atEndOfMonth()
        val l = slips.filter { it.status != PayslipStatus.SIMULATION }
        fun s(sel: (Payslip) -> BigDecimal) = l.map(sel).sumMoney()
        val gross = s { it.gross + it.extraGains }; val employer = s { it.employerCharges }; val cnssSal = s { it.cnssEmployee }
        val cnssPat = l.flatMap { p -> p.lines.filter { it.code == "CNSS_PAT" || it.code == "AT" } }.map { it.amount }.sumMoney()
        val otherPat = (employer - cnssPat)
        val tax = s { it.irpp } + s { it.css }
        val adv = l.flatMap { p -> p.lines.filter { it.code == "AVANCE" } }.map { it.amount }.sumMoney()
        val loans = l.flatMap { p -> p.lines.filter { it.code == "PRET" } }.map { it.amount }.sumMoney()
        val otherRet = s { it.otherDeductions } - adv - loans
        val net = s { it.netToPay }
        val lab = "Paie ${monthLabel(month)}"
        val z = Money.ZERO
        val out = mutableListOf(
            JournalLine(d, cfg.salaries, "$lab — salaires bruts", gross, z),
            JournalLine(d, cfg.employerCharges, "$lab — charges patronales", employer, z),
            JournalLine(d, cfg.cnss, "$lab — CNSS (salarié + patronal + AT)", z, cnssSal + cnssPat),
            JournalLine(d, cfg.taxWithheld, "$lab — IRPP et CSS retenus", z, tax),
        )
        if (otherPat.signum() != 0) out += JournalLine(d, cfg.taxWithheld, "$lab — TFP / FOPROLOS", z, otherPat)
        if (adv.signum() != 0) out += JournalLine(d, cfg.advances, "$lab — avances récupérées", z, adv)
        if (loans.signum() != 0) out += JournalLine(d, cfg.loans, "$lab — remboursement prêts", z, loans)
        if (otherRet.signum() != 0) out += JournalLine(d, cfg.netDue, "$lab — retenues diverses", z, otherRet)
        out += JournalLine(d, cfg.netDue, "$lab — net à payer", z, net)
        return out
    }

    fun accountingCsv(month: YearMonth, slips: List<Payslip>, cfg: AccountingConfig): ByteArray {
        val rows = mutableListOf(listOf("Journal", "Date", "Compte", "Libellé", "Débit", "Crédit"))
        accountingEntries(month, slips, cfg).forEach { rows += listOf(cfg.journalCode, it.date.fr(), it.account, it.label, it.debit.toPlainString().replace('.', ','), it.credit.toPlainString().replace('.', ',')) }
        return CsvWriter.write(rows)
    }

    fun accountingXlsx(month: YearMonth, slips: List<Payslip>, cfg: AccountingConfig): ByteArray {
        val e = accountingEntries(month, slips, cfg)
        val rows = mutableListOf<List<Cell>>(listOf("Journal", "Date", "Compte", "Libellé", "Débit", "Crédit").map { t(it, true) })
        e.forEach { rows += listOf(t(cfg.journalCode), t(it.date.fr()), t(it.account), t(it.label), m(it.debit), m(it.credit)) }
        rows += listOf(Cell.Empty, Cell.Empty, Cell.Empty, t("TOTAL", true), m(e.map { it.debit }.sumMoney(), true), m(e.map { it.credit }.sumMoney(), true))
        if (!cfg.validatedByAccountant) rows += listOf(t("Plan de comptes proposé : à valider par l'expert-comptable."))
        return XlsxWriter.write(listOf(Sheet("Écriture ${month}", rows, listOf(9.0, 12.0, 10.0, 48.0, 14.0, 14.0))))
    }
}
