package tn.smartrh.core.app

import tn.smartrh.core.ai.AssistantData
import tn.smartrh.core.ai.HrAssistant
import tn.smartrh.core.alerts.Alert
import tn.smartrh.core.alerts.AlertService
import tn.smartrh.core.analytics.DashboardService
import tn.smartrh.core.backup.BackupService
import tn.smartrh.core.docs.DocumentClassifier
import tn.smartrh.core.docs.DocumentGenerator
import tn.smartrh.core.docs.EmployeeDocument
import tn.smartrh.core.employee.Department
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.Team
import tn.smartrh.core.finance.Advance
import tn.smartrh.core.finance.FinanceService
import tn.smartrh.core.finance.FinanceStatus
import tn.smartrh.core.finance.Loan
import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.CareerService
import tn.smartrh.core.grid.Position
import tn.smartrh.core.grid.SalaryGrid
import tn.smartrh.core.leave.LeaveBalance
import tn.smartrh.core.leave.LeaveRequest
import tn.smartrh.core.leave.LeaveRules
import tn.smartrh.core.leave.LeaveService
import tn.smartrh.core.payroll.PayItem
import tn.smartrh.core.payroll.PayPeriod
import tn.smartrh.core.payroll.PayrollEngine
import tn.smartrh.core.payroll.PayrollInput
import tn.smartrh.core.payroll.PayrollRepository
import tn.smartrh.core.payroll.PayrollService
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.PayslipComparator
import tn.smartrh.core.payroll.PayslipComparison
import tn.smartrh.core.payroll.PayslipStatus
import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.rules.RuleCodes
import tn.smartrh.core.rules.RuleLibrary
import tn.smartrh.core.rules.RuleRepository
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.rules.TunisianRuleSeed
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.AuditEntry
import tn.smartrh.core.security.AuditLog
import tn.smartrh.core.security.AuditSink
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.security.Permission
import tn.smartrh.core.security.Role
import tn.smartrh.core.store.AppSettings
import tn.smartrh.core.store.Cols
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.store.MonthlyItems
import tn.smartrh.core.sync.SyncPolicy
import tn.smartrh.core.time.Anomaly
import tn.smartrh.core.time.CorrectionApplier
import tn.smartrh.core.time.CorrectionRequest
import tn.smartrh.core.time.CorrectionStatus
import tn.smartrh.core.time.DefaultShifts
import tn.smartrh.core.time.HolidayCalendar
import tn.smartrh.core.time.HoursCalculator
import tn.smartrh.core.time.HoursSummary
import tn.smartrh.core.time.NightWindow
import tn.smartrh.core.time.PlanningEntry
import tn.smartrh.core.time.PlanningService
import tn.smartrh.core.time.Punch
import tn.smartrh.core.time.PunchSource
import tn.smartrh.core.time.PunchType
import tn.smartrh.core.time.TimeEngine
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Hash
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.PeriodLockedException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Façade applicative : point d'entrée unique de l'application Android (mode autonome) et du serveur.
 * Chaque opération vérifie les droits, écrit dans la base documentaire et trace l'action au journal d'audit.
 */
class HrService(val store: DocStore, val deviceId: String, val clock: () -> LocalDateTime = { LocalDateTime.now() }) {

    // ------------------------------------------------------------------ Adaptateurs
    private val ruleRepo = object : RuleRepository {
        override fun all() = store.list(Cols.RULES)
        override fun save(r: RuleVersion) { store.put(Cols.RULES, r, "rules", deviceId) }
    }
    val rules = RuleLibrary(ruleRepo)

    private val auditSink = object : AuditSink {
        override fun append(e: AuditEntry) { store.put(Cols.AUDIT, e, e.userId, deviceId) }
        override fun last(deviceId: String) = store.list(Cols.AUDIT).filter { it.deviceId == deviceId }.maxByOrNull { it.seq }
        override fun all() = store.list(Cols.AUDIT)
    }
    val audit = AuditLog(auditSink, deviceId)

    private val payRepo = object : PayrollRepository {
        override fun payslips(month: YearMonth) = store.list(Cols.PAYSLIPS).filter { it.month == month }
        override fun payslipsOf(employeeId: String) = store.list(Cols.PAYSLIPS).filter { it.employeeId == employeeId }.sortedBy { it.month }
        override fun payslip(id: String) = store.get(Cols.PAYSLIPS, id)
        override fun save(p: Payslip) { store.put(Cols.PAYSLIPS, p, p.computedBy, deviceId) }
        override fun delete(id: String) {
            val p = store.get(Cols.PAYSLIPS, id) ?: return
            if (p.status == PayslipStatus.CLOTURE) throw PeriodLockedException("Bulletin clôturé : suppression interdite")
            store.remove(Cols.PAYSLIPS, id, "payroll", deviceId)
        }
        override fun period(month: YearMonth) = store.get(Cols.PERIODS, month.toString())
        override fun savePeriod(p: PayPeriod) { store.put(Cols.PERIODS, p, p.closedBy ?: "", deviceId) }
    }
    val engine = PayrollEngine(rules)
    val payroll = PayrollService(engine, payRepo, audit, clock)

    private fun <T> save(user: AppUser, c: tn.smartrh.core.store.Col<T>, v: T) = store.put(c, v, user.id, deviceId)
    private fun log(user: AppUser, action: String, entity: String, id: String, details: String = "") = audit.record(user, action, entity, id, details, clock())

    // ------------------------------------------------------------------ Initialisation, utilisateurs
    fun isInitialized() = store.list(Cols.USERS).isNotEmpty()

    /** Premier lancement : crée l'administrateur, la bibliothèque de règles (en brouillon) et les paramètres. */
    fun initialize(login: String, displayName: String, password: String): AppUser {
        if (isInitialized()) throw BusinessException("Application déjà initialisée")
        checkPassword(password)
        val admin = AppUser(Ids.new(), login.trim(), displayName.trim(), setOf(Role.ADMIN), passwordHash = Crypto.hashPassword(password))
        store.put(Cols.USERS, admin, admin.id, deviceId)
        TunisianRuleSeed.rules().forEach { r ->
            store.put(Cols.RULES, r.copy(history = listOf(tn.smartrh.core.rules.RuleChange(clock(), "system", "Installation", "Valeur initiale (à vérifier)"))), "system", deviceId)
        }
        store.put(Cols.SETTINGS, AppSettings(), admin.id, deviceId)
        store.put(Cols.GRID, SalaryGrid(), admin.id, deviceId)
        val y = clock().year
        (HolidayCalendar.proposedFixed(y) + HolidayCalendar.proposedFixed(y + 1)).forEach { store.put(Cols.HOLIDAYS, it, admin.id, deviceId) }
        log(admin, "INITIALISATION", "System", deviceId, "Création de l'administrateur et des règles initiales (brouillon)")
        return admin
    }

