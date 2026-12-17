package tn.smartrh.core.grid

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import tn.smartrh.core.util.r3
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Period

@Serializable
enum class CareerEventType(val label: String) {
    EMBAUCHE("Embauche"),
    AVANCEMENT_ECHELON("Avancement d'échelon"),
    PROMOTION("Promotion (changement de qualification / catégorie)"),
    CHANGEMENT_FONCTION("Changement de fonction"),
    AUGMENTATION_INDIVIDUELLE("Augmentation individuelle"),
    REGULARISATION("Régularisation"),
}

/** Affectation datée d'un employé dans la grille. L'historique n'est jamais réécrit. */
@Serializable
data class Assignment(
    val id: String = Ids.new(),
    val employeeId: String,
    @Contextual val from: LocalDate,
    val type: CareerEventType,
    val categoryId: String,
    val titleId: String,
    val qualificationId: String,
    val echelonId: String,
    /** Complément individuel mensuel au-dessus de la grille (augmentation individuelle). */
    @Contextual val individualSupplement: BigDecimal = Money.ZERO,
    val decisionRef: String = "",
    val comment: String = "",
)

data class Position(val assignment: Assignment, val baseSalary: BigDecimal?, val gridSalary: BigDecimal?, val gridVersionLabel: String?)

class CareerService(private val grid: SalaryGrid) {

    fun history(all: List<Assignment>, employeeId: String) = all.filter { it.employeeId == employeeId }.sortedBy { it.from }

    fun assignmentAt(all: List<Assignment>, employeeId: String, date: LocalDate): Assignment? =
        history(all, employeeId).lastOrNull { !it.from.isAfter(date) }

    fun positionAt(all: List<Assignment>, employee: Employee, date: LocalDate, allowDraftGrid: Boolean): Position? {
        val a = assignmentAt(all, employee.id, date) ?: return null
        val v = grid.versionAt(date, employee.regime, allowDraftGrid)
        val g = v?.salaryOf(a.echelonId)
        return Position(a, g?.let { (it + a.individualSupplement).r3() }, g, v?.label)
    }

    /** Vérifie la cohérence d'un nouvel événement de carrière avant enregistrement. */
    fun checkNewEvent(all: List<Assignment>, new: Assignment): List<String> = buildList {
        val prev = assignmentAt(all, new.employeeId, new.from.minusDays(1))
        val e = grid.echelon(new.echelonId) ?: run { add("Échelon inconnu"); return@buildList }
        val q = grid.qualificationOf(new.echelonId)
        if (q?.id != new.qualificationId) add("L'échelon n'appartient pas à la qualification choisie")
        if (q?.categoryId != new.categoryId) add("La qualification n'appartient pas à la catégorie choisie")
        if (grid.titles.none { it.id == new.titleId && it.categoryId == new.categoryId }) add("Le titre n'appartient pas à la catégorie choisie")
        if (all.any { it.employeeId == new.employeeId && it.from == new.from }) add("Un événement existe déjà à cette date")
        if (prev == null && new.type != CareerEventType.EMBAUCHE) add("Premier événement : le type doit être « Embauche »")
        if (prev != null) when (new.type) {
            CareerEventType.AVANCEMENT_ECHELON -> {
                if (prev.qualificationId != new.qualificationId) add("Un avancement d'échelon reste dans la même qualification")
                val pe = grid.echelon(prev.echelonId)
                if (pe != null && e.number <= pe.number) add("Le nouvel échelon doit être supérieur à l'échelon actuel (${pe.number})")
            }
            CareerEventType.PROMOTION -> if (prev.qualificationId == new.qualificationId) add("Une promotion change de qualification ou de catégorie")
            CareerEventType.CHANGEMENT_FONCTION -> if (prev.titleId == new.titleId) add("Le titre (fonction) doit changer")
            CareerEventType.AUGMENTATION_INDIVIDUELLE -> if (new.individualSupplement <= prev.individualSupplement) add("Le complément individuel doit augmenter")
            else -> {}
        }
        if (prev != null && new.from.isBefore(prev.from)) add("Date antérieure à la dernière affectation : utilisez une régularisation")
    }

    fun record(all: List<Assignment>, new: Assignment): List<Assignment> {
        val errs = checkNewEvent(all, new)
        if (errs.isNotEmpty()) throw BusinessException(errs.joinToString("\n"))
        return all + new
    }

    /** Employés éligibles à l'avancement d'échelon (ancienneté dans l'échelon ≥ minimum du suivant). */
    fun advancementCandidates(all: List<Assignment>, employees: List<Employee>, at: LocalDate): List<Pair<Employee, Echelon>> =
        employees.filter { it.isEmployedOn(at) }.mapNotNull { emp ->
            val cur = assignmentAt(all, emp.id, at) ?: return@mapNotNull null
            val next = grid.nextEchelon(cur.echelonId) ?: return@mapNotNull null
            val min = next.minYearsInPrevious ?: return@mapNotNull null
            val sinceEchelon = history(all, emp.id).filter { !it.from.isAfter(at) }
                .takeLastWhile { it.echelonId == cur.echelonId }.firstOrNull()?.from ?: cur.from
            if (Period.between(sinceEchelon, at).years >= min) emp to next else null
        }

    data class SalaryComparison(val employee: Employee, val label: String, val base: BigDecimal?, val gapToCategoryAverage: BigDecimal?)

    fun compareSalaries(all: List<Assignment>, employees: List<Employee>, at: LocalDate, allowDraftGrid: Boolean): List<SalaryComparison> {
        val rows = employees.filter { it.isEmployedOn(at) }.mapNotNull { e ->
            val p = positionAt(all, e, at, allowDraftGrid) ?: return@mapNotNull null
            Triple(e, p, grid.categoryOfEchelon(p.assignment.echelonId)?.id)
        }
        val avg = rows.groupBy { it.third }.mapValues { (_, l) ->
            val vals = l.mapNotNull { it.second.baseSalary }
            if (vals.isEmpty()) null else vals.fold(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal(vals.size), 3, java.math.RoundingMode.HALF_UP)
        }
        return rows.map { (e, p, c) ->
            SalaryComparison(e, grid.echelonLabel(p.assignment.echelonId), p.baseSalary,
                if (p.baseSalary != null && avg[c] != null) (p.baseSalary - avg[c]!!).r3() else null)
        }.sortedByDescending { it.base }
    }
}
