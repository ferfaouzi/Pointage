package tn.smartrh.core

import tn.smartrh.core.app.HrService
import tn.smartrh.core.employee.CompanyProfile
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.Team
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.CareerEventType
import tn.smartrh.core.grid.Category
import tn.smartrh.core.grid.Echelon
import tn.smartrh.core.grid.EchelonValue
import tn.smartrh.core.grid.GridStatus
import tn.smartrh.core.grid.GridVersion
import tn.smartrh.core.grid.JobTitle
import tn.smartrh.core.grid.Qualification
import tn.smartrh.core.grid.SalaryGrid
import tn.smartrh.core.rules.Bracket
import tn.smartrh.core.rules.RuleCodes
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Role
import tn.smartrh.core.store.InMemoryDocStore
import tn.smartrh.core.time.DefaultShifts
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Jeu de données de TEST. Les montants de grille et les taux de majoration ci-dessous sont des valeurs
 * fictives destinées uniquement aux tests automatiques (ce ne sont pas des valeurs légales ou conventionnelles).
 */
class Fixture(var now: LocalDateTime = LocalDateTime.of(2026, 12, 20, 10, 0)) {
    val store = InMemoryDocStore()
    val hr = HrService(store, "DEVICE-TEST") { now }
    val admin: AppUser = hr.initialize("admin", "Admin Test", "secret123")

    val rh = hr.saveUser(admin, AppUser("u-rh", "rh", "Responsable RH", setOf(Role.RH)), "rhpass1")
    val paie = hr.saveUser(admin, AppUser("u-paie", "paie", "Gestionnaire paie", setOf(Role.PAIE)), "paiepass1")
    val chef = hr.saveUser(admin, AppUser("u-chef", "chef", "Chef équipe A", setOf(Role.CHEF_EQUIPE), employeeId = "e-chef", teamIds = setOf("t-a")), "chefpass1")
    val auditor = hr.saveUser(admin, AppUser("u-aud", "audit", "Auditeur", setOf(Role.AUDITEUR)), "audpass1")

    init {
        // Valeurs de test pour les règles livrées sans valeur.
        fun setTest(code: String, value: String? = null, text: String? = null, brackets: List<Bracket>? = null) {
            val r = hr.rules.versions(code).first { it.status == RuleStatus.BROUILLON }
            hr.rules.editDraft(admin, r.id, { it.copy(value = value?.let(::BigDecimal) ?: it.value, text = text ?: it.text, brackets = brackets ?: it.brackets, source = "VALEUR DE TEST") }, "test")
        }
        setTest(RuleCodes.MAJ_HS, "75"); setTest(RuleCodes.MAJ_HS_NUIT, "100"); setTest(RuleCodes.MAJ_HS_REPOS, "100")
        setTest(RuleCodes.MAJ_FERIE_TRAVAILLE, "100"); setTest(RuleCodes.MAJ_NUIT, "25"); setTest(RuleCodes.PLAGE_NUIT, text = "22:00-05:00")
        setTest(RuleCodes.ACCIDENT_TRAVAIL, "1"); setTest(RuleCodes.TFP, "2"); setTest(RuleCodes.FOPROLOS, "1"); setTest(RuleCodes.HS_PLAFOND_HEBDO, "20")
        setTest(RuleCodes.PRIME_ANCIENNETE, brackets = listOf(Bracket(BigDecimal("0"), BigDecimal("5"), BigDecimal("0")), Bracket(BigDecimal("5"), BigDecimal("10"), BigDecimal("3")), Bracket(BigDecimal("10"), null, BigDecimal("5"))))
        setTest(RuleCodes.CONVENTION_APPLICABLE, text = "Convention de TEST")
    }

    fun validateAllRules() {
        hr.rules.pendingValidation().filter { it.hasValue }.forEach { hr.rules.validate(admin, it.id, "test") }
    }

    val grid = SalaryGrid(
        categories = listOf(Category("c-ouv", "OUV", "Ouvriers", 1), Category("c-maitrise", "AM", "Agents de maîtrise", 2)),
        titles = listOf(JobTitle("t-op", "c-ouv", "Opérateur de production"), JobTitle("t-elec", "c-ouv", "Électricien"), JobTitle("t-chef", "c-maitrise", "Chef d'équipe")),
        qualifications = listOf(Qualification("q-os1", "c-ouv", "OS1", "Ouvrier spécialisé 1", 1), Qualification("q-op1", "c-ouv", "OP1", "Ouvrier professionnel 1", 2),
            Qualification("q-am1", "c-maitrise", "AM1", "Agent de maîtrise 1", 3)),
        echelons = listOf(Echelon("e-os1-1", "q-os1", 1), Echelon("e-os1-2", "q-os1", 2, minYearsInPrevious = 2), Echelon("e-os1-3", "q-os1", 3, 3),
            Echelon("e-op1-1", "q-op1", 1), Echelon("e-op1-2", "q-op1", 2, 2), Echelon("e-am1-1", "q-am1", 1)),
        versions = listOf(GridVersion("gv-2026", "Grille TEST 2026", LocalDate.of(2026, 1, 1), BigDecimal("5.000"), WorkRegime.H48, listOf(
            EchelonValue("e-os1-1", BigDecimal("120")), EchelonValue("e-os1-2", BigDecimal("125")), EchelonValue("e-os1-3", BigDecimal("130")),
            EchelonValue("e-op1-1", BigDecimal("140")), EchelonValue("e-op1-2", BigDecimal("146")), EchelonValue("e-am1-1", null, BigDecimal("1100.000")),
        ), "GRILLE DE TEST", GridStatus.VALIDEE)),
    )

    val teamA = Team("t-a", "A", "Équipe A", rotating = true, rotationOffset = 0)
    val teamB = Team("t-b", "B", "Équipe B", rotating = true, rotationOffset = 1)
    val teamC = Team("t-c", "C", "Équipe C", rotating = true, rotationOffset = 2)
    val central = Team("t-central", "CEN", "Poste central", rotating = false, fixedShiftCode = DefaultShifts.CENTRAL)

    fun setupCompany() {
        hr.saveSettings(admin, hr.settings().copy(company = CompanyProfile("SOCIÉTÉ TEST SARL", "SARL", "0000000/A/M/000", "00000000", "Zone industrielle", "Sfax", activity = "Activité de test")))
        hr.saveGrid(admin, grid, "grille test")
        listOf(teamA, teamB, teamC, central).forEach { hr.saveTeam(admin, it) }
    }

    fun employee(id: String, mat: String, team: String, hire: LocalDate = LocalDate.of(2018, 3, 1), regime: WorkRegime = WorkRegime.H48,
                 echelon: String = "e-os1-1", children: Int = 0, head: Boolean = false): Employee {
        val e = hr.saveEmployee(rh, Employee(id, mat, "NOM$mat", "Prénom$mat", cin = "0${mat}0000", hireDate = hire, teamId = team, regime = regime, dependentChildren = children, headOfFamily = head))
        val q = grid.echelons.first { it.id == echelon }.qualificationId
        val c = grid.qualifications.first { it.id == q }.categoryId
        hr.recordCareerEvent(admin, Assignment(employeeId = id, from = hire, type = CareerEventType.EMBAUCHE, categoryId = c,
            titleId = grid.titles.first { it.categoryId == c }.id, qualificationId = q, echelonId = echelon))
        return e
    }
}
