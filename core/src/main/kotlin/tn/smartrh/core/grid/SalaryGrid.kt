package tn.smartrh.core.grid

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.r3
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Catégorie professionnelle (ex. Ouvriers, Maîtrise, Cadres). */
@Serializable
data class Category(val id: String, val code: String, val label: String, val order: Int = 0)

/** Titre / fonction (ex. Opérateur de production, Électricien). */
@Serializable
data class JobTitle(val id: String, val categoryId: String, val label: String)

/** Qualification (ex. OS1, OP2, AM1, Cadre C1). */
@Serializable
data class Qualification(val id: String, val categoryId: String, val code: String, val label: String, val order: Int = 0)

/** Échelon d'une qualification. */
@Serializable
data class Echelon(
    val id: String,
    val qualificationId: String,
    val number: Int,
    /** Ancienneté minimale (années) dans l'échelon précédent pour accéder à celui-ci (avancement). */
    val minYearsInPrevious: Int? = null,
    /** Libellé imprimé (ex. « 0/1 ») ; à défaut, le numéro. */
    val label: String? = null,
)

/** Valeur d'un échelon dans une version de grille : coefficient et/ou salaire de base. */
@Serializable
data class EchelonValue(
    val echelonId: String,
    @Contextual val coefficient: BigDecimal? = null,
    /** Salaire de base mensuel explicite. S'il est absent : coefficient × valeur du point. */
    @Contextual val baseSalary: BigDecimal? = null,
    /** Taux horaire explicite (salariés payés à l'heure). Prioritaire pour le calcul des heures. */
    @Contextual val hourlyRate: BigDecimal? = null,
)

@Serializable
enum class GridStatus { BROUILLON, VALIDEE }

/** Version datée de la grille (avenant salarial, augmentation générale…). */
@Serializable
data class GridVersion(
    val id: String = Ids.new(),
    val label: String,
    @Contextual val validFrom: LocalDate,
    @Contextual val pointValue: BigDecimal? = null,
    val regime: WorkRegime = WorkRegime.H48,
    val values: List<EchelonValue>,
    val source: String,
    val status: GridStatus = GridStatus.BROUILLON,
) {
    fun hourlyRateOf(echelonId: String): BigDecimal? = values.firstOrNull { it.echelonId == echelonId }?.hourlyRate

    fun salaryOf(echelonId: String): BigDecimal? {
        val v = values.firstOrNull { it.echelonId == echelonId } ?: return null
        return v.baseSalary?.r3() ?: if (v.coefficient != null && pointValue != null) (v.coefficient * pointValue).r3() else null
    }
}

/** Augmentation programmée : produit une nouvelle version de grille à sa date d'effet. */
@Serializable
data class ScheduledRaise(
    val id: String = Ids.new(),
    val label: String,
    @Contextual val effectiveDate: LocalDate,
    @Contextual val percent: BigDecimal? = null,
    @Contextual val fixedAmount: BigDecimal? = null,
    val categoryIds: Set<String> = emptySet(),
    val source: String,
    val applied: Boolean = false,
    val resultingGridVersionId: String? = null,
)

