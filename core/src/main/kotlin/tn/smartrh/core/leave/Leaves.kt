package tn.smartrh.core.leave

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

@Serializable
enum class LeaveType(
    val label: String,
    /** Décompté du solde de congé annuel. */
    val deductsAnnualBalance: Boolean,
    /** Décompté du crédit de récupération. */
    val deductsRecovery: Boolean,
    /** Maintien du salaire par l'employeur par défaut (paramétrable selon convention). */
    val paidByDefault: Boolean,
    val inHours: Boolean = false,
) {
    CONGE_ANNUEL("Congé annuel", true, false, true),
    CONGE_MALADIE("Congé de maladie", false, false, false),
    CONGE_EXCEPTIONNEL("Congé exceptionnel (événement familial)", false, false, true),
    ABSENCE_AUTORISEE("Absence autorisée", false, false, false),
    ABSENCE_INJUSTIFIEE("Absence injustifiée", false, false, false),
    RECUPERATION("Récupération", false, true, true),
    AUTORISATION_SORTIE("Autorisation de sortie", false, false, true, inHours = true),
    CONGE_MATERNITE("Congé de maternité", false, false, false),
    CONGE_SANS_SOLDE("Congé sans solde", false, false, false),
}

@Serializable
enum class LeaveStatus(val label: String) {
    DEMANDEE("Demandée"),
    VALIDEE_RESPONSABLE("Validée par le responsable"),
    APPROUVEE("Approuvée par les RH"),
    REFUSEE("Refusée"),
    ANNULEE("Annulée"),
}

@Serializable
data class LeaveDecision(val by: String, val byName: String, @Contextual val at: LocalDateTime, val status: LeaveStatus, val comment: String)

@Serializable
data class LeaveRequest(
    val id: String = Ids.new(),
    val employeeId: String,
    val type: LeaveType,
    @Contextual val from: LocalDate,
    @Contextual val to: LocalDate,
    @Contextual val startTime: LocalTime? = null,
    @Contextual val endTime: LocalTime? = null,
    val halfDayStart: Boolean = false,
    val reason: String = "",
    /** Justificatif (certificat médical…) : id d'un document du dossier employé. */
    val attachmentDocId: String? = null,
    val status: LeaveStatus = LeaveStatus.DEMANDEE,
    /** Maintien du salaire : null = valeur par défaut du type. */
    val paidOverride: Boolean? = null,
    @Contextual val requestedAt: LocalDateTime = LocalDateTime.now(),
    val requestedBy: String = "",
    val decisions: List<LeaveDecision> = emptyList(),
) {
    val paid get() = paidOverride ?: type.paidByDefault
    fun overlaps(other: LeaveRequest) = employeeId == other.employeeId && !from.isAfter(other.to) && !other.from.isAfter(to)
    val active get() = status != LeaveStatus.REFUSEE && status != LeaveStatus.ANNULEE
}

@Serializable
data class LeaveBalance(
    val employeeId: String,
    val year: Int,
    @Contextual val acquired: BigDecimal,
    @Contextual val carriedOver: BigDecimal,
    @Contextual val taken: BigDecimal,
    @Contextual val pending: BigDecimal,
    @Contextual val recoveryCreditHours: BigDecimal,
    @Contextual val recoveryTakenHours: BigDecimal,
) {
    val remaining: BigDecimal get() = acquired + carriedOver - taken
    val recoveryRemainingHours: BigDecimal get() = recoveryCreditHours - recoveryTakenHours
}

/** Paramètres de calcul issus de la bibliothèque de règles (null = non renseigné). */
data class LeaveRules(val daysPerMonth: BigDecimal?, val bonusPer5Years: BigDecimal?, val maxWorkingDays: BigDecimal?)

