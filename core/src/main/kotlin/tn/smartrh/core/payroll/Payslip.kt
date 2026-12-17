package tn.smartrh.core.payroll

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.util.Hash
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.SmartJson
import tn.smartrh.core.util.BigDecimalSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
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
    /** Code de rubrique imprimé dans la colonne quantité (ex. « 22 » pour la prime de transport). */
    val printCode: String? = null,
    /** Unité de la quantité (« H » pour les heures). */
    val unit: String? = null,
    /** Gain versé hors salaire brut (après la CNSS), ex. prime de rentrée scolaire. */
    val outsideGross: Boolean = false,
)

/**
 * Données d'identification figées au moment du calcul, pour réimprimer un bulletin clôturé à l'identique.
 * Toutes optionnelles : les bulletins existants restent lisibles.
 */
@Serializable
data class PayslipHeader(
    val companyName: String = "",
    val companyAddress: String = "",
    val companyCity: String = "",
    val employerCnss: String = "",
    val statusLabel: String = "",
    val familyLine: String = "",
    val cnssNumber: String = "",
    val cin: String = "",
    val qualification: String = "",
    val category: String = "",
    val echelon: String = "",
    val rating: String = "",
    @Contextual val hourlyRate: BigDecimal? = null,
    @Contextual val workingDays: BigDecimal? = null,
    @Contextual val monthlyHours: BigDecimal? = null,
    @Contextual val leaveBalance: BigDecimal? = null,
    @Contextual val loanBalance: BigDecimal? = null,
    val service: String = "",
    val group: String = "",
    val paymentMode: String = "",
    val rib: String = "",
)

/** Cumuls annuels (janvier → mois du bulletin inclus). */
@Serializable
data class YearCumuls(
    val months: Int = 0,
    @Contextual val gross: BigDecimal = Money.ZERO,
    @Contextual val taxable: BigDecimal = Money.ZERO,
    @Contextual val cnss: BigDecimal = Money.ZERO,
    @Contextual val irpp: BigDecimal = Money.ZERO,
    @Contextual val css: BigDecimal = Money.ZERO,
    @Contextual val net: BigDecimal = Money.ZERO,
) {
    operator fun plus(o: YearCumuls) = YearCumuls(months + o.months, gross + o.gross, taxable + o.taxable, cnss + o.cnss, irpp + o.irpp, css + o.css, net + o.net)
}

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
    /** Modèle de calcul : STANDARD ou PROFIL (profil de rubriques de l'entreprise). */
    val engine: String = "STANDARD",
    val profileRef: String? = null,
    val header: PayslipHeader? = null,
    /** Cumuls de l'année, mois inclus. */
    val cumuls: YearCumuls? = null,
    /** Gains versés hors brut (non soumis CNSS), inclus dans le net. */
    @Contextual val extraGains: BigDecimal = Money.ZERO,
    val validatedBy: String? = null,
    @Contextual val validatedAt: LocalDateTime? = null,
    val hash: String = "",
) {
    val hasBlocking get() = warnings.any { it.blocking }
    fun line(code: String) = lines.firstOrNull { it.code == code }
    /**
     * Empreinte d'intégrité. Les champs ajoutés en 2027.2 sont exclus lorsqu'ils ont leur valeur par défaut,
     * pour que les bulletins clôturés avec une version antérieure gardent exactement la même empreinte.
     */
    fun computeHash(): String {
        val obj = SmartJson.encodeToJsonElement(serializer(), copy(hash = "")).jsonObject
        val zero = SmartJson.encodeToJsonElement(BigDecimalSerializer, Money.ZERO)
        val top = obj.filterNot { (k, v) ->
            (k == "engine" && v == JsonPrimitive("STANDARD")) || (k in setOf("profileRef", "header", "cumuls") && v is JsonNull) ||
                (k == "extraGains" && v == zero)
        }.toMutableMap()
        top["lines"]?.let { arr ->
            top["lines"] = JsonArray(arr.jsonArray.map { l ->
                JsonObject(l.jsonObject.filterNot { (k, v) -> (k in setOf("printCode", "unit") && v is JsonNull) || (k == "outsideGross" && v == JsonPrimitive(false)) })
            })
        }
        return Hash.sha256(SmartJson.encodeToString(JsonObject.serializer(), JsonObject(top)))
    }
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
