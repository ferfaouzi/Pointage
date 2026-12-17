package tn.smartrh.core.ai

import tn.smartrh.core.employee.Employee
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.PayslipComparator
import tn.smartrh.core.rules.RuleKind
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.time.Anomaly
import tn.smartrh.core.time.AnomalyType
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.Money.format as f
import tn.smartrh.core.util.r3
import tn.smartrh.core.util.sumMoney
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.Normalizer
import java.time.YearMonth

/**
 * Données en LECTURE SEULE fournies à l'assistant. L'assistant n'a accès à aucun service d'écriture :
 * il ne peut ni modifier ni valider une paie (exigence : jamais de modification automatique d'une paie validée).
 */
interface AssistantData {
    val employees: List<Employee>
    val payslips: List<Payslip>
    val rules: List<RuleVersion>
    fun hours(month: YearMonth): List<HoursSummary>
    fun anomalies(month: YearMonth): List<Anomaly>
    fun leaveBalanceText(employeeId: String): String?
}

data class SalaryAnomaly(val employeeId: String, val month: YearMonth, val message: String, val score: Double)
data class Forecast(val month: YearMonth, val amount: BigDecimal, val low: BigDecimal, val high: BigDecimal)

class HrAssistant(private val data: AssistantData) {

    // ------------------------------------------------------------ Explication d'un bulletin
    fun explainPayslip(p: Payslip): String = buildString {
        appendLine("Bulletin de ${p.employeeName} — ${p.month} (${p.status.label})")
        appendLine("Position : ${p.positionLabel}, ${p.regimeLabel}, ancienneté ${p.seniorityYears} an(s).")
        appendLine()
        appendLine("1. Rémunération de base : ${f(p.baseSalary)} DT, soit ${f(p.hourlyRate)} DT/heure et ${f(p.dailyRate)} DT/jour.")
        val gains = p.lines.filter { it.kind == LineKind.GAIN && it.code != "SALAIRE_BASE" }
        if (gains.isNotEmpty()) {
            appendLine("2. Éléments variables :")
            gains.forEach { appendLine("   • ${it.label} : ${f(it.amount)} DT — ${it.explanation}") }
        }
        appendLine("3. Le brut s'élève à ${f(p.gross)} DT, dont ${f(p.cotisableBase)} DT soumis à la CNSS.")
        p.line("CNSS")?.let { appendLine("4. CNSS salariale : ${it.explanation}.") }
        p.line("IRPP")?.let { appendLine("5. IRPP : ${it.explanation}.") }
        p.line("CSS")?.let { appendLine("6. CSS : ${it.explanation}.") }
        appendLine("7. Net : ${f(p.net)} DT.")
        p.lines.filter { it.kind == LineKind.RETENUE_DIVERSE }.forEach { appendLine("   • Retenue « ${it.label} » : ${f(it.amount)} DT.") }
        appendLine("8. Net à payer : ${f(p.netToPay)} DT. Coût total employeur : ${f(p.totalCost)} DT.")
        if (p.warnings.isNotEmpty()) {
            appendLine(); appendLine("Points d'attention :")
            p.warnings.forEach { appendLine("   ${if (it.blocking) "⛔" else "⚠"} ${it.message}") }
        }
        appendLine(); append("Règles appliquées : ${p.rulesUsed.values.joinToString { it.substringBefore('|') }}.")
    }

    // ------------------------------------------------------------ Erreurs de pointage
    fun punchErrors(month: YearMonth): String {
        val an = data.anomalies(month)
        if (an.isEmpty()) return "Aucune anomalie de pointage détectée pour $month."
        val names = data.employees.associate { it.id to it.fullName }
        return buildString {
            appendLine("${an.size} anomalie(s) de pointage en $month :")
            an.groupBy { it.type }.toSortedMap().forEach { (t, l) ->
                appendLine("• ${t.label} (${l.size}) — ${l.groupBy { it.employeeId }.entries.sortedByDescending { it.value.size }.take(5).joinToString { "${names[it.key] ?: it.key} ×${it.value.size}" }}")
                appendLine("  Conseil : " + when (t) {
                    AnomalyType.OUBLI_SORTIE -> "demander une correction avec justification ; activer le rappel de sortie."
                    AnomalyType.DOUBLE_POINTAGE -> "aucune action : le doublon est ignoré automatiquement."
                    AnomalyType.SORTIE_SANS_ENTREE -> "ajouter l'entrée manquante par correction validée."
                    AnomalyType.CHANGEMENT_POSTE -> "vérifier que l'échange de poste a été autorisé et mettre à jour le planning."
                    AnomalyType.RETARD -> "analyser la récurrence par équipe."
                    else -> "vérifier et corriger si nécessaire."
                })
            }
        }
    }