    private fun checkPassword(p: String) { if (p.length < 6) throw BusinessException("Le code doit contenir au moins 6 caractères.") }

    fun login(login: String, password: String): AppUser? {
        val u = store.list(Cols.USERS).firstOrNull { it.login.equals(login.trim(), ignoreCase = true) && it.active } ?: return null
        if (!Crypto.verifyPassword(password, u.passwordHash)) { log(u, "CONNEXION_ECHEC", "User", u.id); return null }
        log(u, "CONNEXION", "User", u.id)
        return u
    }

    /** Déverrouillage par biométrie de l'appareil : la donnée biométrique reste dans le matériel Android (jamais stockée ni synchronisée). */
    fun loginByDeviceBiometric(userId: String): AppUser? {
        val dev = store.get(Cols.DEVICE, "device")
        if (dev == null || userId !in dev.biometricUnlockUserIds) return null
        return store.get(Cols.USERS, userId)?.takeIf { it.active }?.also { log(it, "CONNEXION_BIOMETRIE", "User", it.id) }
    }

    fun users(admin: AppUser): List<AppUser> { AccessControl.require(admin, Permission.GERER_UTILISATEURS); return store.list(Cols.USERS) }

    fun saveUser(admin: AppUser, u: AppUser, newPassword: String?): AppUser {
        AccessControl.require(admin, Permission.GERER_UTILISATEURS)
        if (store.list(Cols.USERS).any { it.login.equals(u.login, true) && it.id != u.id }) throw BusinessException("Identifiant déjà utilisé")
        if (u.id == admin.id && Role.ADMIN !in u.roles) throw BusinessException("Vous ne pouvez pas retirer votre propre rôle administrateur.")
        val hash = if (newPassword != null) { checkPassword(newPassword); Crypto.hashPassword(newPassword) } else store.get(Cols.USERS, u.id)?.passwordHash
            ?: throw BusinessException("Mot de passe requis pour un nouvel utilisateur")
        val saved = u.copy(passwordHash = hash)
        save(admin, Cols.USERS, saved)
        log(admin, "UTILISATEUR_MAJ", "User", u.id, "${u.login} rôles=${u.roles.joinToString()}")
        return saved
    }

    // ------------------------------------------------------------------ Paramètres
    fun settings(): AppSettings = store.get(Cols.SETTINGS, "settings") ?: AppSettings()
    fun saveSettings(user: AppUser, s: AppSettings) {
        AccessControl.require(user, Permission.CONFIGURER)
        if (s.shifts.map { it.code }.toSet().size != s.shifts.size) throw BusinessException("Codes de postes en double")
        save(user, Cols.SETTINGS, s); log(user, "PARAMETRES_MAJ", "Settings", "settings")
    }

    // ------------------------------------------------------------------ Employés, équipes, grille
    fun employees(): List<Employee> = store.list(Cols.EMPLOYEES).sortedBy { it.matricule }
    fun employee(id: String) = store.get(Cols.EMPLOYEES, id)
    fun teams() = store.list(Cols.TEAMS).sortedBy { it.code }
    fun departments() = store.list(Cols.DEPARTMENTS).sortedBy { it.code }

    fun saveEmployee(user: AppUser, e: Employee): Employee {
        AccessControl.require(user, Permission.GERER_EMPLOYES)
        if (e.matricule.isBlank() || e.lastName.isBlank() || e.firstName.isBlank()) throw BusinessException("Matricule, nom et prénom sont obligatoires.")
        if (employees().any { it.matricule == e.matricule && it.id != e.id }) throw BusinessException("Matricule ${e.matricule} déjà attribué.")
        if (e.contractEnd != null && e.contractEnd.isBefore(e.hireDate)) throw BusinessException("Fin de contrat antérieure à l'embauche.")
        if (e.dependentChildren < 0) throw BusinessException("Nombre d'enfants invalide")
        val isNew = employee(e.id) == null
        save(user, Cols.EMPLOYEES, e)
        log(user, if (isNew) "EMPLOYE_CREATION" else "EMPLOYE_MAJ", "Employee", e.id, "${e.matricule} ${e.fullName}")
        return e
    }

    fun saveTeam(user: AppUser, t: Team) { AccessControl.require(user, Permission.GERER_PLANNING); save(user, Cols.TEAMS, t); log(user, "EQUIPE_MAJ", "Team", t.id, t.label) }
    fun saveDepartment(user: AppUser, d: Department) { AccessControl.require(user, Permission.GERER_EMPLOYES); save(user, Cols.DEPARTMENTS, d); log(user, "DEPARTEMENT_MAJ", "Department", d.id, d.label) }

    fun grid(): SalaryGrid = store.get(Cols.GRID, "grid") ?: SalaryGrid()
    fun saveGrid(user: AppUser, g: SalaryGrid, comment: String) {
        AccessControl.require(user, Permission.GERER_GRILLE)
        val errs = g.validateStructure()
        if (errs.isNotEmpty()) throw BusinessException(errs.joinToString("\n"))
        val old = grid()
        old.versions.filter { it.status == tn.smartrh.core.grid.GridStatus.VALIDEE }.forEach { v ->
            if (g.versions.none { it.id == v.id && it == v }) throw BusinessException("La version validée « ${v.label} » ne peut pas être modifiée ni supprimée.")
        }
        save(user, Cols.GRID, g); log(user, "GRILLE_MAJ", "Grid", "grid", comment)
    }

    fun validateGridVersion(admin: AppUser, versionId: String) {
        AccessControl.require(admin, Permission.VALIDER_REGLES)
        val g = grid()
        val v = g.versions.firstOrNull { it.id == versionId } ?: throw BusinessException("Version introuvable")
        if (v.source.isBlank()) throw BusinessException("Source (convention / avenant / décision) obligatoire")
        val missing = g.echelons.filter { v.salaryOf(it.id) == null && v.hourlyRateOf(it.id) == null }
        if (missing.isNotEmpty()) throw BusinessException("Salaire manquant pour : ${missing.joinToString { g.echelonLabel(it.id) }}")
        store.put(Cols.GRID, g.copy(versions = g.versions.map { if (it.id == versionId) it.copy(status = tn.smartrh.core.grid.GridStatus.VALIDEE) else it }), admin.id, deviceId)
        log(admin, "GRILLE_VALIDATION", "GridVersion", versionId, v.label)
    }

