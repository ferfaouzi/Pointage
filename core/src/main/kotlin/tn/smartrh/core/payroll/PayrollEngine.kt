package tn.smartrh.core.payroll

import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.finance.Advance
import tn.smartrh.core.finance.Loan
import tn.smartrh.core.finance.LoanInstallment
import tn.smartrh.core.rules.Bracket
import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.rules.RuleCodes as C
import tn.smartrh.core.rules.RuleLibrary
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.Money.format as f
import tn.smartrh.core.util.Money.formatRate as fr
import tn.smartrh.core.util.minutesToHours
import tn.smartrh.core.util.r3
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

data class PayrollInput(
    val employee: Employee,
    val month: YearMonth,
    /** Salaire de base mensuel issu de la grille + complément individuel (null si introuvable). */
    val baseSalary: BigDecimal?,
    val positionLabel: String,
    val hours: HoursSummary? = null,
    val items: List<PayItem> = emptyList(),
    val unpaidAbsenceDays: BigDecimal = BigDecimal.ZERO,
    val advances: List<Advance> = emptyList(),
    val installments: List<Pair<Loan, LoanInstallment>> = emptyList(),
    /** Ancienneté en années révolues à la fin du mois. */
    val seniorityYears: Int = employee.seniorityYears(month.atEndOfMonth()),
    // --- Profil de rubriques de l'entreprise (null = moteur standard)
    val profile: tn.smartrh.core.payroll.profile.PayrollProfile? = null,
    val variables: tn.smartrh.core.payroll.profile.MonthlyVariables? = null,
    /** Cumuls de l'année avant ce mois (bulletins précédents + reprise). */
    val priorCumuls: YearCumuls = YearCumuls(),
    val header: PayslipHeader? = null,
    /** Taux horaire explicite (salarié ou grille). */
    val hourlyRate: BigDecimal? = null,
    /** Jours de congé payé pris dans le mois. */
    val paidLeaveDays: BigDecimal = BigDecimal.ZERO,
    /** Jours fériés chômés payés du mois (tombant un jour ouvrable). */
    val paidHolidayDays: Int = 0,
)

/**
 * Moteur de paie tunisien paramétrable. Toutes les valeurs légales proviennent de la bibliothèque de règles
 * versionnées ; chaque ligne du bulletin porte l'explication du calcul et la version de règle utilisée.
 */
class PayrollEngine(private val rules: RuleLibrary) {

    private class Ctx(val month: YearMonth, val mode: ResolveMode, val pinned: Map<String, String>, val lib: RuleLibrary) {
        val used = linkedMapOf<String, String>()
        val warnings = mutableListOf<PayWarning>()
        fun rule(code: String, requiredFor: String? = null, blockingIfMissing: Boolean = true): RuleVersion? {
            val res = lib.resolve(code, month.atDay(1), mode, pinned)
            res.rule?.let { used[code] = "${it.ref}|${it.id}" }
            if (res.warning != null) {
                val msg = if (requiredFor != null) "$requiredFor : ${res.warning}" else res.warning
                warnings += PayWarning(msg, res.blocking && blockingIfMissing)
            }
            return res.rule?.takeIf { it.hasValue }
        }
    }