    // ------------------------------------------------------------ Anomalies de salaire
    fun salaryAnomalies(threshold: Double = 2.5): List<SalaryAnomaly> {
        val out = mutableListOf<SalaryAnomaly>()
        data.payslips.groupBy { it.employeeId }.forEach { (emp, list0) ->
            val list = list0.sortedBy { it.month }
            for (i in list.indices) {
                val prev = list.subList(maxOf(0, i - 6), i)
                val cur = list[i]
                if (prev.size >= 3) {
                    val vals = prev.map { it.gross.toDouble() }
                    val mean = vals.average()
                    val sd = kotlin.math.sqrt(vals.map { (it - mean) * (it - mean) }.average())
                    val z = if (sd < 1e-6) (if (kotlin.math.abs(cur.gross.toDouble() - mean) > 0.01 * mean + 1) 99.0 else 0.0) else (cur.gross.toDouble() - mean) / sd
                    val explained = cur.positionLabel != prev.last().positionLabel || cur.baseSalary.compareTo(prev.last().baseSalary) != 0
                    if (kotlin.math.abs(z) >= threshold && !explained) out += SalaryAnomaly(emp, cur.month,
                        "${cur.employeeName} — ${cur.month} : brut ${f(cur.gross)} DT contre une moyenne de ${f(BigDecimal(mean).r3())} DT sur ${prev.size} mois, sans changement de position.", z)
                }
                if (cur.netToPay.signum() <= 0) out += SalaryAnomaly(emp, cur.month, "${cur.employeeName} — ${cur.month} : net à payer nul ou négatif.", 99.0)
                if (cur.hasBlocking) out += SalaryAnomaly(emp, cur.month, "${cur.employeeName} — ${cur.month} : ${cur.warnings.count { it.blocking }} anomalie(s) bloquante(s).", 50.0)
            }
        }
        return out.sortedByDescending { kotlin.math.abs(it.score) }
    }

    // ------------------------------------------------------------ Heures supplémentaires
    fun overtimeAnalysis(month: YearMonth): String {
        val hs = data.hours(month)
        val names = data.employees.associate { it.id to it.fullName }
        val total = hs.sumOf { it.overtimeMinutes }
        val cost = data.payslips.filter { it.month == month }.flatMap { p -> p.lines.filter { it.code.startsWith("HS_") || it.code == "H_REPOS" || it.code == "H_FERIE" } }.map { it.amount }.sumMoney()
        val prevTotal = data.hours(month.minusMonths(1)).sumOf { it.overtimeMinutes }
        return buildString {
            appendLine("Heures supplémentaires $month : ${Money.formatHours(total)} pour un coût de ${f(cost)} DT.")
            if (prevTotal > 0) appendLine("Évolution sur un mois : ${if (total >= prevTotal) "+" else ""}${(total - prevTotal) * 100 / prevTotal} %.")
            val top = hs.filter { it.overtimeMinutes > 0 }.sortedByDescending { it.overtimeMinutes }.take(5)
            if (top.isNotEmpty()) {
                appendLine("Principaux contributeurs :")
                top.forEach { appendLine("  • ${names[it.employeeId] ?: it.employeeId} : ${Money.formatHours(it.overtimeMinutes)} (dont nuit ${Money.formatHours(it.overtimeNightMinutes)})") }
                val share = if (total > 0) top.sumOf { it.overtimeMinutes } * 100 / total else 0
                if (share > 60) appendLine("Concentration élevée : ${share} % des heures sur ${top.size} personnes — risque de fatigue et de dépendance.")
            }
        }
    }