    fun applyRaise(user: AppUser, raiseId: String) {
        AccessControl.require(user, Permission.GERER_GRILLE)
        val g = grid()
        var ng = g
        tn.smartrh.core.employee.WorkRegime.entries.filter { r -> g.versions.any { it.regime == r } }.forEach { r ->
            ng = ng.copy(raises = g.raises).applyRaise(raiseId, r).let { applied -> ng.copy(versions = ng.versions + applied.versions.filter { v -> ng.versions.none { it.id == v.id } }, raises = applied.raises) }
        }
        store.put(Cols.GRID, ng, user.id, deviceId); log(user, "AUGMENTATION_APPLIQUEE", "Raise", raiseId)
    }

    fun career() = CareerService(grid())
    fun assignments(): List<Assignment> = store.list(Cols.ASSIGNMENTS)
    fun careerOf(employeeId: String) = career().history(assignments(), employeeId)

    fun recordCareerEvent(user: AppUser, a: Assignment) {
        AccessControl.require(user, Permission.GERER_GRILLE)
        if (payroll.isClosed(YearMonth.from(a.from))) throw PeriodLockedException("La période ${YearMonth.from(a.from)} est clôturée : choisir une date d'effet postérieure.")
        career().record(assignments(), a)
        save(user, Cols.ASSIGNMENTS, a)
        log(user, "CARRIERE_${a.type.name}", "Assignment", a.id, "${employee(a.employeeId)?.fullName} → ${grid().echelonLabel(a.echelonId)} au ${a.from}")
    }

    fun positionAt(e: Employee, date: LocalDate, allowDraft: Boolean): Position? = career().positionAt(assignments(), e, date, allowDraft)

    // ------------------------------------------------------------------ Planning
    fun planning() = PlanningService(settings().shifts, settings().rotation)
    fun planningOverrides(): List<PlanningEntry> = store.list(Cols.PLANNING)
    fun monthPlanning(month: YearMonth) = planning().monthPlanning(month, teams(), planningOverrides())
    fun setPlanning(user: AppUser, entry: PlanningEntry) {
        AccessControl.require(user, Permission.GERER_PLANNING)
        if (entry.shiftCode != DefaultShifts.REPOS && planning().shift(entry.shiftCode) == null) throw BusinessException("Poste inconnu : ${entry.shiftCode}")
        save(user, Cols.PLANNING, entry.copy(manual = true)); log(user, "PLANNING_MAJ", "Planning", "${entry.date}|${entry.teamId}", "${entry.employeeId ?: "équipe"} → ${entry.shiftCode}")
    }
    fun plannedShift(e: Employee, date: LocalDate): String? = planning().plannedShiftFor(e.id, teams().firstOrNull { it.id == e.teamId }, date, planningOverrides())

    fun holidays() = HolidayCalendar(store.list(Cols.HOLIDAYS))
    fun saveHoliday(user: AppUser, h: tn.smartrh.core.time.Holiday) { AccessControl.require(user, Permission.CONFIGURER); save(user, Cols.HOLIDAYS, h); log(user, "FERIE_MAJ", "Holiday", h.date.toString(), h.label) }
    fun isRestDay(d: LocalDate) = d.dayOfWeek in settings().rotation.restDays
    fun isWorkingDay(d: LocalDate) = !isRestDay(d) && !holidays().isHoliday(d)

    // ------------------------------------------------------------------ Pointage
    fun punches(): List<Punch> = store.list(Cols.PUNCHES)

    private fun checkPunchAllowed(user: AppUser, employeeId: String, at: LocalDateTime) {
        val e = employee(employeeId) ?: throw BusinessException("Employé introuvable")
        if (!e.active) throw BusinessException("${e.fullName} n'est plus actif.")
        if (payroll.isClosed(YearMonth.from(at))) throw PeriodLockedException("Période ${YearMonth.from(at)} clôturée : pointage impossible.")
        if (user.employeeId == employeeId) AccessControl.require(user, Permission.POINTER_SOI)
        else {
            AccessControl.require(user, Permission.POINTAGE_COLLECTIF)
            val supervisor = user.roles.none { it == Role.ADMIN || it == Role.RH }
            if (supervisor && user.teamIds.isNotEmpty() && e.teamId !in user.teamIds) throw BusinessException("${e.fullName} n'appartient pas à vos équipes.")
        }
        if (at.isAfter(clock().plusMinutes(5))) throw BusinessException("Pointage dans le futur refusé.")
    }

    fun punch(user: AppUser, employeeId: String, type: PunchType, authMethod: String, at: LocalDateTime = clock()): Punch {
        checkPunchAllowed(user, employeeId, at)
        val p = Punch(employeeId = employeeId, at = at, type = type, source = if (user.employeeId == employeeId) PunchSource.INDIVIDUEL else PunchSource.COLLECTIF,
            deviceId = deviceId, recordedBy = user.id, authMethod = authMethod)
        save(user, Cols.PUNCHES, p); log(user, "POINTAGE", "Punch", p.id, "${employee(employeeId)?.fullName} ${type.label} ${at}")
        return p
    }

    fun collectivePunch(user: AppUser, employeeIds: List<String>, type: PunchType, at: LocalDateTime = clock()): List<Punch> {
        AccessControl.require(user, Permission.POINTAGE_COLLECTIF)
        employeeIds.forEach { checkPunchAllowed(user, it, at) }
        val batch = Ids.new()
        val list = employeeIds.map { Punch(employeeId = it, at = at, type = type, source = PunchSource.COLLECTIF, deviceId = deviceId, recordedBy = user.id, batchId = batch, authMethod = "COLLECTIF") }
        list.forEach { save(user, Cols.PUNCHES, it) }
        log(user, "POINTAGE_COLLECTIF", "PunchBatch", batch, "${list.size} employé(s) ${type.label} $at")
        return list
    }

    fun corrections() = store.list(Cols.CORRECTIONS).sortedByDescending { it.requestedAt }

