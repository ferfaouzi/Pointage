package tn.smartrh.core

import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.CareerEventType
import tn.smartrh.core.grid.ScheduledRaise
import tn.smartrh.core.payroll.PayslipStatus
import tn.smartrh.core.rules.RuleCodes
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.store.Cols
import tn.smartrh.core.time.CorrectionAction
import tn.smartrh.core.time.CorrectionRequest
import tn.smartrh.core.time.PunchType
import tn.smartrh.core.util.AccessDeniedException
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.PeriodLockedException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LifecycleTest {
    private val nov = YearMonth.of(2026, 11)

    private fun Fixture.workMonth(empId: String, month: YearMonth, shiftStart: Int, hours: Int = 8) {
        var d = month.atDay(1)
        while (!d.isAfter(month.atEndOfMonth())) {
            if (d.dayOfWeek.value != 7) {
                store.put(Cols.PUNCHES, tn.smartrh.core.time.Punch(employeeId = empId, at = d.atTime(shiftStart, 0), type = PunchType.ENTREE), "t", "D")
                store.put(Cols.PUNCHES, tn.smartrh.core.time.Punch(employeeId = empId, at = d.atTime(shiftStart, 0).plusHours(hours.toLong()), type = PunchType.SORTIE), "t", "D")
            }
            d = d.plusDays(1)
        }
    }

    @Test fun `cycle complet simulation - validation - cloture - verrouillage - recalcul`() {
        val f = Fixture(); f.setupCompany()
        val e1 = f.employee("e1", "001", "t-central", echelon = "e-am1-1", head = true, children = 2)
        val e2 = f.employee("e2", "002", "t-central", echelon = "e-os1-1")
        f.workMonth("e1", nov, 8); f.workMonth("e2", nov, 8, hours = 9) // e2 : 1 h sup/jour... sur poste central pause 30 min

        // Simulation possible avec règles en brouillon
        val sims = f.hr.simulateAndSaveAll(f.paie, nov)
        assertEquals(2, sims.size)
        assertTrue(sims.all { it.status == PayslipStatus.SIMULATION })
        assertTrue(sims.first { it.employeeId == "e2" }.hours!!.overtimeMinutes > 0)

        // Validation refusée tant que les règles ne sont pas validées par l'administrateur
        assertFailsWith<BusinessException> { f.hr.validatePayslip(f.paie, e1, nov) }
        f.validateAllRules()
        val v1 = f.hr.validatePayslip(f.paie, e1, nov)
        val v2 = f.hr.validatePayslip(f.paie, e2, nov)
        assertEquals(PayslipStatus.VALIDE, v1.status); assertTrue(v1.integrityOk())
        // Le gestionnaire RH ne peut pas clôturer
        assertFailsWith<AccessDeniedException> { f.hr.closePeriod(f.rh, nov) }
        f.hr.closePeriod(f.paie, nov)
        assertTrue(f.hr.payroll.isClosed(nov))
        assertTrue(f.hr.payroll.verifyClosed(nov).isEmpty())

        // Verrouillage : aucune modification possible
        assertFailsWith<PeriodLockedException> { f.hr.payroll.saveDraft(f.paie, f.hr.simulate(f.paie, e1, nov)) }
        assertFailsWith<PeriodLockedException> { f.hr.validatePayslip(f.paie, e1, nov) }
        assertFailsWith<PeriodLockedException> { f.hr.punch(f.admin, "e1", PunchType.ENTREE, "PIN", LocalDateTime.of(2026, 11, 30, 8, 0)) }
        assertFailsWith<PeriodLockedException> { f.hr.saveMonthlyItems(f.paie, "e1", nov, emptyList()) }

        // Nouvelle version de règle (CSS 2 % fictif, effet rétroactif en simulation uniquement)
        val css = f.hr.rules.versions(RuleCodes.CSS_TAUX).first { it.status == RuleStatus.VALIDEE && it.appliesOn(nov.atDay(1)) }
        val draft = f.hr.rules.propose(f.admin, css.copy(value = BigDecimal("2"), source = "TEST : scénario de recalcul"), "scénario")
        val comps = f.hr.resimulateMonth(f.paie, nov, pinned = mapOf(RuleCodes.CSS_TAUX to draft.id))
        val c1 = comps.first { it.a.employeeId == "e1" }
        assertNotEquals(c1.a.css, c1.b.css)
        assertTrue(c1.explanations.any { it.contains("CSS") })
        // Les bulletins clôturés sont intacts
        val closed = f.hr.payslips(nov)
        assertTrue(closed.all { it.status == PayslipStatus.CLOTURE && it.integrityOk() })
        assertEquals(v1.netToPay, closed.first { it.employeeId == "e1" }.netToPay)

        // Altération directe de la base détectée
        val tampered = closed.first().copy(netToPay = BigDecimal("99999.000"))
        f.store.upsertRaw(f.store.rawGet("payslips", tampered.id)!!.copy(json = Cols.PAYSLIPS.encode(tampered)))
        assertTrue(f.hr.payroll.verifyClosed(nov).isNotEmpty())
    }

    @Test fun `changement d echelon, promotion, changement de fonction et augmentation`() {
        val f = Fixture(); f.setupCompany()
        val e = f.employee("e1", "001", "t-a", hire = LocalDate.of(2023, 1, 2), echelon = "e-os1-1")
        assertEquals(BigDecimal("600.000"), f.hr.positionAt(e, LocalDate.of(2026, 5, 1), false)!!.baseSalary)
        // Avancement éligible (2 ans dans l'échelon 1)
        assertTrue(f.hr.career().advancementCandidates(f.hr.assignments(), f.hr.employees(), LocalDate.of(2026, 5, 1)).any { it.first.id == "e1" })
        // Erreurs : avancement vers un échelon inférieur / hors qualification
        assertFailsWith<BusinessException> {
            f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e1", from = LocalDate.of(2026, 6, 1), type = CareerEventType.AVANCEMENT_ECHELON,
                categoryId = "c-ouv", titleId = "t-op", qualificationId = "q-op1", echelonId = "e-op1-1"))
        }
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e1", from = LocalDate.of(2026, 6, 1), type = CareerEventType.AVANCEMENT_ECHELON,
            categoryId = "c-ouv", titleId = "t-op", qualificationId = "q-os1", echelonId = "e-os1-2", decisionRef = "DEC-2026-01"))
        assertEquals(BigDecimal("625.000"), f.hr.positionAt(e, LocalDate.of(2026, 6, 30), false)!!.baseSalary)
        assertEquals(BigDecimal("600.000"), f.hr.positionAt(e, LocalDate.of(2026, 5, 31), false)!!.baseSalary)
        // Promotion vers OP1
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e1", from = LocalDate.of(2026, 9, 1), type = CareerEventType.PROMOTION,
            categoryId = "c-ouv", titleId = "t-op", qualificationId = "q-op1", echelonId = "e-op1-1"))
        // Changement de fonction
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e1", from = LocalDate.of(2026, 10, 1), type = CareerEventType.CHANGEMENT_FONCTION,
            categoryId = "c-ouv", titleId = "t-elec", qualificationId = "q-op1", echelonId = "e-op1-1"))
        // Promotion vers la maîtrise
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e1", from = LocalDate.of(2026, 11, 1), type = CareerEventType.PROMOTION,
            categoryId = "c-maitrise", titleId = "t-chef", qualificationId = "q-am1", echelonId = "e-am1-1"))
        assertEquals(5, f.hr.careerOf("e1").size)
        assertEquals(BigDecimal("700.000"), f.hr.positionAt(e, LocalDate.of(2026, 9, 15), false)!!.baseSalary)
        assertEquals(BigDecimal("1100.000"), f.hr.positionAt(e, LocalDate.of(2026, 11, 15), false)!!.baseSalary)

        // Bulletins avant / après promotion : la comparaison explique la différence
        f.validateAllRules()
        val oct = f.hr.simulate(f.paie, e, YearMonth.of(2026, 10)); val novP = f.hr.simulate(f.paie, e, YearMonth.of(2026, 11))
        val cmp = f.hr.compare(oct, novP)
        assertTrue(cmp.explanations.any { it.contains("Changement de position") }, cmp.explanations.toString())
        assertTrue(cmp.explanations.any { it.contains("Salaire de base modifié") })

        // Augmentation programmée de 5 % au 01/01/2027
        f.hr.saveGrid(f.admin, f.hr.grid().copy(raises = listOf(ScheduledRaise(id = "r1", label = "Augmentation TEST 5 %", effectiveDate = LocalDate.of(2027, 1, 1), percent = BigDecimal("5"), source = "TEST"))), "raise")
        f.hr.applyRaise(f.admin, "r1")
        val g = f.hr.grid()
        assertEquals(2, g.versions.size)
        assertEquals(BigDecimal("1155.000"), f.hr.positionAt(e, LocalDate.of(2027, 1, 15), allowDraft = true)!!.baseSalary)
        assertEquals(BigDecimal("1100.000"), f.hr.positionAt(e, LocalDate.of(2027, 1, 15), allowDraft = false)!!.baseSalary) // version brouillon non validée
        f.hr.validateGridVersion(f.admin, g.versions.last().id)
        assertEquals(BigDecimal("1155.000"), f.hr.positionAt(e, LocalDate.of(2027, 1, 15), allowDraft = false)!!.baseSalary)
        // Une version validée ne peut plus être modifiée
        assertFailsWith<BusinessException> { f.hr.saveGrid(f.admin, f.hr.grid().copy(versions = f.hr.grid().versions.drop(1)), "suppression") }
    }

    @Test fun `pointage individuel, collectif, correction avec validation hierarchique`() {
        val f = Fixture(now = LocalDateTime.of(2026, 12, 7, 17, 0)); f.setupCompany()
        f.employee("e-chef", "100", "t-a", echelon = "e-am1-1")
        f.employee("e1", "001", "t-a"); f.employee("e2", "002", "t-a"); f.employee("e3", "003", "t-b")
        // Le chef pointe collectivement son équipe, mais pas une autre équipe
        val batch = f.hr.collectivePunch(f.chef, listOf("e1", "e2"), PunchType.ENTREE, LocalDateTime.of(2026, 12, 7, 6, 0))
        assertEquals(2, batch.size); assertEquals(1, batch.map { it.batchId }.distinct().size)
        assertFailsWith<BusinessException> { f.hr.collectivePunch(f.chef, listOf("e3"), PunchType.ENTREE, LocalDateTime.of(2026, 12, 7, 6, 0)) }
        // Pointage dans le futur refusé
        assertFailsWith<BusinessException> { f.hr.punch(f.chef, "e-chef", PunchType.ENTREE, "PIN", LocalDateTime.of(2026, 12, 8, 6, 0)) }
        // e1 a oublié sa sortie : correction demandée par le chef, justification obligatoire
        assertFailsWith<BusinessException> { f.hr.requestCorrection(f.chef, CorrectionRequest(employeeId = "e1", action = CorrectionAction.AJOUT, newAt = LocalDateTime.of(2026, 12, 7, 14, 0), newType = PunchType.SORTIE, justification = "oubli", requestedBy = "")) }
        val req = f.hr.requestCorrection(f.chef, CorrectionRequest(employeeId = "e1", action = CorrectionAction.AJOUT, newAt = LocalDateTime.of(2026, 12, 7, 14, 0),
            newType = PunchType.SORTIE, justification = "Oubli de badge constaté par le chef d'équipe", requestedBy = ""))
        // Le demandeur ne peut pas valider sa propre demande
        assertFailsWith<BusinessException> { f.hr.decideCorrection(f.chef, req.id, true, "") }
        f.hr.decideCorrection(f.rh, req.id, true, "Vérifié")
        val e1 = f.hr.employee("e1")!!
        val t = f.hr.monthTime(e1, YearMonth.of(2026, 12))
        assertEquals(1, t.result.sessions.size); assertEquals(480, t.result.sessions[0].workedMinutes)
        // e2 : oubli de sortie signalé
        assertTrue(f.hr.monthTime(f.hr.employee("e2")!!, YearMonth.of(2026, 12)).result.anomalies.any { it.type.name == "OUBLI_SORTIE" })
        // Le journal d'audit trace tout et reste intègre
        assertTrue(f.hr.auditEntries(f.admin).any { it.action == "CORRECTION_APPROUVEE" })
        assertTrue(f.hr.audit.verify().isEmpty())
    }

    @Test fun `planning - rotation automatique des trois postes et poste central`() {
        val f = Fixture(); f.setupCompany()
        val plan = f.hr.monthPlanning(YearMonth.of(2026, 1))
        val mon5 = LocalDate.of(2026, 1, 5); val mon12 = LocalDate.of(2026, 1, 12); val mon19 = LocalDate.of(2026, 1, 19); val mon26 = LocalDate.of(2026, 1, 26)
        fun at(d: LocalDate, t: String) = plan.first { it.date == d && it.teamId == t }.shiftCode
        assertEquals(listOf("MATIN", "APRES_MIDI", "NUIT", "MATIN"), listOf(mon5, mon12, mon19, mon26).map { at(it, "t-a") })
        assertEquals(listOf("APRES_MIDI", "NUIT", "MATIN"), listOf(mon5, mon12, mon19).map { at(it, "t-b") })
        assertEquals(listOf("NUIT", "MATIN", "APRES_MIDI"), listOf(mon5, mon12, mon19).map { at(it, "t-c") })
        assertEquals("CENTRAL", at(mon5, "t-central")); assertEquals("REPOS", at(LocalDate.of(2026, 1, 11), "t-a"))
        // Chaque jour ouvré, les 3 postes sont couverts
        assertEquals(setOf("MATIN", "APRES_MIDI", "NUIT"), listOf("t-a", "t-b", "t-c").map { at(LocalDate.of(2026, 1, 14), it) }.toSet())
        // Contrôle de repos : nuit puis matin le lendemain = 0 h de repos
        val v = f.hr.planning().restViolations(listOf(LocalDate.of(2026, 1, 14) to "NUIT", LocalDate.of(2026, 1, 15) to "MATIN"), 8)
        assertEquals(1, v.size)
    }

    @Test fun `droits - un employe ne voit pas l audit et ne valide pas la paie`() {
        val f = Fixture(); f.setupCompany()
        f.employee("e1", "001", "t-a")
        val emp = f.hr.saveUser(f.admin, tn.smartrh.core.security.AppUser("u-e1", "e1", "Employé 1", setOf(tn.smartrh.core.security.Role.EMPLOYE), employeeId = "e1"), "emppass1")
        assertFailsWith<AccessDeniedException> { f.hr.auditEntries(emp) }
        assertFailsWith<AccessDeniedException> { f.hr.validatePayslip(emp, f.hr.employee("e1")!!, nov) }
        assertFailsWith<AccessDeniedException> { f.hr.rules.validate(f.paie, f.hr.rules.pendingValidation().first().id) }
        assertFailsWith<AccessDeniedException> { f.hr.backup(emp, "motdepasse") }
        assertFailsWith<AccessDeniedException> { f.hr.assistant(f.auditor) }
        assertFailsWith<BusinessException> { f.hr.punch(emp, "e2-inconnu", PunchType.ENTREE, "PIN") }
        // L'employé pointe pour lui-même
        f.hr.punch(emp, "e1", PunchType.ENTREE, "BIOMETRIE_APPAREIL")
        assertEquals(null, f.hr.login("e1", "mauvais"))
        assertEquals("u-e1", f.hr.login("e1", "emppass1")!!.id)
        // Aucun utilisateur ne peut retirer son propre rôle administrateur
        assertFailsWith<BusinessException> { f.hr.saveUser(f.admin, f.admin.copy(roles = setOf(tn.smartrh.core.security.Role.RH)), null) }
    }
}
