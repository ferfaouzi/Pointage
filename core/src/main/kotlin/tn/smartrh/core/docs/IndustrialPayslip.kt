package tn.smartrh.core.docs

import tn.smartrh.core.employee.CompanyProfile
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.export.PdfWriter
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.PayLine
import tn.smartrh.core.payroll.PayslipHeader
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.PayslipStatus
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Bulletin « industriel » : reprend la disposition des bulletins de référence de l'entreprise
 * (en-tête société / BULLETIN DE PAIE, cadre N° AFF C.N.S.S, identification, Cat. / Ech, S.Base/Tx.H, Ouvrable,
 * Solde congé, tableau Éléments de salaire | quantité | Rémunération | Retenues, Net à payer, mode de paiement,
 * période, solde des prêts, service et groupe), complété d'une ligne de cumuls annuels.
 */
object IndustrialPayslip {
    private val MONTHS = listOf("Jan", "Fev", "Mars", "Avr", "Mai", "Juin", "Juil", "Aout", "Sep", "Oct", "Nov", "Dec")
    private val D = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun period(m: YearMonth) = "${MONTHS[m.monthValue - 1]}/${m.year}"
    fun quarter(m: YearMonth) = "Trim ${(m.monthValue - 1) / 3 + 1}/${m.year}"