    fun requestCorrection(user: AppUser, req: CorrectionRequest): CorrectionRequest {
        AccessControl.require(user, Permission.DEMANDER_CORRECTION)
        if (user.employeeId != req.employeeId && !AccessControl.can(user, Permission.POINTAGE_COLLECTIF)) throw BusinessException("Correction uniquement pour vous-même.")
        val errs = req.check(); if (errs.isNotEmpty()) throw BusinessException(errs.joinToString("\n"))
        val target = req.newAt ?: punches().firstOrNull { it.id == req.punchId }?.at
        if (target != null && payroll.isClosed(YearMonth.from(target))) throw PeriodLockedException("Période clôturée : correction impossible.")
        val r = req.copy(requestedBy = user.id, requestedAt = clock(), status = CorrectionStatus.EN_ATTENTE)
        save(user, Cols.CORRECTIONS, r); log(user, "CORRECTION_DEMANDE", "Correction", r.id, "${req.action.label} : ${req.justification}")
        return r
    }

    fun decideCorrection(user: AppUser, id: String, approve: Boolean, comment: String): CorrectionRequest {
        AccessControl.require(user, Permission.VALIDER_CORRECTION)
        val r = store.get(Cols.CORRECTIONS, id) ?: throw BusinessException("Demande introuvable")
        if (r.status != CorrectionStatus.EN_ATTENTE) throw BusinessException("Demande déjà traitée")
        if (r.requestedBy == user.id) throw BusinessException("Validation hiérarchique : une autre personne doit valider votre demande.")
        if (user.employeeId != null && user.employeeId == r.employeeId) throw BusinessException("Impossible de valider une correction vous concernant.")
        if (!approve && comment.isBlank()) throw BusinessException("Motif du refus obligatoire")
        val d = r.copy(status = if (approve) CorrectionStatus.APPROUVEE else CorrectionStatus.REFUSEE, decidedBy = user.id, decidedAt = clock(), decisionComment = comment)
        if (approve) {
            val before = punches().associateBy { it.id }
            CorrectionApplier.apply(d, punches(), deviceId).filter { before[it.id] != it }.forEach { save(user, Cols.PUNCHES, it) }
        }
        save(user, Cols.CORRECTIONS, d); log(user, if (approve) "CORRECTION_APPROUVEE" else "CORRECTION_REFUSEE", "Correction", id, comment)
        return d
    }

    fun nightWindow(month: YearMonth): NightWindow? =
        rules.resolve(RuleCodes.PLAGE_NUIT, month.atDay(1), ResolveMode.SIMULATION).rule?.text?.let { NightWindow.parse(it) }

    fun timeEngine(month: YearMonth) = TimeEngine(settings().shifts, nightWindow(month), settings().timeParams)

    data class MonthTime(val summary: HoursSummary, val result: TimeEngine.Result)

    fun monthTime(e: Employee, month: YearMonth): MonthTime {
        val from = PlanningService.mondayOf(month.atDay(1)).minusDays(1).atStartOfDay()
        val to = month.atEndOfMonth().plusDays(2).atStartOfDay()
        val ps = punches().filter { it.employeeId == e.id && !it.at.isBefore(from) && it.at.isBefore(to) }
        val res = timeEngine(month).buildSessions(e.id, ps, { d -> plannedShift(e, d) }, clock())
        val hol = holidays()
        val sum = HoursCalculator.summarize(e.id, month, e.regime, res.sessions, { hol.isHoliday(it) }, { isRestDay(it) },
            res.anomalies.count { it.type == tn.smartrh.core.time.AnomalyType.OUBLI_SORTIE && YearMonth.from(it.date) == month })
        val filtered = res.copy(sessions = res.sessions.filter { YearMonth.from(it.shiftDate) == month }, anomalies = res.anomalies.filter { YearMonth.from(it.date) == month })
        return MonthTime(sum, filtered)
    }

    fun monthAnomalies(month: YearMonth): List<Anomaly> = employees().filter { it.active }.flatMap { monthTime(it, month).result.anomalies }

    // ------------------------------------------------------------------ Congés
    fun leaves() = store.list(Cols.LEAVES).sortedByDescending { it.from }
    fun leaveService() = LeaveService { isWorkingDay(it) }
    fun leaveRules(year: Int): LeaveRules {
        val d = LocalDate.of(year, 1, 1)
        fun v(c: String) = rules.resolve(c, d, ResolveMode.SIMULATION).rule?.value
        return LeaveRules(v(RuleCodes.CONGE_JOURS_PAR_MOIS), v(RuleCodes.CONGE_BONUS_5ANS), v(RuleCodes.CONGE_MAX_OUVRABLES))
    }

    fun leaveBalance(e: Employee, year: Int, at: LocalDate = clock().toLocalDate()): LeaveBalance {
        val prev = if (year > e.hireDate.year) leaveBalance(e, year - 1, LocalDate.of(year - 1, 12, 31)).remaining.max(BigDecimal.ZERO) else BigDecimal.ZERO
        return leaveService().balance(e, year, leaves(), leaveRules(year), at, carriedOver = prev)
    }

    fun submitLeave(user: AppUser, r: LeaveRequest): LeaveRequest {
        val e = employee(r.employeeId) ?: throw BusinessException("Employé introuvable")
        val s = leaveService().submit(user, r.copy(requestedAt = clock()), leaves(), leaveBalance(e, r.from.year))
        save(user, Cols.LEAVES, s); log(user, "CONGE_DEMANDE", "Leave", s.id, "${e.fullName} ${r.type.label} ${r.from}→${r.to}")
        return s
    }

    fun decideLeave(user: AppUser, id: String, approve: Boolean, comment: String): LeaveRequest {
        val r = store.get(Cols.LEAVES, id) ?: throw BusinessException("Demande introuvable")
        if (payroll.isClosed(YearMonth.from(r.from)) && approve) throw PeriodLockedException("Période clôturée.")
        val d = leaveService().decide(user, r, approve, comment)
        save(user, Cols.LEAVES, d); log(user, "CONGE_${d.status.name}", "Leave", id, comment)
        return d
    }

    fun leaveBalanceText(e: Employee): String {
        val b = leaveBalance(e, clock().year)
        return "${e.fullName} — congés ${b.year} : acquis ${b.acquired.toPlainString()} j, report ${b.carriedOver.toPlainString()} j, pris ${b.taken.toPlainString()} j, " +
            "en attente ${b.pending.toPlainString()} j, solde ${b.remaining.toPlainString()} j."
    }

