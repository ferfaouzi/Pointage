package tn.smartrh.core

import tn.smartrh.core.store.Cols
import tn.smartrh.core.time.Punch
import tn.smartrh.core.time.PunchType
import java.math.BigDecimal
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AssistantTest {
    @Test fun `assistant - explique, repond, detecte, prevoit, sans rien modifier`() {
        val f = Fixture(); f.setupCompany(); f.validateAllRules()
        val e = f.employee("e1", "001", "t-central", echelon = "e-os1-1")
        for (m in 6..11) {
            val month = YearMonth.of(2026, m)
            var d = month.atDay(1)
            while (!d.isAfter(month.atEndOfMonth())) {
                if (d.dayOfWeek.value != 7) {
                    f.store.put(Cols.PUNCHES, Punch(employeeId = "e1", at = d.atTime(8, 0), type = PunchType.ENTREE), "t", "D")
                    f.store.put(Cols.PUNCHES, Punch(employeeId = "e1", at = d.atTime(16, 30).plusHours(if (m == 11) 2 else 0), type = PunchType.SORTIE), "t", "D")
                }
                d = d.plusDays(1)
            }
            if (m == 11) f.hr.saveMonthlyItems(f.paie, "e1", month, listOf(tn.smartrh.core.payroll.PayItem("PR", "Prime exceptionnelle", BigDecimal("900"))))
            f.hr.payroll.saveDraft(f.paie, f.hr.simulate(f.paie, e, month))
        }
        val seqBefore = f.store.maxSeq()
        val a = f.hr.assistant(f.paie)
        val slip = f.hr.payslips(YearMonth.of(2026, 11)).single()
        val ex = a.explainPayslip(slip)
        assertTrue(ex.contains("Net à payer") && ex.contains("CNSS"))
        assertTrue(a.answer("Quel est le taux CNSS ?").contains("9.68"))
        assertTrue(a.answer("barème irpp").contains("5000"))
        assertTrue(a.answer("solde de congé de NOM001 Prénom001").contains("solde"))
        assertTrue(a.salaryAnomalies().any { it.month == YearMonth.of(2026, 11) })
        assertTrue(a.overtimeAnalysis(YearMonth.of(2026, 11)).contains("Heures supplémentaires"))
        assertEquals(6, a.forecast(6).size)
        assertTrue(a.monthlyReport(YearMonth.of(2026, 11)).contains("RAPPORT MENSUEL"))
        assertTrue(a.compareCosts(YearMonth.of(2026, 10), YearMonth.of(2026, 11)).contains("Coût total"))
        assertEquals(seqBefore, f.store.maxSeq()) // l'assistant n'écrit rien (lecture seule)
    }
}