    fun compute(input: PayrollInput, mode: ResolveMode = ResolveMode.SIMULATION, pinned: Map<String, String> = emptyMap(), computedBy: String = ""): Payslip {
        if (input.profile != null) return tn.smartrh.core.payroll.profile.ProfileEngine(rules).compute(input, mode, pinned, computedBy)
        val ctx = Ctx(input.month, mode, pinned, rules)
        val e = input.employee
        val lines = mutableListOf<PayLine>()
        val w = ctx.warnings

        // ---------- Salaire de base, horaire, journalier
        val base = (input.baseSalary ?: Money.ZERO).r3()
        if (input.baseSalary == null) w += PayWarning("Salaire de base introuvable : vérifier l'affectation dans la grille et la version de grille en vigueur.", true)
        val smig = ctx.rule(if (e.regime == WorkRegime.H48) C.SMIG_48H_MENSUEL else C.SMIG_40H_MENSUEL, "Contrôle SMIG", blockingIfMissing = false)
        if (smig != null && input.baseSalary != null && base < smig.value!!.r3())
            w += PayWarning("Salaire de base ${f(base)} inférieur au SMIG ${e.regime.label} (${f(smig.value)}, ${smig.ref}).", true)

        val hoursRule = ctx.rule(if (e.regime == WorkRegime.H48) C.HEURES_MENSUELLES_48H else C.HEURES_MENSUELLES_40H, "Salaire horaire")
        val monthlyHours = hoursRule?.value
        val hourly = if (monthlyHours != null && monthlyHours.signum() > 0) base.divide(monthlyHours, 6, RoundingMode.HALF_UP) else BigDecimal.ZERO
        val daysRule = ctx.rule(C.JOURS_PAIE_MOIS, "Salaire journalier")
        val days = daysRule?.value
        val daily = if (days != null && days.signum() > 0) base.divide(days, 6, RoundingMode.HALF_UP) else BigDecimal.ZERO

        lines += PayLine("SAL_HORAIRE", "Salaire horaire", LineKind.INFO, base = base, quantity = monthlyHours, amount = hourly.r3(),
            explanation = "${f(base)} / ${monthlyHours?.stripTrailingZeros()?.toPlainString() ?: "?"} h = ${f(hourly.r3())}", ruleRef = hoursRule?.ref)
        lines += PayLine("SAL_JOURNALIER", "Salaire journalier", LineKind.INFO, base = base, quantity = days, amount = daily.r3(),
            explanation = "${f(base)} / ${days?.stripTrailingZeros()?.toPlainString() ?: "?"} j = ${f(daily.r3())}", ruleRef = daysRule?.ref)
        val h = input.hours
        if (h != null) {
            lines += PayLine("H_NORMALES", "Heures normales", LineKind.INFO, quantity = h.normalMinutes.minutesToHours().setScale(2, RoundingMode.HALF_UP),
                explanation = "${Money.formatHours(h.normalMinutes)} sur ${h.workedDays} jour(s) ; nuit ${Money.formatHours(h.nightMinutesTotal)} ; HS ${Money.formatHours(h.overtimeMinutes)}")
        }

        lines += PayLine("SALAIRE_BASE", "Salaire de base", LineKind.GAIN, amount = base, explanation = input.positionLabel)

        if (input.unpaidAbsenceDays.signum() > 0) {
            val amt = (input.unpaidAbsenceDays * daily).r3().negate()
            lines += PayLine("ABSENCE", "Absences non rémunérées", LineKind.GAIN, quantity = input.unpaidAbsenceDays, base = daily.r3(), amount = amt,
                explanation = "${input.unpaidAbsenceDays.stripTrailingZeros().toPlainString()} j × ${f(daily.r3())} = ${f(amt)}")
        }

        // ---------- Ancienneté
        val senRule = ctx.rule(C.PRIME_ANCIENNETE, "Prime d'ancienneté", blockingIfMissing = false)
        if (senRule != null) {
            val rate = bracketRate(senRule.brackets, BigDecimal(input.seniorityYears))
            if (rate != null && rate.signum() > 0) {
                val amt = (base * rate).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP)
                lines += PayLine("PRIME_ANCIENNETE", "Prime d'ancienneté", LineKind.GAIN, base = base, rate = rate, quantity = BigDecimal(input.seniorityYears), amount = amt,
                    explanation = "${input.seniorityYears} an(s) → ${fr(rate)} × ${f(base)} = ${f(amt)}", ruleRef = senRule.ref)
            }
        }