    // ------------------------------------------------------------------ Avances et prêts
    fun advances() = store.list(Cols.ADVANCES)
    fun loans() = store.list(Cols.LOANS)

    fun saveAdvance(user: AppUser, a: Advance, approve: Boolean? = null): Advance {
        AccessControl.require(user, Permission.GERER_AVANCES_PRETS)
        if (payroll.isClosed(a.deductionMonth)) throw PeriodLockedException("Mois de retenue clôturé")
        if (a.amount <= BigDecimal.ZERO) throw BusinessException("Montant invalide")
        val v = when (approve) { true -> a.copy(status = FinanceStatus.ACCORDEE, approvedBy = user.id); false -> a.copy(status = FinanceStatus.REFUSEE, approvedBy = user.id); null -> a }
        save(user, Cols.ADVANCES, v); log(user, "AVANCE_${v.status.name}", "Advance", v.id, "${employee(a.employeeId)?.fullName} ${a.amount}")
        return v
    }

    fun saveLoan(user: AppUser, l: Loan, approve: Boolean? = null): Loan {
        AccessControl.require(user, Permission.GERER_AVANCES_PRETS)
        val withSchedule = if (l.schedule.isEmpty()) FinanceService.buildSchedule(l) else l
        if (withSchedule.schedule.any { payroll.isClosed(it.month) && !it.paid } && l.status == FinanceStatus.DEMANDEE) throw PeriodLockedException("Première échéance dans une période clôturée")
        val v = when (approve) { true -> withSchedule.copy(status = FinanceStatus.ACCORDEE, approvedBy = user.id); false -> withSchedule.copy(status = FinanceStatus.REFUSEE, approvedBy = user.id); null -> withSchedule }
        save(user, Cols.LOANS, v); log(user, "PRET_${v.status.name}", "Loan", v.id, "${employee(l.employeeId)?.fullName} ${l.principal} en ${l.installmentsCount} mois")
        return v
    }

    // ------------------------------------------------------------------ Paie
    fun monthlyItems(employeeId: String, month: YearMonth): List<PayItem> = store.get(Cols.ITEMS, "$employeeId|$month")?.items.orEmpty()
    fun saveMonthlyItems(user: AppUser, employeeId: String, month: YearMonth, items: List<PayItem>) {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        if (payroll.isClosed(month)) throw PeriodLockedException("Période clôturée")
        save(user, Cols.ITEMS, MonthlyItems("$employeeId|$month", employeeId, month.toString(), items))
        log(user, "ELEMENTS_VARIABLES", "Items", "$employeeId|$month", items.joinToString { "${it.label}=${it.amount}" })
    }

    fun buildInput(e: Employee, month: YearMonth, allowDraftGrid: Boolean): PayrollInput {
        val g = grid()
        val pos = positionAt(e, month.atEndOfMonth(), allowDraftGrid)
        val label = pos?.let { g.echelonLabel(it.assignment.echelonId) + (g.titles.firstOrNull { t -> t.id == it.assignment.titleId }?.let { t -> " — ${t.label}" } ?: "") } ?: "Position non définie"
        val time = monthTime(e, month)
        val gridHourly = pos?.let { g.versionAt(month.atEndOfMonth(), e.regime, allowDraftGrid)?.hourlyRateOf(it.assignment.echelonId) }
        val vars = variables(e.id, month)
        val installments = FinanceService.installmentsFor(e.id, month, loans())
        val loanBalance = loans().filter { it.employeeId == e.id && it.status == tn.smartrh.core.finance.FinanceStatus.ACCORDEE }
            .fold(BigDecimal.ZERO) { a, l -> a + l.schedule.filter { !it.paid && it.month > month }.fold(BigDecimal.ZERO) { s, i -> s + i.amount } }
        val c = settings().company
        val ech = pos?.let { g.echelon(it.assignment.echelonId) }
        val header = tn.smartrh.core.payroll.PayslipHeader(
            companyName = c.name, companyAddress = c.address, companyCity = c.city, employerCnss = c.cnssEmployerNumber,
            statusLabel = e.statusLabel, familyLine = e.familyLine(), cnssNumber = e.cnssNumber, cin = e.cin,
            qualification = e.qualificationLabel.ifBlank { pos?.let { g.titles.firstOrNull { t -> t.id == it.assignment.titleId }?.label }.orEmpty() },
            category = pos?.let { g.categoryOfEchelon(it.assignment.echelonId)?.code }.orEmpty(),
            echelon = ech?.let { it.label ?: it.number.toString() }.orEmpty(), rating = e.rating,
            leaveBalance = vars?.leaveBalanceOverride ?: runCatching { leaveBalance(e, month.year, month.atEndOfMonth()).remaining }.getOrNull(),
            loanBalance = loanBalance, service = e.service, group = e.group, paymentMode = e.paymentMode, rib = e.rib,
        )
        return PayrollInput(
            employee = e, month = month, baseSalary = pos?.baseSalary, positionLabel = label, hours = time.summary,
            items = monthlyItems(e.id, month), unpaidAbsenceDays = leaveService().unpaidDaysInMonth(e.id, month, leaves()),
            advances = FinanceService.advancesFor(e.id, month, advances()), installments = installments,
            profile = settings().payrollProfile, variables = vars, priorCumuls = priorCumuls(e.id, month), header = header,
            hourlyRate = e.hourlyRate ?: gridHourly, paidLeaveDays = paidLeaveDays(e.id, month), paidHolidayDays = paidHolidayDays(month),
        )
    }

    // ------------------------------------------------------------------ Profil de paie (rubriques de l'entreprise)
    fun payrollProfile() = settings().payrollProfile

    /** Active (ou remplace) le profil de rubriques. Chaque modification crée une version ; les bulletins gardent la version utilisée. */
    fun savePayrollProfile(user: AppUser, p: tn.smartrh.core.payroll.profile.PayrollProfile, comment: String) {
        AccessControl.require(user, Permission.MODIFIER_REGLES)
        p.validateStructure()
        val s = settings()
        val today = clock().toLocalDate()
        val next = s.payrollProfile?.revise(p, user.displayName, today, comment)
            ?: p.copy(version = 1, history = listOf(tn.smartrh.core.payroll.profile.ProfileChange(today, user.displayName, 1, comment.ifBlank { "Création" })))
        store.put(Cols.SETTINGS, s.copy(payrollProfile = next), user.id, deviceId)
        log(user, "PROFIL_PAIE_MAJ", "PayrollProfile", next.ref, comment)
    }