class LeaveService(
    private val isWorkingDay: (LocalDate) -> Boolean,
) {
    /** Jours ouvrables décomptés (hors repos hebdomadaire et jours fériés). */
    fun countDays(r: LeaveRequest): BigDecimal {
        if (r.type.inHours) return BigDecimal.ZERO
        var n = 0
        var d = r.from
        while (!d.isAfter(r.to)) { if (isWorkingDay(d)) n++; d = d.plusDays(1) }
        var res = BigDecimal(n)
        if (r.halfDayStart && n > 0) res -= BigDecimal("0.5")
        return res
    }

    fun hours(r: LeaveRequest): BigDecimal {
        if (!r.type.inHours || r.startTime == null || r.endTime == null) return BigDecimal.ZERO
        val m = java.time.Duration.between(r.startTime, r.endTime).toMinutes()
        return BigDecimal(m).divide(BigDecimal(60), 2, RoundingMode.HALF_UP)
    }

    fun submit(user: AppUser, req: LeaveRequest, existing: List<LeaveRequest>, balance: LeaveBalance?): LeaveRequest {
        AccessControl.require(user, Permission.DEMANDER_CONGE)
        if (user.employeeId != req.employeeId && !AccessControl.can(user, Permission.VALIDER_CONGE_RESPONSABLE))
            throw BusinessException("Vous ne pouvez saisir une demande que pour vous-même.")
        if (req.to.isBefore(req.from)) throw BusinessException("La date de fin précède la date de début.")
        if (req.type.inHours && (req.startTime == null || req.endTime == null || !req.endTime.isAfter(req.startTime)))
            throw BusinessException("Indiquer l'heure de début et de fin de l'autorisation de sortie.")
        existing.firstOrNull { it.active && it.overlaps(req) && it.id != req.id }?.let {
            throw BusinessException("Chevauchement avec une demande existante (${it.type.label} du ${it.from} au ${it.to}).")
        }
        if (req.type.deductsAnnualBalance && balance != null) {
            val need = countDays(req)
            if (need > balance.remaining - balance.pending) throw BusinessException("Solde insuffisant : ${balance.remaining - balance.pending} jour(s) disponible(s), $need demandé(s).")
        }
        if (req.type == LeaveType.RECUPERATION && balance != null) {
            val needH = countDays(req) * BigDecimal(8)
            if (needH > balance.recoveryRemainingHours) throw BusinessException("Crédit de récupération insuffisant (${balance.recoveryRemainingHours} h).")
        }
        return req.copy(status = LeaveStatus.DEMANDEE, requestedBy = user.id)
    }

    /** Validation à deux niveaux : responsable puis RH. Un utilisateur ne peut pas valider sa propre demande. */
    fun decide(user: AppUser, req: LeaveRequest, approve: Boolean, comment: String): LeaveRequest {
        if (user.employeeId != null && user.employeeId == req.employeeId) throw BusinessException("Impossible de valider sa propre demande.")
        val newStatus = when {
            !approve -> {
                if (!AccessControl.can(user, Permission.VALIDER_CONGE_RESPONSABLE) && !AccessControl.can(user, Permission.VALIDER_CONGE_RH))
                    AccessControl.require(user, Permission.VALIDER_CONGE_RESPONSABLE)
                if (comment.isBlank()) throw BusinessException("Motif du refus obligatoire.")
                LeaveStatus.REFUSEE
            }
            req.status == LeaveStatus.DEMANDEE && AccessControl.can(user, Permission.VALIDER_CONGE_RH) -> LeaveStatus.APPROUVEE
            req.status == LeaveStatus.DEMANDEE -> { AccessControl.require(user, Permission.VALIDER_CONGE_RESPONSABLE); LeaveStatus.VALIDEE_RESPONSABLE }
            req.status == LeaveStatus.VALIDEE_RESPONSABLE -> { AccessControl.require(user, Permission.VALIDER_CONGE_RH); LeaveStatus.APPROUVEE }
            else -> throw BusinessException("Demande déjà traitée (${req.status.label}).")
        }
        return req.copy(status = newStatus, decisions = req.decisions + LeaveDecision(user.id, user.displayName, LocalDateTime.now(), newStatus, comment))
    }

    /**
     * Solde automatique : jours acquis par mois de travail effectif (règle), + bonus d'ancienneté par tranche
     * de 5 ans, plafonnés ; moins les congés annuels approuvés de l'année.
     */
    fun balance(
        e: Employee, year: Int, requests: List<LeaveRequest>, rules: LeaveRules, at: LocalDate,
        carriedOver: BigDecimal = BigDecimal.ZERO, recoveryCreditHours: BigDecimal = BigDecimal.ZERO,
        monthsWithoutWork: Set<YearMonth> = emptySet(),
    ): LeaveBalance {
        var months = 0
        var m = YearMonth.of(year, 1)
        val last = YearMonth.from(minOf(at, LocalDate.of(year, 12, 31)))
        while (!m.isAfter(last)) {
            val workedThisMonth = !m.atEndOfMonth().isBefore(e.hireDate) && (e.exitDate == null || !m.atDay(1).isAfter(e.exitDate)) && m !in monthsWithoutWork
            if (workedThisMonth && (m.isBefore(last) || at.isEqual(m.atEndOfMonth()))) months++
            m = m.plusMonths(1)
        }
        val perMonth = rules.daysPerMonth ?: BigDecimal.ZERO
        var acquired = perMonth * BigDecimal(months)
        val periods = e.seniorityYears(LocalDate.of(year, 12, 31)) / 5
        if (rules.bonusPer5Years != null && periods > 0) acquired += rules.bonusPer5Years * BigDecimal(periods) * BigDecimal(months).divide(BigDecimal(12), 4, RoundingMode.HALF_UP)
        if (rules.maxWorkingDays != null && acquired > rules.maxWorkingDays) acquired = rules.maxWorkingDays
        acquired = acquired.setScale(2, RoundingMode.HALF_UP)
        val mine = requests.filter { it.employeeId == e.id && it.from.year == year }
        val taken = mine.filter { it.type.deductsAnnualBalance && it.status == LeaveStatus.APPROUVEE }.map { countDays(it) }.fold(BigDecimal.ZERO, BigDecimal::add)
        val pending = mine.filter { it.type.deductsAnnualBalance && (it.status == LeaveStatus.DEMANDEE || it.status == LeaveStatus.VALIDEE_RESPONSABLE) }
            .map { countDays(it) }.fold(BigDecimal.ZERO, BigDecimal::add)
        val recTaken = mine.filter { it.type.deductsRecovery && it.status == LeaveStatus.APPROUVEE }.map { countDays(it) * BigDecimal(8) }.fold(BigDecimal.ZERO, BigDecimal::add)
        return LeaveBalance(e.id, year, acquired, carriedOver, taken, pending, recoveryCreditHours, recTaken)
    }

    /** Jours d'absence non payés d'un mois (types sans maintien de salaire, approuvés ou injustifiés). */
    fun unpaidDaysInMonth(employeeId: String, month: YearMonth, requests: List<LeaveRequest>): BigDecimal =
        requests.filter { it.employeeId == employeeId && !it.paid && !it.type.inHours && (it.status == LeaveStatus.APPROUVEE || it.type == LeaveType.ABSENCE_INJUSTIFIEE) && it.active }
            .map { r ->
                val from = maxOf(r.from, month.atDay(1)); val to = minOf(r.to, month.atEndOfMonth())
                if (to.isBefore(from)) BigDecimal.ZERO else countDays(r.copy(from = from, to = to, halfDayStart = r.halfDayStart && from == r.from))
            }.fold(BigDecimal.ZERO, BigDecimal::add)

    fun daysOff(employeeId: String, date: LocalDate, requests: List<LeaveRequest>) =
        requests.firstOrNull { it.employeeId == employeeId && it.active && it.status == LeaveStatus.APPROUVEE && !it.type.inHours && !date.isBefore(it.from) && !date.isAfter(it.to) }
}
