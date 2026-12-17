package tn.smartrh.core.payroll

import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.AuditLog
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.PeriodLockedException
import java.time.LocalDateTime
import java.time.YearMonth

interface PayrollRepository {
    fun payslips(month: YearMonth): List<Payslip>
    fun payslipsOf(employeeId: String): List<Payslip>
    fun payslip(id: String): Payslip?
    fun save(p: Payslip)
    fun delete(id: String)
    fun period(month: YearMonth): PayPeriod?
    fun savePeriod(p: PayPeriod)
}

class InMemoryPayrollRepository : PayrollRepository {
    val slips = LinkedHashMap<String, Payslip>()
    val periods = LinkedHashMap<YearMonth, PayPeriod>()
    override fun payslips(month: YearMonth) = slips.values.filter { it.month == month }
    override fun payslipsOf(employeeId: String) = slips.values.filter { it.employeeId == employeeId }.sortedBy { it.month }
    override fun payslip(id: String) = slips[id]
    override fun save(p: Payslip) { slips[p.id] = p }
    override fun delete(id: String) { slips.remove(id) }
    override fun period(month: YearMonth) = periods[month]
    override fun savePeriod(p: PayPeriod) { periods[p.month] = p }
}

/**
 * Cycle de vie de la paie : simulation → validation → clôture.
 * Une période clôturée est verrouillée : ses bulletins ne peuvent plus être remplacés ni supprimés ;
 * les recalculs (nouvelles règles) se font en simulation sans y toucher.
 */
class PayrollService(
    private val engine: PayrollEngine,
    private val repo: PayrollRepository,
    private val audit: AuditLog,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
) {
    fun isClosed(month: YearMonth) = repo.period(month)?.status == PeriodStatus.CLOTUREE

    /** Simulation pure : rien n'est enregistré. Possible même pour une période clôturée (comparaison). */
    fun simulate(user: AppUser, input: PayrollInput, pinned: Map<String, String> = emptyMap()): Payslip {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        return engine.compute(input, ResolveMode.SIMULATION, pinned, user.displayName)
    }

    /** Enregistre (ou remplace) la simulation du mois pour l'employé. Refusé si la période est clôturée ou le bulletin validé. */
    fun saveDraft(user: AppUser, p: Payslip): Payslip {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        if (isClosed(p.month)) throw PeriodLockedException("La période ${p.month} est clôturée : aucun bulletin ne peut être modifié.")
        val existing = repo.payslips(p.month).filter { it.employeeId == p.employeeId }
        existing.firstOrNull { it.status != PayslipStatus.SIMULATION }?.let {
            throw BusinessException("Le bulletin de ${p.employeeName} pour ${p.month} est déjà validé. Annulez la validation pour le recalculer.")
        }
        existing.forEach { repo.delete(it.id) }
        val saved = p.copy(status = PayslipStatus.SIMULATION)
        repo.save(saved)
        audit.record(user, "PAIE_SIMULATION", "Payslip", saved.id, "${p.employeeName} ${p.month} net à payer ${p.netToPay}")
        return saved
    }

    /** Valide un bulletin : recalcul en mode VALIDATION (règles validées uniquement), aucune anomalie bloquante. */
    fun validate(user: AppUser, input: PayrollInput, pinned: Map<String, String> = emptyMap()): Payslip {
        AccessControl.require(user, Permission.VALIDER_PAIE)
        if (isClosed(input.month)) throw PeriodLockedException("La période ${input.month} est clôturée.")
        val p = engine.compute(input, ResolveMode.VALIDATION, pinned, user.displayName)
        if (p.hasBlocking) throw BusinessException("Validation impossible :\n• " + p.warnings.filter { it.blocking }.joinToString("\n• ") { it.message })
        repo.payslips(p.month).filter { it.employeeId == p.employeeId }.forEach {
            if (it.status == PayslipStatus.CLOTURE) throw PeriodLockedException("Bulletin clôturé")
            repo.delete(it.id)
        }
        val v = p.copy(status = PayslipStatus.VALIDE, validatedBy = user.displayName, validatedAt = clock())
        val hashed = v.copy(hash = v.computeHash())
        repo.save(hashed)
        audit.record(user, "PAIE_VALIDATION", "Payslip", hashed.id, "${p.employeeName} ${p.month} net à payer ${p.netToPay} hash ${hashed.hash.take(12)}")
        return hashed
    }

    fun unvalidate(user: AppUser, payslipId: String, reason: String): Payslip {
        AccessControl.require(user, Permission.VALIDER_PAIE)
        if (reason.isBlank()) throw BusinessException("Motif obligatoire")
        val p = repo.payslip(payslipId) ?: throw BusinessException("Bulletin introuvable")
        if (p.status == PayslipStatus.CLOTURE || isClosed(p.month)) throw PeriodLockedException("Période clôturée : annulation impossible.")
        val u = p.copy(status = PayslipStatus.SIMULATION, validatedBy = null, validatedAt = null, hash = "")
        repo.save(u)
        audit.record(user, "PAIE_ANNULATION_VALIDATION", "Payslip", p.id, reason)
        return u
    }

    /** Clôture : tous les bulletins attendus doivent être validés. Les empreintes sont scellées dans la période. */
    fun close(user: AppUser, month: YearMonth, expectedEmployeeIds: Set<String>): PayPeriod {
        AccessControl.require(user, Permission.CLOTURER_PERIODE)
        if (isClosed(month)) throw PeriodLockedException("Période déjà clôturée")
        val slips = repo.payslips(month)
        val missing = expectedEmployeeIds - slips.filter { it.status == PayslipStatus.VALIDE }.map { it.employeeId }.toSet()
        if (missing.isNotEmpty()) throw BusinessException("${missing.size} bulletin(s) non validé(s) : clôture impossible.")
        val closed = slips.filter { it.employeeId in expectedEmployeeIds }.map { s ->
            val c = s.copy(status = PayslipStatus.CLOTURE, hash = "")
            c.copy(hash = c.computeHash()).also { repo.save(it) }
        }
        val period = PayPeriod(month, PeriodStatus.CLOTUREE, user.displayName, clock(), closed.associate { it.id to it.hash })
        repo.savePeriod(period)
        audit.record(user, "PAIE_CLOTURE", "PayPeriod", month.toString(), "${closed.size} bulletins scellés")
        return period
    }

    /** Vérifie qu'aucun bulletin clôturé n'a été altéré depuis la clôture. */
    fun verifyClosed(month: YearMonth): List<String> {
        val p = repo.period(month) ?: return emptyList()
        val slips = repo.payslips(month).associateBy { it.id }
        return p.payslipHashes.mapNotNull { (id, h) ->
            val s = slips[id] ?: return@mapNotNull "Bulletin $id manquant"
            if (s.computeHash() != h || s.hash != h) "Bulletin de ${s.employeeName} altéré" else null
        }
    }
}