    fun disablePayrollProfile(user: AppUser) {
        AccessControl.require(user, Permission.MODIFIER_REGLES)
        val s = settings()
        store.put(Cols.SETTINGS, s.copy(payrollProfile = null), user.id, deviceId)
        log(user, "PROFIL_PAIE_DESACTIVE", "PayrollProfile", s.payrollProfile?.ref ?: "-", "Retour au moteur standard")
    }

    fun variables(employeeId: String, month: YearMonth) = store.get(Cols.VARIABLES, "$employeeId|$month")
    fun saveVariables(user: AppUser, v: tn.smartrh.core.payroll.profile.MonthlyVariables) {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        val m = YearMonth.parse(v.month)
        if (payroll.isClosed(m)) throw PeriodLockedException("Période clôturée")
        if ((v.irppOverride != null || v.cssOverride != null) && v.overrideReason.isBlank()) throw BusinessException("Justification obligatoire pour reprendre l'IRPP ou la CSS.")
        val fixed = v.copy(id = "${v.employeeId}|${v.month}")
        save(user, Cols.VARIABLES, fixed)
        log(user, "VARIABLES_PAIE", "Variables", fixed.id, (fixed.quantities.map { "${it.key}=${it.value}h" } + fixed.amounts.map { "${it.key}=${it.value}" }).joinToString())
    }

    fun cumulReprises() = store.list(Cols.CUMUL_REPRISES)
    fun saveCumulReprise(user: AppUser, r: tn.smartrh.core.payroll.profile.CumulReprise) {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        if (r.source.isBlank()) throw BusinessException("Indiquer la source des cumuls repris (ancien logiciel, bulletins…).")
        val fixed = r.copy(id = "${r.employeeId}|${r.year}")
        save(user, Cols.CUMUL_REPRISES, fixed); log(user, "REPRISE_CUMULS", "CumulReprise", fixed.id, "jusqu'au mois ${r.throughMonth} : ${r.source}")
    }

    /** Cumuls de l'année avant le mois : reprise de début d'année + bulletins enregistrés (validés de préférence). */
    fun priorCumuls(employeeId: String, month: YearMonth): tn.smartrh.core.payroll.YearCumuls {
        val rep = store.get(Cols.CUMUL_REPRISES, "$employeeId|${month.year}")?.takeIf { it.throughMonth < month.monthValue }
        var c = rep?.cumuls ?: tn.smartrh.core.payroll.YearCumuls()
        val from = (rep?.throughMonth ?: 0) + 1
        store.list(Cols.PAYSLIPS).filter { it.employeeId == employeeId && it.month.year == month.year && it.month.monthValue in from until month.monthValue }
            .groupBy { it.month }.values.forEach { list ->
                val p = list.firstOrNull { it.status != PayslipStatus.SIMULATION } ?: list.maxBy { it.computedAt }
                c += tn.smartrh.core.payroll.YearCumuls(1, p.gross, p.taxableMonthly, p.cnssEmployee, p.irpp, p.css, p.net)
            }
        return c
    }

    fun paidLeaveDays(employeeId: String, month: YearMonth): BigDecimal {
        val ls = leaveService()
        return leaves().filter { it.employeeId == employeeId && it.active && it.status == tn.smartrh.core.leave.LeaveStatus.APPROUVEE && it.paid && !it.type.inHours && it.type.deductsAnnualBalance }
            .mapNotNull { r ->
                val from = maxOf(r.from, month.atDay(1)); val to = minOf(r.to, month.atEndOfMonth())
                if (from.isAfter(to)) null else ls.countDays(r.copy(from = from, to = to))
            }.fold(BigDecimal.ZERO) { a, b -> a + b }
    }

    fun paidHolidayDays(month: YearMonth): Int = (1..month.lengthOfMonth()).map { month.atDay(it) }.count { holidays().isHoliday(it) && !isRestDay(it) }

    // ------------------------------------------------------------------ Conformité (bulletins originaux)
    fun references() = store.list(Cols.REFERENCES).sortedBy { it.month }
    fun saveReference(user: AppUser, r: tn.smartrh.core.payroll.conformity.ReferencePayslip) {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        if (r.lines.isEmpty()) throw BusinessException("Saisir au moins une rubrique du bulletin original.")
        save(user, Cols.REFERENCES, r); log(user, "REFERENCE_MAJ", "Reference", r.id, r.label)
    }
    fun deleteReference(user: AppUser, id: String) {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        store.remove(Cols.REFERENCES, id, user.id, deviceId); log(user, "REFERENCE_SUPPRESSION", "Reference", id)
    }

    /** Fiche originale vs fiche générée : le bulletin est recalculé en simulation (rien n'est enregistré). */
    fun conformity(user: AppUser, refId: String): tn.smartrh.core.payroll.conformity.ConformityReport {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        val r = store.get(Cols.REFERENCES, refId) ?: throw BusinessException("Bulletin de référence introuvable")
        val e = r.employeeId?.let { employee(it) } ?: throw BusinessException("Associer le bulletin de référence à un salarié.")
        val gen = simulate(user, e, r.month)
        return tn.smartrh.core.payroll.conformity.ConformityChecker.compare(r, gen, "${r.label} — original vs généré")
    }

    fun conformityPdf(user: AppUser, refIds: List<String>): ByteArray {
        val reps = refIds.map { conformity(user, it) }
        log(user, "EXPORT_CONFORMITE", "Reference", refIds.joinToString())
        return tn.smartrh.core.payroll.conformity.ConformityChecker.pdf(reps, "Profil : ${payrollProfile()?.ref ?: "moteur standard"}.")
    }

    fun conformityXlsx(user: AppUser, refIds: List<String>): ByteArray {
        val reps = refIds.map { conformity(user, it) }
        log(user, "EXPORT_CONFORMITE", "Reference", refIds.joinToString())
        return tn.smartrh.core.payroll.conformity.ConformityChecker.xlsx(reps)
    }