@Serializable
data class SalaryGrid(
    val categories: List<Category> = emptyList(),
    val titles: List<JobTitle> = emptyList(),
    val qualifications: List<Qualification> = emptyList(),
    val echelons: List<Echelon> = emptyList(),
    val versions: List<GridVersion> = emptyList(),
    val raises: List<ScheduledRaise> = emptyList(),
) {
    fun categoryOfEchelon(echelonId: String): Category? {
        val e = echelons.firstOrNull { it.id == echelonId } ?: return null
        val q = qualifications.firstOrNull { it.id == e.qualificationId } ?: return null
        return categories.firstOrNull { it.id == q.categoryId }
    }

    fun qualificationOf(echelonId: String) = echelons.firstOrNull { it.id == echelonId }?.let { e -> qualifications.firstOrNull { it.id == e.qualificationId } }
    fun echelon(id: String) = echelons.firstOrNull { it.id == id }

    fun echelonLabel(echelonId: String): String {
        val e = echelon(echelonId) ?: return "?"
        val q = qualificationOf(echelonId)
        val c = q?.let { qq -> categories.firstOrNull { it.id == qq.categoryId } }
        return "${c?.label ?: "?"} › ${q?.code ?: "?"} › échelon ${e.number}"
    }

    /** Version de grille applicable à une date (validées d'abord ; brouillon seulement si allowDraft). */
    fun versionAt(date: LocalDate, regime: WorkRegime, allowDraft: Boolean): GridVersion? =
        versions.filter { it.regime == regime && !it.validFrom.isAfter(date) && (allowDraft || it.status == GridStatus.VALIDEE) }
            .maxWithOrNull(compareBy<GridVersion> { it.validFrom }.thenBy { if (it.status == GridStatus.VALIDEE) 1 else 0 })

    fun baseSalary(echelonId: String, date: LocalDate, regime: WorkRegime, allowDraft: Boolean): BigDecimal? =
        versionAt(date, regime, allowDraft)?.salaryOf(echelonId)

    /** Échelon suivant dans la même qualification. */
    fun nextEchelon(echelonId: String): Echelon? {
        val e = echelon(echelonId) ?: return null
        return echelons.filter { it.qualificationId == e.qualificationId && it.number > e.number }.minByOrNull { it.number }
    }

    fun validateStructure(): List<String> = buildList {
        val catIds = categories.map { it.id }.toSet()
        qualifications.filter { it.categoryId !in catIds }.forEach { add("Qualification ${it.code} : catégorie inconnue") }
        titles.filter { it.categoryId !in catIds }.forEach { add("Titre ${it.label} : catégorie inconnue") }
        val qIds = qualifications.map { it.id }.toSet()
        echelons.filter { it.qualificationId !in qIds }.forEach { add("Échelon ${it.number} : qualification inconnue") }
        echelons.groupBy { it.qualificationId to it.number }.filter { it.value.size > 1 }.forEach { add("Échelon ${it.key.second} en double") }
        for (v in versions) {
            val eIds = echelons.map { it.id }.toSet()
            v.values.filter { it.echelonId !in eIds }.forEach { add("Version ${v.label} : échelon inconnu") }
            v.values.filter { it.baseSalary == null && it.hourlyRate == null && (it.coefficient == null || v.pointValue == null) }
                .forEach { add("Version ${v.label} : salaire non calculable pour ${echelonLabel(it.echelonId)}") }
        }
    }

    /**
     * Applique une augmentation programmée : crée une nouvelle version (brouillon) à la date d'effet,
     * à partir de la version en vigueur la veille. Les versions existantes ne sont jamais modifiées.
     */
    fun applyRaise(raiseId: String, regime: WorkRegime): SalaryGrid {
        val r = raises.firstOrNull { it.id == raiseId } ?: throw BusinessException("Augmentation introuvable")
        if (r.applied) throw BusinessException("Augmentation déjà appliquée")
        if (r.percent == null && r.fixedAmount == null) throw BusinessException("Indiquer un pourcentage ou un montant")
        val base = versionAt(r.effectiveDate.minusDays(1), regime, allowDraft = true)
            ?: throw BusinessException("Aucune grille en vigueur avant le ${r.effectiveDate}")
        val newValues = base.values.map { v ->
            val inScope = r.categoryIds.isEmpty() || categoryOfEchelon(v.echelonId)?.id in r.categoryIds
            val current = base.salaryOf(v.echelonId)
            if (!inScope || current == null) v else {
                var s = current
                if (r.percent != null) s += (s * r.percent).divide(Money.HUNDRED, 6, RoundingMode.HALF_UP)
                if (r.fixedAmount != null) s += r.fixedAmount
                EchelonValue(v.echelonId, v.coefficient, s.r3())
            }
        }
        val nv = GridVersion(label = "${base.label} + ${r.label}", validFrom = r.effectiveDate, pointValue = base.pointValue,
            regime = regime, values = newValues, source = r.source, status = GridStatus.BROUILLON)
        return copy(versions = versions + nv, raises = raises.map { if (it.id == raiseId) it.copy(applied = true, resultingGridVersionId = nv.id) else it })
    }
}
