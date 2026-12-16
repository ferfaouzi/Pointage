package tn.smartrh.core.payroll

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.util.Hash
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.SmartJson
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.YearMonth

@Serializable
enum class LineKind { INFO, GAIN, RETENUE_SALARIALE, RETENUE_DIVERSE, PATRONAL, TOTAL }

@Serializable
data class PayLine(
    val code: String,
    val label: String,
    val kind: LineKind,
    @Contextual val quantity: BigDecimal? = null,
    @Contextual val base: BigDecimal? = null,
    @Contextual val rate: BigDecimal? = null,
    @Contextual val amount: BigDecimal = Money.ZERO,
    /** Détail de l'opération en clair, ex. « 8 h × 2,667 × (1 + 75 %) = 37,338 ». */
    val explanation: String = "",
    val ruleRef: String? = null,
    val cotisable: Boolean = true,
    val imposable: Boolean = true,
)

/** Élément variable : prime, indemnité ou retenue diverse. */
@Serializable
data class PayItem(
    val code: String,
    val label: String,
    @Contextual val amount: BigDecimal,
    val cotisable: Boolean = true,
    val imposable: Boolean = true,
    val category: ItemCategory = ItemCategory.PRIME,
)

@Serializable
enum class ItemCategory(val label: String) { PRIME("Prime"), INDEMNITE("Indemnité"), RETENUE("Retenue diverse") }

@Serializable
data class PayWarning(val message: String, val blocking: Boolean)

@Serializable
enum class PayslipStatus(val label: String) { SIMULATION("Simulation"), VALIDE("Validé"), CLOTURE("Clôturé") }

@Serializable
data class Payslip(
    val id: String = Ids.new(),
    val employeeId: String,
    val employeeName: String,
    val matricule: String,
    @Contextual val month: YearMonth,
    val positionLabel: String,
    val regimeLabel: String,
    val status: PayslipStatus = PayslipStatus.SIMULATION,
    val lines: List<PayLine>,
    @Contextual val baseSalary: BigDecimal,
    @Contextual val hourlyRate: BigDecimal,
    @Contextual val dailyRate: BigDecimal,
    @Contextual val gross: BigDecimal,
    @Contextual val cotisableBase: BigDecimal,
    @Contextual val cnssEmployee: BigDecimal,
    @Contextual val taxableMonthly: BigDecimal,
    @Contextual val annualTaxable: BigDecimal,
    @Contextual val irpp: BigDecimal,
    @Contextual val css: BigDecimal,
    @Contextual val net: BigDecimal,
    @Contextual val otherDeductions: BigDecimal,
    @Contextual val netToPay: BigDecimal,
    @Contextual val employerCharges: BigDecimal,
    @Contextual val totalCost: BigDecimal,
    /** code de règle -> "CODE vN|id" : versions exactes utilisées (traçabilité et recalcul). */
    val rulesUsed: Map<String, String>,
    val warnings: List<PayWarning>,
    val hours: HoursSummary? = null,
    @Contextual val seniorityYears: Int = 0,
    @Contextual val computedAt: LocalDateTime = LocalDateTime.now(),
    val computedBy: String = "",
    val validatedBy: String? = null,
    @Contextual val validatedAt: LocalDateTime? = null,
    val hash: String = "",
) {
    val hasBlocking get() = warnings.any { it.blocking }
    fun line(code: String) = lines.firstOrNull { it.code == code }
    fun computeHash(): String = Hash.sha256(SmartJson.encodeToString(serializer(), copy(hash = "")))
    fun integrityOk() = hash.isEmpty() || hash == computeHash()
}

@Serializable
enum class PeriodStatus(val label: String) { OUVERTE("Ouverte"), CLOTUREE("Clôturée") }

@Serializable
data class PayPeriod(
    @Contextual val month: YearMonth,
    val status: PeriodStatus = PeriodStatus.OUVERTE,
    val closedBy: String? = null,
    @Contextual val closedAt: LocalDateTime? = null,
    val payslipHashes: Map<String, String> = emptyMap(),
)