    // ------------------------------------------------------------ Rapport mensuel
    fun monthlyReport(month: YearMonth): String {
        val slips = data.payslips.filter { it.month == month }
        val prev = data.payslips.filter { it.month == month.minusMonths(1) }
        fun s(l: List<Payslip>, sel: (Payslip) -> BigDecimal) = l.map(sel).sumMoney()
        return buildString {
            appendLine("RAPPORT MENSUEL RH ET PAIE — $month")
            appendLine("Effectif payé : ${slips.size} (${slips.count { it.status.name != "SIMULATION" }} bulletin(s) validé(s) ou clôturé(s)).")
            appendLine("Masse salariale brute : ${f(s(slips) { it.gross })} DT" + if (prev.isNotEmpty()) " (mois précédent ${f(s(prev) { it.gross })} DT)." else ".")
            appendLine("Net à payer : ${f(s(slips) { it.netToPay })} DT ; CNSS salariale ${f(s(slips) { it.cnssEmployee })} DT ; IRPP ${f(s(slips) { it.irpp })} DT ; CSS ${f(s(slips) { it.css })} DT.")
            appendLine("Coût total employeur : ${f(s(slips) { it.totalCost })} DT.")
            appendLine()
            append(overtimeAnalysis(month))
            appendLine()
            appendLine(punchErrors(month))
            val sa = salaryAnomalies().filter { it.month == month }
            appendLine(if (sa.isEmpty()) "Aucune anomalie de salaire détectée." else "Anomalies de salaire :\n" + sa.joinToString("\n") { "  • ${it.message}" })
            val pending = data.rules.count { it.status.name == "BROUILLON" }
            if (pending > 0) appendLine("Attention : $pending règle(s) de paie non validée(s) par l'administrateur.")
        }
    }

    // ------------------------------------------------------------ Comparaison des coûts
    fun compareCosts(a: YearMonth, b: YearMonth): String {
        val la = data.payslips.filter { it.month == a }; val lb = data.payslips.filter { it.month == b }
        val ca = la.map { it.totalCost }.sumMoney(); val cb = lb.map { it.totalCost }.sumMoney()
        val sb = StringBuilder("Coût total : $a = ${f(ca)} DT, $b = ${f(cb)} DT, écart ${f((cb - ca).r3())} DT.\n")
        val byEmp = la.associateBy { it.employeeId }
        lb.mapNotNull { p -> byEmp[p.employeeId]?.let { it to p } }.map { (x, y) -> Triple(x, y, y.totalCost - x.totalCost) }
            .sortedByDescending { it.third.abs() }.take(5).forEach { (x, y, d) ->
                sb.append("• ${y.employeeName} : ${if (d.signum() >= 0) "+" else ""}${f(d.r3())} DT. ")
                sb.append(PayslipComparator.compare(x, y).explanations.drop(1).take(2).joinToString(" ")).append('\n')
            }
        val entered = lb.map { it.employeeId }.toSet() - la.map { it.employeeId }.toSet()
        val left = la.map { it.employeeId }.toSet() - lb.map { it.employeeId }.toSet()
        if (entered.isNotEmpty()) sb.append("Entrées : ${entered.size} salarié(s). ")
        if (left.isNotEmpty()) sb.append("Sorties : ${left.size} salarié(s).")
        return sb.toString().trim()
    }

    // ------------------------------------------------------------ Prévision
    /** Régression linéaire sur l'historique mensuel de la masse salariale (coût total), avec intervalle ±2σ des résidus. */
    fun forecast(horizon: Int = 6): List<Forecast> {
        val hist = data.payslips.groupBy { it.month }.toSortedMap().map { (m, l) -> m to l.map { it.totalCost }.sumMoney() }
        if (hist.size < 3) return emptyList()
        val xs = hist.indices.map { it.toDouble() }; val ys = hist.map { it.second.toDouble() }
        val mx = xs.average(); val my = ys.average()
        val slope = xs.zip(ys).sumOf { (x, y) -> (x - mx) * (y - my) } / xs.sumOf { (it - mx) * (it - mx) }
        val icpt = my - slope * mx
        val sd = kotlin.math.sqrt(xs.zip(ys).map { (x, y) -> y - (icpt + slope * x) }.map { it * it }.average())
        val last = hist.last().first
        return (1..horizon).map { k ->
            val v = icpt + slope * (hist.size - 1 + k)
            Forecast(last.plusMonths(k.toLong()), BigDecimal(v, MathContext.DECIMAL64).setScale(3, RoundingMode.HALF_UP),
                BigDecimal(v - 2 * sd, MathContext.DECIMAL64).setScale(3, RoundingMode.HALF_UP), BigDecimal(v + 2 * sd, MathContext.DECIMAL64).setScale(3, RoundingMode.HALF_UP))
        }
    }