        // ---------- Heures supplémentaires, nuit, fériés, repos
        if (h != null) {
            fun majLine(code: String, label: String, minutes: Long, ruleCode: String, premiumOnly: Boolean) {
                if (minutes <= 0) return
                val hrs = minutes.minutesToHours()
                val r = ctx.rule(ruleCode, label)
                val rate = r?.value
                val amt = if (premiumOnly) (hrs * hourly * (rate ?: BigDecimal.ZERO)).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP)
                else (hrs * hourly * (Money.HUNDRED + (rate ?: BigDecimal.ZERO))).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP)
                val hs = hrs.setScale(2, RoundingMode.HALF_UP)
                val expl = if (premiumOnly) "${hs.toPlainString()} h × ${f(hourly.r3())} × ${fr(rate)} = ${f(amt)}"
                else "${hs.toPlainString()} h × ${f(hourly.r3())} × (1 + ${fr(rate)}) = ${f(amt)}"
                lines += PayLine(code, label, LineKind.GAIN, quantity = hs, base = hourly.r3(), rate = rate, amount = amt,
                    explanation = if (rate == null) "$expl — MAJORATION NON RENSEIGNÉE" else expl, ruleRef = r?.ref)
            }
            majLine("HS_JOUR", "Heures supplémentaires", h.overtimeDayMinutes, C.MAJ_HS, false)
            majLine("HS_NUIT", "Heures supplémentaires de nuit", h.overtimeNightMinutes, C.MAJ_HS_NUIT, false)
            majLine("H_REPOS", "Heures travaillées le jour de repos", h.restDayMinutes, C.MAJ_HS_REPOS, false)
            majLine("H_FERIE", "Heures travaillées un jour férié", h.holidayMinutes, C.MAJ_FERIE_TRAVAILLE, false)
            majLine("PRIME_NUIT", "Majoration de nuit (heures normales)", h.nightNormalMinutes, C.MAJ_NUIT, true)
            if (h.incompleteSessions > 0) w += PayWarning("${h.incompleteSessions} poste(s) sans pointage de sortie non comptabilisé(s) : corriger les pointages.", true)
            ctx.rule(C.HS_PLAFOND_HEBDO, blockingIfMissing = false)?.value?.let { cap ->
                h.weeklyOvertime.filter { it.value.minutesToHours() > cap }.forEach { (wk, m) ->
                    w += PayWarning("Semaine du $wk : ${Money.formatHours(m)} d'heures supplémentaires, au-delà du plafond de ${cap.toPlainString()} h.", false)
                }
            }
        }

        // ---------- Primes et indemnités
        input.items.filter { it.category != ItemCategory.RETENUE }.forEach {
            lines += PayLine(it.code, it.label, LineKind.GAIN, amount = it.amount.r3(), cotisable = it.cotisable, imposable = it.imposable,
                explanation = "${it.category.label} — ${if (it.cotisable) "soumise" else "non soumise"} CNSS, ${if (it.imposable) "imposable" else "non imposable"}")
        }

        val gains = lines.filter { it.kind == LineKind.GAIN }
        val gross = gains.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val cotisable = gains.filter { it.cotisable }.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val imposableGross = gains.filter { it.imposable }.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        lines += PayLine("BRUT", "Salaire brut", LineKind.TOTAL, amount = gross, explanation = "Somme des gains")

        // ---------- CNSS salarié
        val cnssR = ctx.rule(C.CNSS_SALARIE, "CNSS")
        val cnss = if (cnssR != null) (cotisable * cnssR.value!!).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP) else Money.ZERO
        lines += PayLine("CNSS", "Cotisation CNSS salariale", LineKind.RETENUE_SALARIALE, base = cotisable, rate = cnssR?.value, amount = cnss,
            explanation = "${f(cotisable)} × ${fr(cnssR?.value)} = ${f(cnss)}", ruleRef = cnssR?.ref)

        // ---------- IRPP (annualisation)
        val taxableMonthly = (imposableGross - cnss).max(Money.ZERO).r3()
        val annualGross = (taxableMonthly * BigDecimal(12)).r3()
        val fpR = ctx.rule(C.FRAIS_PRO, "IRPP")
        var fraisPro = if (fpR != null) (annualGross * fpR.value!!).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP) else Money.ZERO
        if (fpR?.cap != null && fraisPro > fpR.cap) fraisPro = fpR.cap.r3()
        var family = Money.ZERO
        val familyExpl = mutableListOf<String>()
        if (e.headOfFamily) ctx.rule(C.DED_CHEF_FAMILLE, "IRPP")?.value?.let { family += it; familyExpl += "chef de famille ${f(it)}" }
        if (e.dependentChildren > 0) {
            val per = ctx.rule(C.DED_ENFANT, "IRPP")?.value
            val max = ctx.rule(C.DED_ENFANT_MAX, "IRPP")?.value?.toInt()
            if (per != null && max != null) {
                val n = minOf(e.dependentChildren, max)
                family += per * BigDecimal(n); familyExpl += "$n enfant(s) × ${f(per)}"
            }
        }
        val annualTaxable = (annualGross - fraisPro - family).max(Money.ZERO).r3()
        val barR = ctx.rule(C.IRPP_BAREME, "IRPP")
        val irppAnnual = if (barR != null) progressiveTax(barR.brackets, annualTaxable) else Money.ZERO
        val irpp = irppAnnual.divide(BigDecimal(12), 3, RoundingMode.HALF_UP)
        lines += PayLine("IMPOSABLE", "Salaire imposable du mois", LineKind.INFO, amount = taxableMonthly, explanation = "${f(imposableGross)} imposable − CNSS ${f(cnss)}")
        lines += PayLine("IRPP", "Retenue IRPP", LineKind.RETENUE_SALARIALE, base = annualTaxable, amount = irpp, ruleRef = barR?.ref,
            explanation = "Annuel : ${f(taxableMonthly)} × 12 = ${f(annualGross)} − frais pro ${f(fraisPro)}" +
                (if (familyExpl.isNotEmpty()) " − ${familyExpl.joinToString(" − ")}" else "") +
                " = ${f(annualTaxable)} → impôt annuel ${f(irppAnnual)} / 12 = ${f(irpp)}")

        // ---------- CSS
        val cssR = ctx.rule(C.CSS_TAUX, "CSS")
        val css = if (cssR != null && irppAnnual.signum() > 0) (annualTaxable * cssR.value!!).divide(BigDecimal(1200), 3, RoundingMode.HALF_UP) else Money.ZERO
        lines += PayLine("CSS", "Contribution sociale de solidarité", LineKind.RETENUE_SALARIALE, base = annualTaxable, rate = cssR?.value, amount = css, ruleRef = cssR?.ref,
            explanation = if (irppAnnual.signum() == 0) "Revenu non imposable : CSS non retenue"
            else "${f(annualTaxable)} × ${fr(cssR?.value)} / 12 = ${f(css)}")

        val net = (gross - cnss - irpp - css).r3()
        lines += PayLine("NET", "Salaire net", LineKind.TOTAL, amount = net, explanation = "${f(gross)} − ${f(cnss)} − ${f(irpp)} − ${f(css)}")

        // ---------- Avances, prêts, retenues diverses
        var other = Money.ZERO
        input.advances.forEach { a ->
            lines += PayLine("AVANCE", "Avance sur salaire du ${a.date}", LineKind.RETENUE_DIVERSE, amount = a.amount.r3(), explanation = "Avance accordée")
            other += a.amount
        }
        input.installments.forEach { (l, i) ->
            lines += PayLine("PRET", "${l.label} — échéance ${i.month}", LineKind.RETENUE_DIVERSE, amount = i.amount.r3(),
                explanation = "Restant dû après retenue : ${f((l.remaining - i.amount).r3())}")
            other += i.amount
        }
        input.items.filter { it.category == ItemCategory.RETENUE }.forEach {
            lines += PayLine(it.code, it.label, LineKind.RETENUE_DIVERSE, amount = it.amount.r3(), explanation = "Retenue diverse")
            other += it.amount
        }
        other = other.r3()
        val netToPay = (net - other).r3()
        if (netToPay.signum() < 0) w += PayWarning("Net à payer négatif (${f(netToPay)}) : revoir les retenues.", true)
        lines += PayLine("NET_A_PAYER", "Net à payer", LineKind.TOTAL, amount = netToPay, explanation = if (other.signum() > 0) "${f(net)} − ${f(other)}" else "")

        // ---------- Charges patronales
        var employer = Money.ZERO
        fun patronal(code: String, label: String, ruleCode: String, assiette: BigDecimal) {
            val r = ctx.rule(ruleCode, "Coût employeur", blockingIfMissing = false) ?: return
            val amt = (assiette * r.value!!).divide(Money.HUNDRED, 3, RoundingMode.HALF_UP)
            employer += amt
            lines += PayLine(code, label, LineKind.PATRONAL, base = assiette, rate = r.value, amount = amt, ruleRef = r.ref, explanation = "${f(assiette)} × ${fr(r.value)}")
        }
        patronal("CNSS_PAT", "CNSS part patronale", C.CNSS_PATRONAL, cotisable)
        patronal("AT", "Accident du travail", C.ACCIDENT_TRAVAIL, cotisable)
        patronal("TFP", "Taxe de formation professionnelle", C.TFP, gross)
        patronal("FOPROLOS", "FOPROLOS", C.FOPROLOS, gross)
        employer = employer.r3()
        lines += PayLine("COUT_TOTAL", "Coût total employeur", LineKind.TOTAL, amount = (gross + employer).r3(), explanation = "${f(gross)} + ${f(employer)}")

        if (mode == ResolveMode.VALIDATION) {
            ctx.used.forEach { (code, ref) ->
                val r = rules.byId(ref.substringAfter('|'))
                if (r != null && r.status != RuleStatus.VALIDEE && w.none { it.message.contains(r.ref) })
                    w += PayWarning("Règle $code (${r.ref}) non validée.", true)
            }
        }

        return Payslip(
            employeeId = e.id, employeeName = e.fullName, matricule = e.matricule, month = input.month,
            positionLabel = input.positionLabel, regimeLabel = e.regime.label, lines = lines,
            baseSalary = base, hourlyRate = hourly.r3(), dailyRate = daily.r3(), gross = gross, cotisableBase = cotisable, cnssEmployee = cnss,
            taxableMonthly = taxableMonthly, annualTaxable = annualTaxable, irpp = irpp, css = css, net = net, otherDeductions = other,
            netToPay = netToPay, employerCharges = employer, totalCost = (gross + employer).r3(), rulesUsed = ctx.used.toMap(),
            warnings = w.distinct(), hours = input.hours, seniorityYears = input.seniorityYears, computedBy = computedBy,
            header = input.header,
            cumuls = input.priorCumuls + YearCumuls(1, gross, taxableMonthly, cnss, irpp, css, net),
        )
    }

    companion object {
        /** Impôt progressif par tranches [from, to[. */
        fun progressiveTax(brackets: List<Bracket>, income: BigDecimal): BigDecimal {
            var tax = BigDecimal.ZERO
            for (b in brackets.sortedBy { it.from }) {
                if (income <= b.from) break
                val upper = if (b.to == null) income else income.min(b.to)
                tax += (upper - b.from) * b.rate / Money.HUNDRED
            }
            return tax.setScale(3, RoundingMode.HALF_UP)
        }

        fun bracketRate(brackets: List<Bracket>, x: BigDecimal): BigDecimal? =
            brackets.firstOrNull { x >= it.from && (it.to == null || x < it.to) }?.rate
    }
}
