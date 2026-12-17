package tn.smartrh.core.finance

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.r3
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

@Serializable
enum class FinanceStatus(val label: String) { DEMANDEE("Demandée"), ACCORDEE("Accordée"), REFUSEE("Refusée"), SOLDEE("Soldée") }

/** Avance sur salaire : retenue en une fois sur la paie du mois indiqué. */
@Serializable
data class Advance(
    val id: String = Ids.new(),
    val employeeId: String,
    @Contextual val date: LocalDate,
    @Contextual val amount: BigDecimal,
    @Contextual val deductionMonth: YearMonth,
    val status: FinanceStatus = FinanceStatus.DEMANDEE,
    val approvedBy: String? = null,
    val comment: String = "",
)

@Serializable
data class LoanInstallment(@Contextual val month: YearMonth, @Contextual val amount: BigDecimal, val paid: Boolean = false)

/** Prêt au personnel, sans intérêt par défaut, remboursé par mensualités retenues sur la paie. */
@Serializable
data class Loan(
    val id: String = Ids.new(),
    val employeeId: String,
    val label: String = "Prêt au personnel",
    @Contextual val grantDate: LocalDate,
    @Contextual val principal: BigDecimal,
    @Contextual val firstMonth: YearMonth,
    val installmentsCount: Int,
    val schedule: List<LoanInstallment> = emptyList(),
    val status: FinanceStatus = FinanceStatus.DEMANDEE,
    val approvedBy: String? = null,
    /** Code imprimé dans la colonne quantité du bulletin (ex. « 02 »). */
    val printCode: String = "",
) {
    val remaining: BigDecimal get() = schedule.filter { !it.paid }.fold(Money.ZERO) { a, b -> a + b.amount }.r3()
}

object FinanceService {
    /** Échéancier : mensualités égales, la dernière absorbe l'arrondi au millime. */
    fun buildSchedule(loan: Loan): Loan {
        if (loan.installmentsCount <= 0) throw BusinessException("Nombre de mensualités invalide")
        if (loan.principal <= BigDecimal.ZERO) throw BusinessException("Montant invalide")
        val base = loan.principal.divide(BigDecimal(loan.installmentsCount), 3, RoundingMode.DOWN)
        val list = (0 until loan.installmentsCount).map { i ->
            val amt = if (i == loan.installmentsCount - 1) (loan.principal - base * BigDecimal(loan.installmentsCount - 1)).r3() else base
            LoanInstallment(loan.firstMonth.plusMonths(i.toLong()), amt)
        }
        return loan.copy(schedule = list)
    }

    fun advancesFor(employeeId: String, month: YearMonth, advances: List<Advance>) =
        advances.filter { it.employeeId == employeeId && it.deductionMonth == month && it.status == FinanceStatus.ACCORDEE }

    fun installmentsFor(employeeId: String, month: YearMonth, loans: List<Loan>) =
        loans.filter { it.employeeId == employeeId && it.status == FinanceStatus.ACCORDEE }
            .flatMap { l -> l.schedule.filter { it.month == month && !it.paid }.map { l to it } }

    fun markPaid(loans: List<Loan>, employeeId: String, month: YearMonth): List<Loan> = loans.map { l ->
        if (l.employeeId != employeeId) l else {
            val s = l.schedule.map { if (it.month == month) it.copy(paid = true) else it }
            l.copy(schedule = s, status = if (s.all { it.paid } && l.status == FinanceStatus.ACCORDEE) FinanceStatus.SOLDEE else l.status)
        }
    }
}