    /** Montant au format du bulletin : 1999,882 (pas de séparateur de milliers). */
    fun amt(v: BigDecimal) = v.setScale(3, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
    fun qty(v: BigDecimal, unit: String?) = v.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + (unit ?: "")

    /** En-tête à partir de l'employé et de l'entreprise quand le bulletin n'a pas d'instantané (anciens bulletins). */
    fun headerFor(p: Payslip, e: Employee, c: CompanyProfile): PayslipHeader = p.header ?: PayslipHeader(
        companyName = c.name, companyAddress = c.address, companyCity = c.city, employerCnss = c.cnssEmployerNumber,
        statusLabel = e.statusLabel, familyLine = e.familyLine(), cnssNumber = e.cnssNumber, cin = e.cin,
        qualification = e.qualificationLabel, hourlyRate = p.hourlyRate, service = e.service, group = e.group,
        paymentMode = e.paymentMode, rib = e.rib, rating = e.rating,
    )

    fun pdf(p: Payslip, e: Employee, c: CompanyProfile): ByteArray {
        val h = headerFor(p, e, c)
        val pdf = PdfWriter().apply { title = "Bulletin de paie ${p.matricule} ${period(p.month)}" }
        val L = 40f; val R = 555f
        pdf.rect(L - 6f, 36f, R - L + 12f, 770f)

        // ---------- En-tête
        pdf.text(L + 6f, 62f, h.companyName.ifBlank { "[Raison sociale à renseigner]" }.uppercase(), 10f, true)
        var ay = 74f
        h.companyAddress.lines().filter { it.isNotBlank() }.take(2).forEach { pdf.text(L + 6f, ay, it, 8f); ay += 10f }
        if (h.companyCity.isNotBlank()) pdf.text(L + 6f, ay, h.companyCity, 8f)
        pdf.textRight(R - 4f, 56f, "BULLETIN DE PAIE", 13f, true)
        pdf.textRight(R - 4f, 68f, "Paie :${period(p.month)}   ${quarter(p.month)}", 7.5f)
        pdf.rect(250f, 78f, 125f, 28f)
        pdf.textCenter(312f, 89f, "N° AFF C.N.S.S", 8f, true)
        pdf.textCenter(312f, 101f, h.employerCnss.ifBlank { "—" }, 8.5f)
        pdf.line(L, 112f, R, 112f, 0.8f)
        pdf.text(250f, 122f, h.statusLabel, 8f)
        pdf.textRight(R - 4f, 122f, h.familyLine, 8f)

        // ---------- Identification du salarié
        fun idRow(y: Float, label: String, value: String) { pdf.text(L + 4f, y, label, 8.5f, true); pdf.text(L + 90f, y, value, 8.5f) }
        idRow(134f, "Matricule", p.matricule)
        idRow(145f, "Nom Prénom", p.employeeName)
        idRow(156f, "N° C.N.S.S", h.cnssNumber)
        idRow(167f, "Qualification", h.qualification.uppercase())
        pdf.textRight(R - 4f, 145f, "C.I.N Num:${h.cin}", 8.5f)

        // ---------- Cadre catégorie / échelon / taux / ouvrable
        val gy = 176f
        val gx = floatArrayOf(L, 120f, 180f, 260f, 320f, 380f, 430f, 480f, R)
        pdf.rect(L, gy, R - L, 48f)
        pdf.line(L, gy + 16f, R, gy + 16f); pdf.line(L, gy + 32f, R, gy + 32f)
        // Ligne 1 : toutes les cases ; ligne 2 : « Ouvrable » couvre 2 cases ; ligne 3 : « Solde congé » couvre la partie droite.
        for (x in gx.drop(1).dropLast(1)) pdf.line(x, gy, x, gy + 16f)
        for (x in gx.drop(1).dropLast(1).filter { it != gx[3] }) pdf.line(x, gy + 16f, x, gy + 32f)
        for (x in gx.drop(1).dropLast(1).filter { it <= gx[4] }) pdf.line(x, gy + 32f, x, gy + 48f)
        pdf.text(L + 4f, gy + 11f, "Cat. ${h.category}", 8.5f, true)
        pdf.text(gx[2] + 4f, gy + 11f, "Ech/Echl ${h.echelon}", 8.5f, true)
        pdf.text(gx[7] + 4f, gy + 11f, "Not.Ag ${h.rating}", 8f, true)
        pdf.text(L + 4f, gy + 27f, "S.Base/Tx.H", 8.5f, true)
        pdf.textRight(gx[2] - 4f, gy + 27f, h.hourlyRate?.let { amt(it) } ?: "", 8.5f)
        pdf.textCenter((gx[2] + gx[4]) / 2, gy + 27f, "Ouvrable", 8.5f, true)
        pdf.textCenter((gx[2] + gx[3]) / 2, gy + 43f, "Jours " + (h.workingDays?.let { qty(it, null) } ?: ""), 8f)
        pdf.textCenter((gx[3] + gx[4]) / 2, gy + 43f, "Heurs " + (h.monthlyHours?.let { qty(it, null) } ?: ""), 8f)
        h.leaveBalance?.let { pdf.textRight(R - 4f, gy + 43f, "Solde congé ${qty(it, "J")}", 8.5f) }

        // ---------- Tableau des éléments de salaire
        val ty = gy + 56f
        val cLabel = L; val cQty = 300f; val cRem = 400f; val cRet = 480f
        pdf.rect(L, ty, R - L, 18f, fillGray = 0.93f)
        pdf.textCenter((cLabel + cQty) / 2, ty + 12f, "Elements de salaire", 9f, true)
        pdf.textCenter((cRem + cRet) / 2 - 10f, ty + 12f, "Rémunération", 9f, true)
        pdf.textCenter((cRet + R) / 2, ty + 12f, "Retenues", 9f, true)
        val bodyTop = ty + 18f
        val bodyBottom = 670f
        pdf.rect(L, bodyTop, R - L, bodyBottom - bodyTop)
        pdf.line(cRem - 20f, ty, cRem - 20f, bodyBottom); pdf.line(cRet, ty, cRet, bodyBottom)

        var y = bodyTop + 13f
        fun row(l: PayLine, bold: Boolean = false, arrow: Boolean = false) {
            pdf.text(L + 6f, y, l.label, 9f, bold)
            val q = when {
                l.quantity != null && l.unit == "H" -> qty(l.quantity, "H")
                l.printCode != null -> l.printCode
                else -> null
            }
            if (q != null) { if (l.unit == "H") pdf.textRight(cQty + 25f, y, q, 9f) else pdf.text(cQty - 60f, y, q, 9f) }
            if (arrow) { pdf.line(cQty - 40f, y - 3f, cQty + 20f, y - 3f, 0.6f); pdf.line(cQty + 14f, y - 6f, cQty + 20f, y - 3f, 0.6f); pdf.line(cQty + 14f, y, cQty + 20f, y - 3f, 0.6f) }
            when (l.kind) {
                LineKind.GAIN, LineKind.TOTAL -> pdf.textRight(cRet - 6f, y, amt(l.amount), 9f, bold)
                else -> pdf.textRight(R - 6f, y, amt(l.amount), 9f)
            }
            y += 14.5f
        }
        val gains = p.lines.filter { it.kind == LineKind.GAIN && !it.outsideGross }
        val outside = p.lines.filter { it.kind == LineKind.GAIN && it.outsideGross }
        gains.forEach { row(it) }
        p.line("BRUT")?.let { row(it, bold = true, arrow = true) }
        p.line("CNSS")?.let { row(it) }
        outside.forEach { row(it) }
        p.line("IMPOSABLE")?.let { row(it, bold = true, arrow = true) }
        p.line("IRPP")?.let { row(it) }
        p.line("CSS")?.let { row(it) }
        p.line("NET")?.let { row(it, bold = true, arrow = true) }
        p.lines.filter { it.kind == LineKind.RETENUE_DIVERSE }.forEach { row(it) }

        if (p.status == PayslipStatus.SIMULATION) pdf.text(L + 30f, 600f, "SIMULATION — DOCUMENT NON VALIDÉ", 14f, true, gray = 0.6f)

        // ---------- Net à payer et pied
        pdf.rect(L, bodyBottom, R - L, 20f)
        pdf.textCenter((cLabel + cQty) / 2, bodyBottom + 14f, "Net à payer", 10f, true)
        pdf.textRight(cRet - 6f, bodyBottom + 14f, amt(p.netToPay), 10.5f, true)
        val fy = bodyBottom + 36f
        pdf.text(L + 4f, fy, "Mode de paiement:", 9f, true); pdf.text(L + 95f, fy, h.paymentMode, 9f)
        pdf.textRight(R - 20f, fy + 4f, "Signature", 9f, true)
        pdf.text(L + 4f, fy + 12f, "RIB:${h.rib}", 8.5f)
        pdf.text(L + 4f, fy + 25f, "La periode Du: ${p.month.atDay(1).format(D)} Au: ${p.month.atEndOfMonth().format(D)}", 8.5f)
        h.loanBalance?.takeIf { it.signum() > 0 }?.let { pdf.text(330f, fy + 22f, "Solde prets ${amt(it)}", 9f) }
        pdf.text(L + 4f, fy + 39f, "Service:", 9f, true); pdf.text(L + 60f, fy + 39f, h.service, 9f)
        pdf.text(300f, fy + 39f, "Groupe:", 9f, true); pdf.text(350f, fy + 39f, h.group, 9f)
        p.cumuls?.let { c ->
            pdf.line(L, fy + 47f, R, fy + 47f, 0.3f)
            pdf.text(L + 4f, fy + 57f, "Cumuls ${p.month.year} (${c.months} mois) : brut ${amt(c.gross)} — imposable ${amt(c.taxable)} — CNSS ${amt(c.cnss)} — " +
                "IRPP ${amt(c.irpp)} — CSS ${amt(c.css)} — net ${amt(c.net)}", 6.8f)
        }
        pdf.text(L + 4f, fy + 67f, "Statut : ${p.status.label}" + (if (p.hash.isNotBlank()) " — empreinte ${p.hash.take(16)}" else "") +
            (p.profileRef?.let { " — profil $it" } ?: "") + " — Smart RH & Payroll 2027", 6.5f)
        return pdf.toBytes()
    }
}
