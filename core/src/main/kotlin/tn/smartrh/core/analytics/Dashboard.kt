package tn.smartrh.core.analytics

import tn.smartrh.core.employee.Employee
import tn.smartrh.core.leave.LeaveRequest
import tn.smartrh.core.leave.LeaveStatus
import tn.smartrh.core.leave.LeaveType
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.r3
import tn.smartrh.core.util.sumMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

data class Kpi(val label: String, val value: BigDecimal, val previous: BigDecimal? = null, val unit: String = "DT") {
    val deltaPercent: BigDecimal? get() = if (previous == null || previous.signum() == 0) null
        else ((value - previous) * BigDecimal(100)).divide(previous, 2, RoundingMode.HALF_UP)
}

data class Breakdown(val key: String, val amount: BigDecimal, val count: Int)

/** Statistiques RH et paie à partir des bulletins (validés ou simulés), pointages et absences. */
class DashboardService(
    private val employees: List<Employee>,
    /** employeeId -> clé de catégorie (libellé) au mois donné */
    private val categoryOf: (String, YearMonth) -> String,
    /** employeeId -> libellé du département */
    private val departmentOf: (String) -> String,
    /** employeeId -> libellé de l'équipe */
    private val teamOf: (String) -> String,
) {
    private fun mass(l: List<Payslip>) = l.map { it.gross }.sumMoney()

    fun payrollMassByCategory(slips: List<Payslip>, month: YearMonth) =
        slips.filter { it.month == month }.groupBy { categoryOf(it.employeeId, month) }.map { (k, l) -> Breakdown(k, mass(l), l.size) }.sortedByDescending { it.amount }

    fun payrollMassByDepartment(slips: List<Payslip>, month: YearMonth) =
        slips.filter { it.month == month }.groupBy { departmentOf(it.employeeId) }.map { (k, l) -> Breakdown(k, mass(l), l.size) }.sortedByDescending { it.amount }

    fun overtimeCost(slips: List<Payslip>, month: YearMonth) =
        slips.filter { it.month == month }.flatMap { p -> p.lines.filter { it.code in setOf("HS_JOUR", "HS_NUIT", "H_REPOS", "H_FERIE") } }.map { it.amount }.sumMoney()

    fun nightCost(slips: List<Payslip>, month: YearMonth) =
        slips.filter { it.month == month }.flatMap { p -> p.lines.filter { it.code in setOf("PRIME_NUIT", "HS_NUIT") } }.map { it.amount }.sumMoney()

    fun headcountByCategory(month: YearMonth): List<Breakdown> =
        employees.filter { it.isEmployedOn(month.atEndOfMonth()) }.groupBy { categoryOf(it.id, month) }.map { (k, l) -> Breakdown(k, BigDecimal(l.size), l.size) }

    /** Taux d'absentéisme = jours d'absence (hors congé annuel et récupération) / jours théoriques. */
    fun absenteeismRate(month: YearMonth, leaves: List<LeaveRequest>, isWorkingDay: (LocalDate) -> Boolean): BigDecimal {
        val active = employees.filter { it.isEmployedOn(month.atEndOfMonth()) }
        var theoretical = 0; var absent = 0
        var d = month.atDay(1)
        while (!d.isAfter(month.atEndOfMonth())) {
            if (isWorkingDay(d)) for (e in active) {
                if (!e.isEmployedOn(d)) continue
                theoretical++
                if (leaves.any { it.employeeId == e.id && it.active && it.type !in setOf(LeaveType.CONGE_ANNUEL, LeaveType.RECUPERATION, LeaveType.AUTORISATION_SORTIE) &&
                        (it.status == LeaveStatus.APPROUVEE || it.type == LeaveType.ABSENCE_INJUSTIFIEE) && !d.isBefore(it.from) && !d.isAfter(it.to) }) absent++
            }
            d = d.plusDays(1)
        }
        return if (theoretical == 0) BigDecimal.ZERO else BigDecimal(absent * 100).divide(BigDecimal(theoretical), 2, RoundingMode.HALF_UP)
    }

    fun lateByTeam(summaries: List<HoursSummary>) = summaries.groupBy { teamOf(it.employeeId) }
        .map { (k, l) -> Breakdown(k, BigDecimal(l.sumOf { it.lateMinutes }), l.sumOf { it.lateCount }) }.sortedByDescending { it.count }

    fun salaryEvolution(slips: List<Payslip>, from: YearMonth, to: YearMonth): List<Pair<YearMonth, BigDecimal>> {
        val out = mutableListOf<Pair<YearMonth, BigDecimal>>()
        var m = from
        while (!m.isAfter(to)) { out += m to mass(slips.filter { it.month == m }); m = m.plusMonths(1) }
        return out
    }

    fun monthlyKpis(slips: List<Payslip>, month: YearMonth): List<Kpi> {
        val cur = slips.filter { it.month == month }; val prev = slips.filter { it.month == month.minusMonths(1) }
        val ly = slips.filter { it.month == month.minusYears(1) }
        return listOf(
            Kpi("Masse salariale brute", mass(cur), mass(prev).takeIf { prev.isNotEmpty() }),
            Kpi("Coût total employeur", cur.map { it.totalCost }.sumMoney(), prev.map { it.totalCost }.sumMoney().takeIf { prev.isNotEmpty() }),
            Kpi("Net à payer", cur.map { it.netToPay }.sumMoney(), prev.map { it.netToPay }.sumMoney().takeIf { prev.isNotEmpty() }),
            Kpi("Coût des heures supplémentaires", overtimeCost(slips, month), overtimeCost(slips, month.minusMonths(1)).takeIf { prev.isNotEmpty() }),
            Kpi("Coût des heures de nuit", nightCost(slips, month), nightCost(slips, month.minusMonths(1)).takeIf { prev.isNotEmpty() }),
            Kpi("Masse salariale (même mois N-1)", mass(cur), mass(ly).takeIf { ly.isNotEmpty() }),
            Kpi("Effectif payé", BigDecimal(cur.size), BigDecimal(prev.size).takeIf { prev.isNotEmpty() }, "salariés"),
        )
    }

    fun yearComparison(slips: List<Payslip>, year: Int): List<Kpi> {
        val a = slips.filter { it.month.year == year }; val b = slips.filter { it.month.year == year - 1 }
        return listOf(
            Kpi("Masse salariale $year", mass(a), mass(b).takeIf { b.isNotEmpty() }),
            Kpi("Coût total $year", a.map { it.totalCost }.sumMoney(), b.map { it.totalCost }.sumMoney().takeIf { b.isNotEmpty() }),
            Kpi("IRPP retenu $year", a.map { it.irpp }.sumMoney(), b.map { it.irpp }.sumMoney().takeIf { b.isNotEmpty() }),
        )
    }

    companion object {
        fun average(values: List<BigDecimal>): BigDecimal = if (values.isEmpty()) Money.ZERO else values.sumMoney().divide(BigDecimal(values.size), 3, RoundingMode.HALF_UP).r3()
    }
}