    /** Ajoute la classification proposée (familles et 13 titres) sans salaire ni coefficient : à compléter selon la convention. */
    fun addDefaultClassification(user: AppUser) {
        AccessControl.require(user, Permission.GERER_GRILLE)
        var g = grid()
        for (fam in tn.smartrh.core.payroll.profile.DefaultClassification.families) {
            val cat = g.categories.firstOrNull { it.code == fam.code } ?: tn.smartrh.core.grid.Category(Ids.new(), fam.code, fam.label, g.categories.size + 1)
                .also { g = g.copy(categories = g.categories + it) }
            fam.titles.filter { t -> g.titles.none { it.label.equals(t, true) } }
                .forEach { t -> g = g.copy(titles = g.titles + tn.smartrh.core.grid.JobTitle(Ids.new(), cat.id, t)) }
        }
        store.put(Cols.GRID, g, user.id, deviceId); log(user, "CLASSIFICATION_AJOUT", "Grid", "grid", "Classification proposée (13 titres)")
    }

    fun payableEmployees(month: YearMonth) = employees().filter { e ->
        e.hireDate <= month.atEndOfMonth() && (e.exitDate == null || !e.exitDate.isBefore(month.atDay(1)))
    }

    fun simulate(user: AppUser, e: Employee, month: YearMonth, pinned: Map<String, String> = emptyMap()) = payroll.simulate(user, buildInput(e, month, true), pinned)

    fun simulateAndSaveAll(user: AppUser, month: YearMonth): List<Payslip> =
        payableEmployees(month).filter { e -> payslips(month).none { it.employeeId == e.id && it.status != PayslipStatus.SIMULATION } }
            .map { payroll.saveDraft(user, simulate(user, it, month)) }

    fun validatePayslip(user: AppUser, e: Employee, month: YearMonth): Payslip = payroll.validate(user, buildInput(e, month, false))

    fun closePeriod(user: AppUser, month: YearMonth): PayPeriod {
        val p = payroll.close(user, month, payableEmployees(month).map { it.id }.toSet())
        var ls = loans()
        payableEmployees(month).forEach { ls = FinanceService.markPaid(ls, it.id, month) }
        ls.forEach { store.put(Cols.LOANS, it, user.id, deviceId) }
        return p
    }

    fun payslips(month: YearMonth) = store.list(Cols.PAYSLIPS).filter { it.month == month }.sortedBy { it.matricule }
    fun allPayslips() = store.list(Cols.PAYSLIPS)
    fun compare(a: Payslip, b: Payslip): PayslipComparison = PayslipComparator.compare(a, b)

    /** Recalcule en simulation un mois clôturé (ex. nouvelle version de règle) sans toucher aux bulletins clôturés. */
    fun resimulateMonth(user: AppUser, month: YearMonth, pinned: Map<String, String> = emptyMap()): List<PayslipComparison> {
        AccessControl.require(user, Permission.SIMULER_PAIE)
        return payslips(month).filter { it.status != PayslipStatus.SIMULATION }.mapNotNull { closed ->
            val e = employee(closed.employeeId) ?: return@mapNotNull null
            compare(closed, engine.compute(buildInput(e, month, true), ResolveMode.SIMULATION, pinned, user.displayName))
        }
    }

    // ------------------------------------------------------------------ Documents
    private fun nextRef(user: AppUser, prefix: String): String {
        val s = settings(); val n = s.documentCounter + 1
        store.put(Cols.SETTINGS, s.copy(documentCounter = n), user.id, deviceId)
        return "$prefix-${clock().year}-${n.toString().padStart(5, '0')}"
    }

    private fun titleOf(e: Employee): String {
        val a = career().assignmentAt(assignments(), e.id, clock().toLocalDate()) ?: return "[fonction à renseigner]"
        return grid().titles.firstOrNull { it.id == a.titleId }?.label ?: "[fonction à renseigner]"
    }

    fun payslipPdf(user: AppUser, p: Payslip): ByteArray {
        AccessControl.require(user, Permission.VOIR_SALAIRES)
        val e = employee(p.employeeId) ?: throw BusinessException("Employé introuvable")
        log(user, "EXPORT_BULLETIN", "Payslip", p.id)
        val model = settings().payrollProfile?.bulletinModel ?: tn.smartrh.core.payroll.profile.BulletinModel.STANDARD
        return payslipPdf(p, e, model)
    }

    /** Bulletin au modèle choisi (plusieurs modèles disponibles). */
    fun payslipPdf(user: AppUser, p: Payslip, model: tn.smartrh.core.payroll.profile.BulletinModel): ByteArray {
        AccessControl.require(user, Permission.VOIR_SALAIRES)
        val e = employee(p.employeeId) ?: throw BusinessException("Employé introuvable")
        log(user, "EXPORT_BULLETIN", "Payslip", p.id, model.name)
        return payslipPdf(p, e, model)
    }

    private fun payslipPdf(p: Payslip, e: Employee, model: tn.smartrh.core.payroll.profile.BulletinModel): ByteArray = when (model) {
        tn.smartrh.core.payroll.profile.BulletinModel.STANDARD -> DocumentGenerator.payslipPdf(p, e, settings().company)
        tn.smartrh.core.payroll.profile.BulletinModel.INDUSTRIEL -> tn.smartrh.core.docs.IndustrialPayslip.pdf(p, e, settings().company)
    }

    fun attestationTravail(user: AppUser, e: Employee): ByteArray {
        AccessControl.require(user, Permission.EXPORTER)
        val ref = nextRef(user, "AT"); log(user, "ATTESTATION_TRAVAIL", "Employee", e.id, ref)
        return DocumentGenerator.attestationTravail(e, settings().company, titleOf(e), clock().toLocalDate(), ref)
    }

    fun attestationSalaire(user: AppUser, e: Employee, months: Int = 3): ByteArray {
        AccessControl.require(user, Permission.EXPORTER); AccessControl.require(user, Permission.VOIR_SALAIRES)
        val slips = store.list(Cols.PAYSLIPS).filter { it.employeeId == e.id && it.status != PayslipStatus.SIMULATION }.sortedBy { it.month }.takeLast(months)
        val ref = nextRef(user, "AS"); log(user, "ATTESTATION_SALAIRE", "Employee", e.id, ref)
        return DocumentGenerator.attestationSalaire(e, settings().company, titleOf(e), slips, clock().toLocalDate(), ref)
    }

    fun certificatPresence(user: AppUser, e: Employee, from: LocalDate, to: LocalDate): ByteArray {
        AccessControl.require(user, Permission.EXPORTER)
        var days = 0
        var m = YearMonth.from(from)
        while (!m.isAfter(YearMonth.from(to))) {
            days += monthTime(e, m).result.sessions.filter { it.complete && !it.shiftDate.isBefore(from) && !it.shiftDate.isAfter(to) }.map { it.shiftDate }.distinct().size
            m = m.plusMonths(1)
        }
        val ref = nextRef(user, "CP"); log(user, "CERTIFICAT_PRESENCE", "Employee", e.id, ref)
        return DocumentGenerator.certificatPresence(e, settings().company, from, to, days, clock().toLocalDate(), ref)
    }