    // ------------------------------------------------------------ Questions RH
    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    private fun ruleText(r: RuleVersion) = buildString {
        append("${r.label} (${r.ref}, ${r.status.label}) : ")
        append(when (r.kind) {
            RuleKind.BAREME -> if (r.brackets.isEmpty()) "non renseigné" else r.brackets.joinToString("; ") { "${it.from.toPlainString()}–${it.to?.toPlainString() ?: "∞"} : ${it.rate.toPlainString()} %" }
            RuleKind.TEXTE -> r.text ?: "non renseigné"
            RuleKind.TAUX -> r.value?.let { "${it.toPlainString()} %" + (r.cap?.let { c -> " (plafond ${c.toPlainString()})" } ?: "") } ?: "non renseigné"
            else -> r.value?.toPlainString() ?: "non renseigné"
        })
        append(". Source : ${r.source}")
    }

    fun answer(question: String, month: YearMonth = YearMonth.now()): String {
        val q = norm(question)
        fun rules(vararg codes: String) = data.rules.filter { it.code in codes && it.appliesOn(month.atDay(1)) }.sortedByDescending { it.version }.distinctBy { it.code }
        val emp = data.employees.firstOrNull { e -> q.contains(norm(e.lastName)) && (q.contains(norm(e.firstName)) || q.contains(norm(e.lastName))) || q.contains(norm(e.matricule)) }
        return when {
            emp != null && (q.contains("conge") || q.contains("solde")) -> data.leaveBalanceText(emp.id) ?: "Solde indisponible pour ${emp.fullName}."
            emp != null && (q.contains("bulletin") || q.contains("salaire") || q.contains("paie") || q.contains("net")) -> {
                val p = data.payslips.filter { it.employeeId == emp.id }.maxByOrNull { it.month }
                if (p == null) "Aucun bulletin pour ${emp.fullName}." else explainPayslip(p)
            }
            q.contains("cnss") -> rules("CNSS_SALARIE", "CNSS_PATRONAL", "ACCIDENT_TRAVAIL").joinToString("\n") { ruleText(it) }
            q.contains("irpp") || q.contains("impot") -> rules("IRPP_BAREME", "FRAIS_PRO", "DED_CHEF_FAMILLE", "DED_ENFANT").joinToString("\n") { ruleText(it) }
            q.contains("css") || q.contains("solidarite") -> rules("CSS_TAUX").joinToString("\n") { ruleText(it) }
            q.contains("smig") || q.contains("minimum") -> rules("SMIG_48H_MENSUEL", "SMIG_40H_MENSUEL", "SMIG_48H_HORAIRE", "SMIG_40H_HORAIRE").joinToString("\n") { ruleText(it) }
            q.contains("heure") && (q.contains("sup") || q.contains("hs")) -> overtimeAnalysis(month) + "\n" + rules("MAJ_HS", "MAJ_HS_NUIT", "MAJ_HS_REPOS").joinToString("\n") { ruleText(it) }
            q.contains("nuit") -> rules("PLAGE_NUIT", "MAJ_NUIT", "MAJ_HS_NUIT").joinToString("\n") { ruleText(it) }
            q.contains("ferie") -> rules("MAJ_FERIE_TRAVAILLE").joinToString("\n") { ruleText(it) }
            q.contains("anciennete") -> rules("PRIME_ANCIENNETE", "CONGE_BONUS_5ANS").joinToString("\n") { ruleText(it) }
            q.contains("conge") -> rules("CONGE_JOURS_PAR_MOIS", "CONGE_BONUS_5ANS", "CONGE_MAX_OUVRABLES").joinToString("\n") { ruleText(it) }
            q.contains("convention") -> rules("CONVENTION_APPLICABLE").joinToString("\n") { ruleText(it) }
            q.contains("anomal") && q.contains("pointage") || q.contains("oubli") -> punchErrors(month)
            q.contains("anomal") -> salaryAnomalies().take(10).joinToString("\n") { it.message }.ifBlank { "Aucune anomalie de salaire détectée." }
            q.contains("prevision") || q.contains("prevoir") || q.contains("budget") -> forecast().joinToString("\n") { "${it.month} : ${f(it.amount)} DT (entre ${f(it.low)} et ${f(it.high)})" }
                .ifBlank { "Il faut au moins 3 mois d'historique de paie pour établir une prévision." }
            q.contains("rapport") -> monthlyReport(month)
            q.contains("masse") || q.contains("cout") -> compareCosts(month.minusMonths(1), month)
            else -> "Je peux répondre sur : CNSS, IRPP, CSS, SMIG, heures supplémentaires, nuit, jours fériés, ancienneté, congés, convention, " +
                "bulletin ou solde de congé d'un salarié (citez son nom), anomalies, prévisions, rapport mensuel, coûts. " +
                "Je n'invente aucune valeur : je cite uniquement la bibliothèque de règles et vos données."
        }
    }
}
