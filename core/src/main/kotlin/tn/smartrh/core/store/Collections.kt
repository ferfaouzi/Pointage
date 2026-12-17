package tn.smartrh.core.store

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import tn.smartrh.core.docs.AccountingConfig
import tn.smartrh.core.docs.EmployeeDocument
import tn.smartrh.core.employee.CompanyProfile
import tn.smartrh.core.employee.Department
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.Team
import tn.smartrh.core.finance.Advance
import tn.smartrh.core.finance.Loan
import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.SalaryGrid
import tn.smartrh.core.leave.LeaveRequest
import tn.smartrh.core.payroll.PayItem
import tn.smartrh.core.payroll.PayPeriod
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.AuditEntry
import tn.smartrh.core.time.CorrectionRequest
import tn.smartrh.core.time.Holiday
import tn.smartrh.core.time.PlanningEntry
import tn.smartrh.core.time.Punch
import tn.smartrh.core.time.RotationConfig
import tn.smartrh.core.time.ShiftDef
import tn.smartrh.core.time.TimeParams

/** Éléments variables saisis pour un salarié et un mois (primes, indemnités, retenues). */
@Serializable
data class MonthlyItems(val id: String, val employeeId: String, val month: String, val items: List<PayItem>)

/** Paramètres globaux de l'entreprise (synchronisés). */
@Serializable
data class AppSettings(
    val id: String = "settings",
    val company: CompanyProfile = CompanyProfile(),
    val shifts: List<ShiftDef> = tn.smartrh.core.time.DefaultShifts.all,
    val rotation: RotationConfig = RotationConfig(),
    val timeParams: TimeParams = TimeParams(),
    val accounting: AccountingConfig = AccountingConfig(),
    val leavePaidOverrides: Map<String, Boolean> = emptyMap(),
    val autoBackupDays: Int = 1,
    val documentCounter: Int = 0,
    /** Profil de rubriques de l'entreprise : null = moteur standard. */
    val payrollProfile: tn.smartrh.core.payroll.profile.PayrollProfile? = null,
)

/** Paramètres propres à l'appareil : JAMAIS synchronisés. */
@Serializable
data class DeviceSettings(
    val id: String = "device",
    val deviceId: String,
    val mode: String = "AUTONOME",
    val serverUrl: String = "",
    val lastPushSeq: Long = 0,
    val lastPullSeq: Long = 0,
    val biometricUnlockUserIds: Set<String> = emptySet(),
)

object Cols {
    val USERS = Col("users", AppUser.serializer(), { it.id })
    val EMPLOYEES = Col("employees", Employee.serializer(), { it.id })
    val DEPARTMENTS = Col("departments", Department.serializer(), { it.id })
    val TEAMS = Col("teams", Team.serializer(), { it.id })
    val ASSIGNMENTS = Col("assignments", Assignment.serializer(), { it.id })
    val GRID = Col("grid", SalaryGrid.serializer(), { "grid" })
    val RULES = Col("rules", RuleVersion.serializer(), { it.id })
    val PUNCHES = Col("punches", Punch.serializer(), { it.id })
    val CORRECTIONS = Col("corrections", CorrectionRequest.serializer(), { it.id })
    val PLANNING = Col("planning", PlanningEntry.serializer(), { "${it.date}|${it.teamId}|${it.employeeId ?: ""}" })
    val HOLIDAYS = Col("holidays", Holiday.serializer(), { it.date.toString() })
    val LEAVES = Col("leaves", LeaveRequest.serializer(), { it.id })
    val PAYSLIPS = Col("payslips", Payslip.serializer(), { it.id })
    val PERIODS = Col("periods", PayPeriod.serializer(), { it.month.toString() })
    val ITEMS = Col("items", MonthlyItems.serializer(), { it.id })
    val ADVANCES = Col("advances", Advance.serializer(), { it.id })
    val LOANS = Col("loans", Loan.serializer(), { it.id })
    val DOCUMENTS = Col("documents", EmployeeDocument.serializer(), { it.id })
    val AUDIT = Col("audit", AuditEntry.serializer(), { "${it.deviceId}-${it.seq.toString().padStart(12, '0')}" })
    val SETTINGS = Col("settings", AppSettings.serializer(), { it.id })
    val VARIABLES = Col("variables", tn.smartrh.core.payroll.profile.MonthlyVariables.serializer(), { it.id })
    val REFERENCES = Col("references", tn.smartrh.core.payroll.conformity.ReferencePayslip.serializer(), { it.id })
    val CUMUL_REPRISES = Col("cumul_reprises", tn.smartrh.core.payroll.profile.CumulReprise.serializer(), { it.id })
    val DEVICE = Col("device_settings", DeviceSettings.serializer(), { it.id }, syncable = false)
}