    fun etatMensuelXlsx(user: AppUser, month: YearMonth): ByteArray { AccessControl.require(user, Permission.EXPORTER); log(user, "EXPORT_ETAT_XLSX", "Period", month.toString()); return DocumentGenerator.etatMensuelXlsx(month, payslips(month), settings().company) }
    fun etatMensuelPdf(user: AppUser, month: YearMonth): ByteArray { AccessControl.require(user, Permission.EXPORTER); log(user, "EXPORT_ETAT_PDF", "Period", month.toString()); return DocumentGenerator.etatMensuelPdf(month, payslips(month), settings().company) }
    fun livreDePaie(user: AppUser, year: Int): ByteArray { AccessControl.require(user, Permission.EXPORTER); log(user, "EXPORT_LIVRE_PAIE", "Year", year.toString()); return DocumentGenerator.livreDePaieXlsx(year, allPayslips(), settings().company) }
    fun exportComptableCsv(user: AppUser, month: YearMonth): ByteArray { AccessControl.require(user, Permission.EXPORTER); log(user, "EXPORT_COMPTABLE", "Period", month.toString()); return DocumentGenerator.accountingCsv(month, payslips(month), settings().accounting) }
    fun exportComptableXlsx(user: AppUser, month: YearMonth): ByteArray { AccessControl.require(user, Permission.EXPORTER); log(user, "EXPORT_COMPTABLE", "Period", month.toString()); return DocumentGenerator.accountingXlsx(month, payslips(month), settings().accounting) }

    fun documents(employeeId: String) = store.list(Cols.DOCUMENTS).filter { it.employeeId == employeeId }.sortedByDescending { it.addedAt }

    /** Ajoute un document scanné : classement automatique d'après le texte OCR si le type n'est pas imposé. */
    fun addDocument(user: AppUser, employeeId: String, fileName: String, mime: String, bytes: ByteArray, ocrText: String, forcedType: tn.smartrh.core.docs.DocType? = null, title: String? = null): EmployeeDocument {
        AccessControl.require(user, Permission.GERER_DOCUMENTS)
        val c = DocumentClassifier.classify(ocrText)
        val type = forcedType ?: c.type
        val d = EmployeeDocument(employeeId = employeeId, type = type, title = title ?: type.label, fileName = fileName, mimeType = mime, sizeBytes = bytes.size.toLong(),
            sha256 = Hash.sha256(bytes), addedAt = clock(), addedBy = user.displayName, ocrText = ocrText.take(4000), autoClassified = forcedType == null,
            confidence = if (forcedType == null) c.confidence else 1.0, confidential = type in setOf(tn.smartrh.core.docs.DocType.CIN, tn.smartrh.core.docs.DocType.CERTIFICAT_MEDICAL, tn.smartrh.core.docs.DocType.AVERTISSEMENT))
        save(user, Cols.DOCUMENTS, d); log(user, "DOCUMENT_AJOUT", "Document", d.id, "${type.label} ${fileName} sha256=${d.sha256.take(12)}")
        return d
    }

    // ------------------------------------------------------------------ Tableaux de bord, alertes, assistant
    fun categoryLabel(employeeId: String, month: YearMonth): String {
        val a = career().assignmentAt(assignments(), employeeId, month.atEndOfMonth()) ?: return "Non classé"
        return grid().categories.firstOrNull { it.id == a.categoryId }?.label ?: "Non classé"
    }

    fun dashboard() = DashboardService(employees(), { id, m -> categoryLabel(id, m) },
        { id -> employee(id)?.departmentId?.let { d -> departments().firstOrNull { it.id == d }?.label } ?: "Sans département" },
        { id -> employee(id)?.teamId?.let { t -> teams().firstOrNull { it.id == t }?.label } ?: "Sans équipe" })

    fun alerts(): List<Alert> {
        val today = clock().toLocalDate()
        return AlertService(career(), rules).compute(today, employees(), assignments(), monthAnomalies(YearMonth.from(today)),
            upcomingRaises = grid().raises.filter { !it.applied }.map { it.effectiveDate to it.label }, companyMissing = settings().company.missingFields())
    }

    fun assistant(user: AppUser): HrAssistant {
        AccessControl.require(user, Permission.UTILISER_ASSISTANT)
        val canSeePay = AccessControl.can(user, Permission.VOIR_SALAIRES)
        val svc = this
        return HrAssistant(object : AssistantData {
            override val employees = svc.employees()
            override val payslips = if (canSeePay) svc.allPayslips() else emptyList()
            override val rules = svc.rules.all()
            private val cache = HashMap<YearMonth, List<HoursSummary>>()
            override fun hours(month: YearMonth) = cache.getOrPut(month) { svc.employees().filter { it.active }.map { svc.monthTime(it, month).summary } }
            override fun anomalies(month: YearMonth) = svc.monthAnomalies(month)
            override fun leaveBalanceText(employeeId: String) = svc.employee(employeeId)?.let { svc.leaveBalanceText(it) }
        })
    }

    // ------------------------------------------------------------------ Sauvegarde
    fun backup(user: AppUser, password: String): ByteArray {
        AccessControl.require(user, Permission.SAUVEGARDER)
        log(user, "SAUVEGARDE", "Backup", deviceId)
        return BackupService.create(store, password, deviceId, excludeCollections = SyncPolicy.LOCAL_ONLY)
    }

    fun restore(user: AppUser, data: ByteArray, password: String): Int {
        AccessControl.require(user, Permission.SAUVEGARDER)
        if (Role.ADMIN !in user.roles) throw BusinessException("La restauration est réservée à l'administrateur.")
        val device = store.get(Cols.DEVICE, "device")
        val n = BackupService.restore(store, data, password)
        device?.let { store.put(Cols.DEVICE, it, user.id, deviceId) }
        log(user, "RESTAURATION", "Backup", deviceId, "$n documents")
        return n
    }

    fun auditEntries(user: AppUser) = audit.entries(user).sortedWith(compareByDescending<AuditEntry> { it.at }.thenByDescending { it.seq })
}
