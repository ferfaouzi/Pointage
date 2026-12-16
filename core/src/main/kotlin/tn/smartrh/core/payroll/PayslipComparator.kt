package tn.smartrh.core.payroll

import tn.smartrh.core.util.Money
import tn.smartrh.core.util.Money.format as f
import tn.smartrh.core.util.r3
import java.math.BigDecimal

data class LineDiff(val code: String, val label: String, val before: BigDecimal?, val after: BigDecimal?) {
    val delta: BigDecimal get() = ((after ?: Money.ZERO) - (before ?: Money.ZERO)).r3()
}

data class PayslipComparison(val a: Payslip, val b: Payslip, val diffs: List<LineDiff>, val explanations: List<String>)

/** Compare deux bulletins et explique automatiquement les écarts en français. */
object PayslipComparator {
    fun compare(a: Payslip, b: Payslip): PayslipComparison {
        val codes = (a.lines.map { it.code } + b.lines.map { it.code }).distinct()
        val diffs = codes.map { c ->
            val la = a.lines.filter { it.code == c }; val lb = b.lines.filter { it.code == c }
            LineDiff(c, (lb.firstOrNull() ?: la.first()).label,
                la.takeIf { it.isNotEmpty() }?.fold(Money.ZERO) { s, l -> s + l.amount },
                lb.takeIf { it.isNotEmpty() }?.fold(Money.ZERO) { s, l -> s + l.amount })
        }.filter { it.delta.signum() != 0 || (it.before == null) != (it.after == null) }

        val ex = mutableListOf<String>()
        val dNet = (b.netToPay - a.netToPay).r3()
        ex += when (dNet.signum()) {
            0 -> "Le net à payer est identique (${f(b.netToPay)} DT)."
            1 -> "Le net à payer augmente de ${f(dNet)} DT (${f(a.netToPay)} → ${f(b.netToPay)})."
            else -> "Le net à payer diminue de ${f(dNet.negate())} DT (${f(a.netToPay)} → ${f(b.netToPay)})."
        }
        if (a.positionLabel != b.positionLabel) ex += "Changement de position dans la grille : « ${a.positionLabel} » → « ${b.positionLabel} »."
        if (a.baseSalary.compareTo(b.baseSalary) != 0) ex += "Salaire de base modifié de ${f((b.baseSalary - a.baseSalary).r3())} DT (${f(a.baseSalary)} → ${f(b.baseSalary)})."
        if (a.seniorityYears != b.seniorityYears) ex += "Ancienneté : ${a.seniorityYears} → ${b.seniorityYears} an(s)."
        val ha = a.hours; val hb = b.hours
        if (ha != null && hb != null) {
            fun hdiff(label: String, x: Long, y: Long) { if (x != y) ex += "$label : ${Money.formatHours(x)} → ${Money.formatHours(y)} (${if (y > x) "+" else ""}${Money.formatHours(y - x)})." }
            hdiff("Heures supplémentaires", ha.overtimeMinutes, hb.overtimeMinutes)
            hdiff("Heures de nuit", ha.nightMinutesTotal, hb.nightMinutesTotal)
            hdiff("Heures de jour férié", ha.holidayMinutes, hb.holidayMinutes)
            hdiff("Heures de repos hebdomadaire", ha.restDayMinutes, hb.restDayMinutes)
            if (ha.workedDays != hb.workedDays) ex += "Jours travaillés : ${ha.workedDays} → ${hb.workedDays}."
        }
        val ruleCodes = (a.rulesUsed.keys + b.rulesUsed.keys)
        for (c in ruleCodes) {
            val ra = a.rulesUsed[c]?.substringBefore('|'); val rb = b.rulesUsed[c]?.substringBefore('|')
            if (ra != rb) ex += "Règle $c : version ${ra ?: "aucune"} → ${rb ?: "aucune"}."
        }
        listOf("CNSS", "IRPP", "CSS").forEach { code ->
            diffs.firstOrNull { it.code == code }?.let { d ->
                val la = a.line(code); val lb = b.line(code)
                val rateChanged = la?.rate != null && lb?.rate != null && la.rate.compareTo(lb.rate) != 0
                ex += "${d.label} : ${if (d.delta.signum() > 0) "+" else ""}${f(d.delta)} DT" +
                    if (rateChanged) " (taux ${la!!.rate!!.toPlainString()} % → ${lb!!.rate!!.toPlainString()} %)." else " (effet de l'assiette)."
            }
        }
        diffs.filter { it.code !in setOf("CNSS", "IRPP", "CSS", "NET", "NET_A_PAYER", "BRUT", "COUT_TOTAL", "IMPOSABLE", "SAL_HORAIRE", "SAL_JOURNALIER", "SALAIRE_BASE") }
            .forEach { d ->
                ex += when {
                    d.before == null -> "Nouvelle ligne « ${d.label} » : ${f(d.after)} DT."
                    d.after == null -> "Ligne « ${d.label} » supprimée (${f(d.before)} DT)."
                    else -> "« ${d.label} » : ${f(d.before)} → ${f(d.after)} DT."
                }
            }
        return PayslipComparison(a, b, diffs, ex)
    }
}
