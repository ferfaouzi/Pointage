package tn.smartrh.core.payroll.profile

import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.PayLine
import tn.smartrh.core.payroll.PayWarning
import tn.smartrh.core.payroll.PayrollEngine
import tn.smartrh.core.payroll.PayrollInput
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.YearCumuls
import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.rules.RuleCodes as C
import tn.smartrh.core.rules.RuleLibrary
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.Money.format as f
import tn.smartrh.core.util.Money.formatRate as fr
import tn.smartrh.core.util.r3
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Moteur de paie par rubriques paramétrables (profil de l'entreprise).
 *
 * Ordre de calcul, identique aux bulletins de référence :
 *  1. gains du brut (heures × taux × %, montants fixes, prorata, montants saisis) → salaire brut ;
 *  2. CNSS salariale sur les gains soumis ;
 *  3. gains hors brut (après CNSS) → salaire imposable = brut − CNSS + gains hors brut imposables ;
 *  4. IRPP (méthode du profil) et CSS → salaire net ;
 *  5. retenues après net (prêts, avances, retenues saisies) → net à payer.
 * Toutes les valeurs légales (CNSS, barème IRPP, déductions, CSS) viennent de la bibliothèque de règles versionnées.
 */
class ProfileEngine(private val rules: RuleLibrary) {

    private val h100 = Money.HUNDRED

    fun compute(input: PayrollInput, mode: ResolveMode, pinned: Map<String, String>, computedBy: String): Payslip {
        val profile = requireNotNull(input.profile)
        val e = input.employee
        val v = input.variables
        val used = linkedMapOf<String, String>()
        val w = mutableListOf<PayWarning>()
        val lines = mutableListOf<PayLine>()

        fun rule(code: String, requiredFor: String, blocking: Boolean = true): RuleVersion? {
            val res = rules.resolve(code, input.month.atDay(1), mode, pinned)
            res.rule?.let { used[code] = "${it.ref}|${it.id}" }
            if (res.warning != null) w += PayWarning("$requiredFor : ${res.warning}", res.blocking && blocking)
            return res.rule?.takeIf { it.hasValue }
        }
        used["PROFIL"] = "${profile.ref}|${profile.id}"

        // ---------- Taux horaire
        val monthlyHours = profile.monthlyHours
            ?: rule(if (e.regime == WorkRegime.H48) C.HEURES_MENSUELLES_48H else C.HEURES_MENSUELLES_40H, "Taux horaire")?.value
        val base = input.baseSalary?.r3()
        val hourly: BigDecimal = when {
            input.hourlyRate != null -> input.hourlyRate.setScale(3, RoundingMode.HALF_UP)
            base != null && monthlyHours != null && monthlyHours.signum() > 0 -> base.divide(monthlyHours, 3, RoundingMode.HALF_UP)
            else -> { w += PayWarning("Taux horaire introuvable : renseigner le taux horaire du salarié ou la grille.", true); Money.ZERO }
        }
        val hoursPerDay = profile.hoursPerDay
            ?: if (monthlyHours != null && profile.workingDays != null && profile.workingDays.signum() > 0)
                monthlyHours.divide(profile.workingDays, 2, RoundingMode.DOWN) else null
        val smig = rule(if (e.regime == WorkRegime.H48) C.SMIG_48H_HORAIRE else C.SMIG_40H_HORAIRE, "Contrôle SMIG", blocking = false)
        if (smig != null && hourly.signum() > 0 && hourly < smig.value!!.r3())
            w += PayWarning("Taux horaire ${f(hourly)} inférieur au SMIG horaire ${e.regime.label} (${f(smig.value)}).", true)

        // ---------- Quantités issues du pointage
        val h = input.hours
        fun hrs(min: Long) = BigDecimal(min).divide(BigDecimal(60), 2, RoundingMode.HALF_UP)
        val tier1 = profile.overtimeTier1WeeklyHours
        val (ot1, ot2) = if (h == null) Money.ZERO to Money.ZERO else if (tier1 == null) hrs(h.overtimeMinutes) to Money.ZERO else {
            val cap = tier1.multiply(BigDecimal(60)).toLong()
            hrs(h.weeklyOvertime.values.sumOf { minOf(it, cap) }) to hrs(h.weeklyOvertime.values.sumOf { (it - cap).coerceAtLeast(0) })
        }
        fun fromSource(src: HourSource): BigDecimal? = when (src) {
            HourSource.SAISIE -> null
            HourSource.NORMALES -> h?.let { hrs(it.normalMinutes) }
            HourSource.NUIT -> h?.let { hrs(it.nightMinutesTotal) }
            HourSource.HS_TAUX1 -> h?.let { ot1 }
            HourSource.HS_TAUX2 -> h?.let { ot2 }
            HourSource.CONGES -> hoursPerDay?.let { (input.paidLeaveDays * it).setScale(2, RoundingMode.HALF_UP) }
            HourSource.FERIES_TRAVAILLES -> h?.let { hrs(it.holidayMinutes) }
            HourSource.FERIES -> hoursPerDay?.let { (BigDecimal(input.paidHolidayDays) * it).setScale(2, RoundingMode.HALF_UP) }
        }
        if (h != null && tier1 == null && h.overtimeMinutes > 0 && profile.rubriques.any { it.active && it.hourSource == HourSource.HS_TAUX2 })
            w += PayWarning("Seuil des heures supplémentaires au 2e taux non paramétré : toutes les HS du pointage sont au 1er taux. Saisir les quantités ou renseigner le seuil.", false)
        if (h != null && h.incompleteSessions > 0) w += PayWarning("${h.incompleteSessions} poste(s) sans pointage de sortie : corriger les pointages.", true)

        val prorataNum = v?.prorataNumerator
        val prorataDen = v?.prorataDenominator

        fun amountOf(r: RubriqueDef): Triple<BigDecimal, BigDecimal?, String>? {
            val override = v?.amounts?.get(r.code)
            return when (r.calc) {
                CalcMode.HEURES_X_TAUX -> {
                    val q = v?.quantities?.get(r.code) ?: fromSource(r.hourSource) ?: return null
                    if (q.signum() == 0) return null
                    val pct = r.percent ?: return null
                    val amt = (q * hourly * pct).divide(h100, 3, RoundingMode.HALF_UP)
                    val src = if (v?.quantities?.containsKey(r.code) == true) "saisie" else r.hourSource.label.lowercase()
                    Triple(amt, q, "${q.toPlainString()} h × ${f(hourly)} × ${fr(pct)} = ${f(amt)} (quantité : $src)")
                }
                CalcMode.MONTANT_FIXE -> {
                    val amt = (override ?: r.fixedAmount ?: return null).r3()
                    Triple(amt, null, if (override != null) "Montant saisi ${f(amt)} (remplace le montant fixe)" else "Montant fixe ${f(amt)}")
                }
                CalcMode.MONTANT_FIXE_PRORATA -> {
                    if (override != null) return Triple(override.r3(), null, "Montant saisi ${f(override.r3())}")
                    val fixed = r.fixedAmount ?: return null
                    if (prorataNum != null && prorataDen != null && prorataDen.signum() > 0 && prorataNum.compareTo(prorataDen) != 0) {
                        val amt = (fixed * prorataNum).divide(prorataDen, 3, RoundingMode.HALF_UP)
                        Triple(amt, null, "${f(fixed)} × ${prorataNum.stripTrailingZeros().toPlainString()}/${prorataDen.stripTrailingZeros().toPlainString()} = ${f(amt)}")
                    } else Triple(fixed.r3(), null, "Montant fixe ${f(fixed.r3())} (mois complet)")
                }
                CalcMode.MONTANT_SAISI -> {
                    val amt = override ?: return null
                    if (amt.signum() == 0) return null
                    Triple(amt.r3(), null, "Montant saisi ${f(amt.r3())}")
                }
            }
        }

        fun note(r: RubriqueDef, expl: String) = if (r.confirmed) expl else "$expl — règle à confirmer${if (r.note.isNotBlank()) " : ${r.note}" else ""}"

        val active = profile.active()
        // ---------- 1. Gains du brut
        for (r in active.filter { it.nature == RubriqueNature.GAIN }) {
            val (amt, q, expl) = amountOf(r) ?: continue
            lines += PayLine(r.code, r.label, LineKind.GAIN, quantity = q, base = if (q != null) hourly else null, rate = r.percent.takeIf { q != null },
                amount = amt, explanation = note(r, expl), ruleRef = profile.ref, cotisable = r.cotisable, imposable = r.imposable,
                printCode = r.printCode.ifBlank { null }, unit = if (q != null) "H" else null)
            if (!r.confirmed) w += PayWarning("Rubrique « ${r.label} » : règle à confirmer par l'entreprise.", false)
        }
        // Éléments variables du moteur standard (primes ponctuelles) : conservés.
        input.items.filter { it.category != tn.smartrh.core.payroll.ItemCategory.RETENUE }.forEach {
            lines += PayLine(it.code, it.label, LineKind.GAIN, amount = it.amount.r3(), cotisable = it.cotisable, imposable = it.imposable,
                outsideGross = !it.cotisable, explanation = "${it.category.label} — ${if (it.cotisable) "soumise" else "non soumise"} CNSS")
        }
        val inGross = lines.filter { it.kind == LineKind.GAIN && !it.outsideGross }
        val gross = inGross.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val cotisable = inGross.filter { it.cotisable }.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        lines += PayLine("BRUT", "Salaire brut", LineKind.TOTAL, amount = gross, explanation = "Somme des gains du brut")

        // ---------- 2. CNSS
        val cnssR = rule(C.CNSS_SALARIE, "CNSS")
        val cnss = if (cnssR != null) (cotisable * cnssR.value!!).divide(h100, 3, RoundingMode.HALF_UP) else Money.ZERO
        lines += PayLine("CNSS", "C.N.S.S. COMPLETE", LineKind.RETENUE_SALARIALE, base = cotisable, rate = cnssR?.value, amount = cnss,
            explanation = "${f(cotisable)} × ${fr(cnssR?.value)} = ${f(cnss)}", ruleRef = cnssR?.ref)

        // ---------- 3. Gains hors brut
        for (r in active.filter { it.nature == RubriqueNature.GAIN_HORS_BRUT }) {
            val (amt, q, expl) = amountOf(r) ?: continue
            lines += PayLine(r.code, r.label, LineKind.GAIN, quantity = q, amount = amt, explanation = note(r, "$expl — versé après CNSS"), ruleRef = profile.ref,
                cotisable = false, imposable = r.imposable, printCode = r.printCode.ifBlank { null }, unit = if (q != null) "H" else null, outsideGross = true)
        }
        val outside = lines.filter { it.kind == LineKind.GAIN && it.outsideGross }
        val extraGains = outside.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val extraTaxable = outside.filter { it.imposable }.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val grossNonTaxable = inGross.filter { !it.imposable }.fold(Money.ZERO) { a, l -> a + l.amount }.r3()
        val taxable = (gross - cnss + extraTaxable - grossNonTaxable).max(Money.ZERO).r3()
        lines += PayLine("IMPOSABLE", "Salaire imposable", LineKind.TOTAL, amount = taxable,
            explanation = "${f(gross)} − ${f(cnss)}" + (if (extraTaxable.signum() > 0) " + ${f(extraTaxable)}" else "") +
                (if (grossNonTaxable.signum() > 0) " − ${f(grossNonTaxable)} non imposable" else "") + " = ${f(taxable)}")

        // ---------- 4. IRPP et CSS
        val fpR = rule(C.FRAIS_PRO, "IRPP")
        var family = Money.ZERO
        if (e.headOfFamily) rule(C.DED_CHEF_FAMILLE, "IRPP")?.value?.let { family += it }
        if (e.dependentChildren > 0) {
            val per = rule(C.DED_ENFANT, "IRPP")?.value
            val max = rule(C.DED_ENFANT_MAX, "IRPP")?.value?.toInt()
            if (per != null && max != null) family += per * BigDecimal(minOf(e.dependentChildren, max))
        }
        if (e.studentChildren > 0 || e.infirmChildren > 0)
            w += PayWarning("Enfants étudiants ou infirmes : déductions spécifiques non paramétrées dans les règles (à saisir avant validation).", false)
        val barR = rule(C.IRPP_BAREME, "IRPP")
        val cssR = rule(C.CSS_TAUX, "CSS")
        fun netBase(annual: BigDecimal): BigDecimal {
            var fp = if (fpR != null) (annual * fpR.value!!).divide(h100, 3, RoundingMode.HALF_UP) else Money.ZERO
            if (fpR?.cap != null && fp > fpR.cap) fp = fpR.cap.r3()
            return (annual - fp - family).max(Money.ZERO).r3()
        }
        fun tax(annual: BigDecimal) = if (barR != null) PayrollEngine.progressiveTax(barR.brackets, netBase(annual)) else Money.ZERO
        fun cssOf(annual: BigDecimal) = if (cssR != null && tax(annual).signum() > 0) (netBase(annual) * cssR.value!!).divide(h100, 3, RoundingMode.HALF_UP) else Money.ZERO

        val prior = input.priorCumuls
        val irppCalc: BigDecimal
        val cssCalc: BigDecimal
        val irppExpl: String
        when (profile.irppMethod) {
            IrppMethod.MENSUELLE_ANNUALISEE -> {
                val annual = (taxable * BigDecimal(12)).r3()
                val t = tax(annual)
                irppCalc = t.divide(BigDecimal(12), 3, RoundingMode.HALF_UP)
                cssCalc = cssOf(annual).divide(BigDecimal(12), 3, RoundingMode.HALF_UP)
                irppExpl = "${f(taxable)} × 12 = ${f(annual)} → base nette ${f(netBase(annual))} → impôt annuel ${f(t)} / 12 = ${f(irppCalc)}"
            }
            IrppMethod.ANNUELLE_CUMULEE -> {
                val n = prior.months + 1
                val cumul = (prior.taxable + taxable).r3()
                val annual = cumul.multiply(BigDecimal(12)).divide(BigDecimal(n), 3, RoundingMode.HALF_UP)
                val dueToDate = tax(annual).multiply(BigDecimal(n)).divide(BigDecimal(12), 3, RoundingMode.HALF_UP)
                val cssToDate = cssOf(annual).multiply(BigDecimal(n)).divide(BigDecimal(12), 3, RoundingMode.HALF_UP)
                irppCalc = (dueToDate - prior.irpp).r3()
                cssCalc = (cssToDate - prior.css).max(Money.ZERO).r3()
                irppExpl = "Cumul imposable $n mois ${f(cumul)} × 12 / $n = ${f(annual)} → impôt annuel ${f(tax(annual))} × $n/12 = ${f(dueToDate)} − déjà retenu ${f(prior.irpp)} = ${f(irppCalc)}"
                if (prior.months == 0 && input.month.monthValue > 1)
                    w += PayWarning("IRPP annuel cumulé : aucun cumul des mois précédents (bulletins ou reprise de cumuls). Le calcul suppose un premier mois d'activité.", true)
            }
        }
        if (!profile.irppMethodConfirmed) w += PayWarning("Méthode IRPP « ${profile.irppMethod.label} » non confirmée par l'entreprise.", false)
        val irpp = v?.irppOverride?.r3() ?: irppCalc
        val css = v?.cssOverride?.r3() ?: cssCalc
        if (v?.irppOverride != null || v?.cssOverride != null) {
            if (v.overrideReason.isBlank()) w += PayWarning("IRPP/CSS repris sans justification.", true)
            else w += PayWarning("IRPP/CSS repris manuellement : ${v.overrideReason} (calculé : IRPP ${f(irppCalc)}, CSS ${f(cssCalc)}).", false)
        }
        lines += PayLine("IRPP", "IRPP (Formule Annuelle)", LineKind.RETENUE_SALARIALE, amount = irpp, ruleRef = barR?.ref,
            explanation = if (v?.irppOverride != null) "Montant repris : ${v.overrideReason} (calcul : ${f(irppCalc)} ; $irppExpl)" else irppExpl)
        lines += PayLine("CSS", "contri.social.solid.", LineKind.RETENUE_SALARIALE, rate = cssR?.value, amount = css, ruleRef = cssR?.ref,
            explanation = if (v?.cssOverride != null) "Montant repris : ${v.overrideReason} (calcul : ${f(cssCalc)})" else "Taux ${fr(cssR?.value)} sur la base nette annuelle, ramené au mois")
        val net = (taxable - irpp - css + (extraGains - extraTaxable) + grossNonTaxable).r3()
        lines += PayLine("NET", "Salaire net", LineKind.TOTAL, amount = net, explanation = "${f(taxable)} − ${f(irpp)} − ${f(css)}")

        // ---------- 5. Retenues après net
        var other = Money.ZERO
        input.installments.forEach { (l, i) ->
            lines += PayLine("PRET", l.label, LineKind.RETENUE_DIVERSE, amount = i.amount.r3(), printCode = l.printCode.ifBlank { null },
                explanation = "Échéance ${i.month} — restant dû après retenue ${f((l.remaining - i.amount).r3())}")
            other += i.amount
        }
        input.advances.forEach { a ->
            lines += PayLine("AVANCE", "Avance sur salaire du ${a.date}", LineKind.RETENUE_DIVERSE, amount = a.amount.r3(), explanation = "Avance accordée")
            other += a.amount
        }
        for (r in active.filter { it.nature == RubriqueNature.RETENUE }) {
            val (amt, _, expl) = amountOf(r) ?: continue
            lines += PayLine(r.code, r.label, LineKind.RETENUE_DIVERSE, amount = amt, printCode = r.printCode.ifBlank { null }, explanation = note(r, expl), ruleRef = profile.ref)
            other += amt
        }
        input.items.filter { it.category == tn.smartrh.core.payroll.ItemCategory.RETENUE }.forEach {
            lines += PayLine(it.code, it.label, LineKind.RETENUE_DIVERSE, amount = it.amount.r3(), explanation = "Retenue diverse"); other += it.amount
        }
        other = other.r3()
        val netToPay = (net - other).r3()
        if (netToPay.signum() < 0) w += PayWarning("Net à payer négatif (${f(netToPay)}).", true)
        lines += PayLine("NET_A_PAYER", "Net à payer", LineKind.TOTAL, amount = netToPay, explanation = if (other.signum() > 0) "${f(net)} − ${f(other)}" else "")

        // ---------- Charges patronales (information, non imprimées sur le modèle industriel)
        var employer = Money.ZERO
        fun patronal(code: String, label: String, ruleCode: String, assiette: BigDecimal) {
            val r = rule(ruleCode, "Coût employeur", blocking = false) ?: return
            val amt = (assiette * r.value!!).divide(h100, 3, RoundingMode.HALF_UP)
            employer += amt
            lines += PayLine(code, label, LineKind.PATRONAL, base = assiette, rate = r.value, amount = amt, ruleRef = r.ref, explanation = "${f(assiette)} × ${fr(r.value)}")
        }
        patronal("CNSS_PAT", "CNSS part patronale", C.CNSS_PATRONAL, cotisable)
        patronal("AT", "Accident du travail", C.ACCIDENT_TRAVAIL, cotisable)
        patronal("TFP", "Taxe de formation professionnelle", C.TFP, gross)
        patronal("FOPROLOS", "FOPROLOS", C.FOPROLOS, gross)
        employer = employer.r3()

        if (mode == ResolveMode.VALIDATION) {
            used.forEach { (code, ref) ->
                if (code == "PROFIL") return@forEach
                val r = rules.byId(ref.substringAfter('|'))
                if (r != null && r.status != RuleStatus.VALIDEE && w.none { it.message.contains(r.ref) }) w += PayWarning("Règle $code (${r.ref}) non validée.", true)
            }
        }

        val header = input.header?.copy(hourlyRate = hourly, monthlyHours = monthlyHours, workingDays = profile.workingDays)
        return Payslip(
            employeeId = e.id, employeeName = e.fullName, matricule = e.matricule, month = input.month,
            positionLabel = input.positionLabel, regimeLabel = e.regime.label, lines = lines,
            baseSalary = base ?: (hourly * (monthlyHours ?: Money.ZERO)).r3(), hourlyRate = hourly, dailyRate = Money.ZERO,
            gross = gross, cotisableBase = cotisable, cnssEmployee = cnss, taxableMonthly = taxable,
            annualTaxable = (taxable * BigDecimal(12)).r3(), irpp = irpp, css = css, net = net, otherDeductions = other, netToPay = netToPay,
            employerCharges = employer, totalCost = (gross + extraGains + employer).r3(), rulesUsed = used.toMap(), warnings = w.distinct(),
            hours = input.hours, seniorityYears = input.seniorityYears, computedBy = computedBy,
            engine = "PROFIL", profileRef = profile.ref, header = header, extraGains = extraGains,
            cumuls = prior + YearCumuls(1, gross, taxable, cnss, irpp, css, net),
        )
    }
}
