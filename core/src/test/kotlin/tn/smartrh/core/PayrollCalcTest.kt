package tn.smartrh.core

import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.payroll.ItemCategory
import tn.smartrh.core.payroll.PayItem
import tn.smartrh.core.payroll.PayrollEngine
import tn.smartrh.core.payroll.PayrollInput
import tn.smartrh.core.rules.Bracket
import tn.smartrh.core.rules.InMemoryRuleRepository
import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.rules.RuleLibrary
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.rules.TunisianRuleSeed
import tn.smartrh.core.time.HoursSummary
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PayrollCalcTest {
    private fun lib(validated: Boolean = true) = RuleLibrary(InMemoryRuleRepository(TunisianRuleSeed.rules().map { if (validated) it.copy(status = RuleStatus.VALIDEE) else it }))
    private fun bd(s: String) = BigDecimal(s)
    private val emp = Employee("e1", "001", "BEN SALAH", "Ali", hireDate = LocalDate.of(2020, 1, 1), regime = WorkRegime.H48, headOfFamily = true, dependentChildren = 2)

    /** Exemple publié par PwC (Worldwide Tax Summaries, revue 29/06/2026) : 2 000 DT, chef de famille, 2 enfants. */
    @Test fun `exemple PwC - IRPP, CSS et net`() {
        val p = PayrollEngine(lib()).compute(PayrollInput(emp, YearMonth.of(2026, 6), bd("2000"), "Test"), ResolveMode.VALIDATION)
        assertEquals(bd("193.600"), p.cnssEmployee)                 // 2 000 × 9,68 %
        assertEquals(bd("19176.800"), p.annualTaxable)              // 24 000 − 2 323,2 − 2 000 − 300 − 200
        assertEquals(bd("253.683"), p.irpp)                         // 3 044,20 / 12
        assertEquals(bd("7.990"), p.css)                            // 19 176,8 × 0,5 % / 12
        assertEquals(bd("1544.727"), p.netToPay)                    // PwC : 1 544,726 (écart d'arrondi documenté)
        assertTrue(p.warnings.none { it.blocking }, p.warnings.toString())
    }

    @Test fun `bareme IRPP progressif - bornes`() {
        val b = TunisianRuleSeed.rules().first { it.code == "IRPP_BAREME" }.brackets
        assertEquals(bd("0.000"), PayrollEngine.progressiveTax(b, bd("5000")))
        assertEquals(bd("750.000"), PayrollEngine.progressiveTax(b, bd("10000")))
        assertEquals(bd("3250.000"), PayrollEngine.progressiveTax(b, bd("20000")))
        assertEquals(bd("6250.000"), PayrollEngine.progressiveTax(b, bd("30000")))
        assertEquals(bd("9550.000"), PayrollEngine.progressiveTax(b, bd("40000")))
        assertEquals(bd("13150.000"), PayrollEngine.progressiveTax(b, bd("50000")))
        assertEquals(bd("20750.000"), PayrollEngine.progressiveTax(b, bd("70000")))
        assertEquals(bd("32750.000"), PayrollEngine.progressiveTax(b, bd("100000")))
    }

    @Test fun `CSS passe a 1 pourcent en 2027 (version 2 de la regle)`() {
        val l = lib()
        val e = PayrollEngine(l)
        val dec = e.compute(PayrollInput(emp, YearMonth.of(2026, 12), bd("2000"), "Test"))
        val jan = e.compute(PayrollInput(emp, YearMonth.of(2027, 1), bd("2000"), "Test"))
        assertEquals(bd("7.990"), dec.css)
        assertEquals(bd("15.981"), jan.css)  // 19 176,8 × 1 % / 12
        assertTrue(jan.rulesUsed["CSS_TAUX"]!!.startsWith("CSS_TAUX v2"))
    }

    @Test fun `salaire faible non imposable - pas d IRPP ni CSS`() {
        // SMIG régime 40 h : imposable annuel 424,731 × 12 − 10 % = 4 587,09 DT < 5 000 DT (tranche à 0 %)
        val p = PayrollEngine(lib()).compute(PayrollInput(emp.copy(headOfFamily = false, dependentChildren = 0, regime = WorkRegime.H40), YearMonth.of(2026, 3), bd("470.251"), "SMIG"), ResolveMode.VALIDATION)
        assertEquals(bd("45.520"), p.cnssEmployee)
        assertEquals(bd("0.000"), p.irpp); assertEquals(bd("0.000"), p.css)
        assertEquals(bd("424.731"), p.netToPay)
        assertTrue(p.warnings.none { it.blocking }, p.warnings.toString())
    }

    @Test fun `salaire inferieur au SMIG bloque la validation`() {
        val p = PayrollEngine(lib()).compute(PayrollInput(emp, YearMonth.of(2026, 3), bd("500"), "x"), ResolveMode.VALIDATION)
        assertTrue(p.warnings.any { it.blocking && it.message.contains("SMIG") })
    }

    @Test fun `regles en brouillon - simulation possible, validation bloquee`() {
        val e = PayrollEngine(lib(validated = false))
        val sim = e.compute(PayrollInput(emp, YearMonth.of(2026, 6), bd("2000"), "x"), ResolveMode.SIMULATION)
        assertEquals(bd("193.600"), sim.cnssEmployee)
        assertTrue(sim.warnings.none { it.blocking && it.message.contains("CNSS") })
        val v = e.compute(PayrollInput(emp, YearMonth.of(2026, 6), bd("2000"), "x"), ResolveMode.VALIDATION)
        assertTrue(v.warnings.any { it.blocking && it.message.contains("non validée") })
    }

    @Test fun `heures sup sans taux renseigne - bloquant et majoration non inventee`() {
        val h = HoursSummary("e1", YearMonth.of(2026, 6), 26, 0, 0, overtimeDayMinutes = 600)
        val p = PayrollEngine(lib()).compute(PayrollInput(emp, YearMonth.of(2026, 6), bd("2080"), "x", hours = h))
        val l = p.line("HS_JOUR")!!
        assertEquals(bd("100.000"), l.amount)  // 10 h × 10,000 sans majoration
        assertTrue(l.explanation.contains("NON RENSEIGNÉE"))
        assertTrue(p.warnings.any { it.blocking && it.message.contains("Majoration des heures supplémentaires") })
    }

    @Test fun `detail complet - horaire, journalier, HS, nuit, primes, retenues, charges`() {
        val l = lib()
        val rules = l.all().map {
            when (it.code) {
                "MAJ_HS" -> it.copy(value = bd("75")); "MAJ_NUIT" -> it.copy(value = bd("25")); "MAJ_HS_NUIT" -> it.copy(value = bd("100"))
                "ACCIDENT_TRAVAIL" -> it.copy(value = bd("1")); "PRIME_ANCIENNETE" -> it.copy(brackets = listOf(Bracket(bd("5"), null, bd("3")), Bracket(bd("0"), bd("5"), bd("0"))))
                else -> it
            }
        }
        val lib2 = RuleLibrary(InMemoryRuleRepository(rules))
        val h = HoursSummary("e1", YearMonth.of(2026, 6), 26, 12480, 12000, overtimeDayMinutes = 480, overtimeNightMinutes = 120, nightNormalMinutes = 600)
        val items = listOf(PayItem("PRIME_REND", "Prime de rendement", bd("50")), PayItem("TRANSPORT", "Indemnité de transport", bd("30"), cotisable = false, imposable = false),
            PayItem("RET", "Retenue cantine", bd("10"), category = ItemCategory.RETENUE))
        val p = PayrollEngine(lib2).compute(PayrollInput(emp, YearMonth.of(2026, 6), bd("1040"), "x", hours = h, items = items, unpaidAbsenceDays = bd("1"), seniorityYears = 6))
        assertEquals(bd("5.000"), p.hourlyRate)        // 1 040 / 208
        assertEquals(bd("40.000"), p.dailyRate)        // 1 040 / 26
        assertEquals(bd("-40.000"), p.line("ABSENCE")!!.amount)
        assertEquals(bd("31.200"), p.line("PRIME_ANCIENNETE")!!.amount)
        assertEquals(bd("70.000"), p.line("HS_JOUR")!!.amount)     // 8 h × 5 × 1,75
        assertEquals(bd("20.000"), p.line("HS_NUIT")!!.amount)     // 2 h × 5 × 2
        assertEquals(bd("12.500"), p.line("PRIME_NUIT")!!.amount)  // 10 h × 5 × 25 %
        assertEquals(bd("1213.700"), p.gross)
        assertEquals(bd("1183.700"), p.cotisableBase)
        assertEquals(bd("114.582"), p.cnssEmployee)
        assertEquals(p.net - bd("10"), p.netToPay)
        assertEquals(bd("202.058"), p.line("CNSS_PAT")!!.amount) // 1 183,7 × 17,07 %
        assertTrue(p.lines.all { it.explanation.isNotBlank() || it.kind.name == "TOTAL" })
    }

    @Test fun `regime 40h - diviseur 173,333`() {
        val p = PayrollEngine(lib()).compute(PayrollInput(emp.copy(regime = WorkRegime.H40), YearMonth.of(2026, 6), bd("866.665"), "x"))
        assertEquals(bd("5.000"), p.hourlyRate)
    }
}
