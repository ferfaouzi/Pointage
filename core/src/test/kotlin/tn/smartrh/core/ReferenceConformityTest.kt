package tn.smartrh.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.smartrh.core.employee.CompanyProfile
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.MaritalStatus
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.finance.Loan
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
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.payroll.conformity.ConformityChecker
import tn.smartrh.core.payroll.conformity.ConformityReport
import tn.smartrh.core.payroll.conformity.RefColumn
import tn.smartrh.core.payroll.conformity.ReferenceLine
import tn.smartrh.core.payroll.conformity.ReferencePayslip
import tn.smartrh.core.payroll.conformity.RowStatus
import tn.smartrh.core.payroll.profile.MonthlyVariables
import tn.smartrh.core.payroll.profile.ObservedProfile
import tn.smartrh.core.payroll.profile.ProfileEngine
import tn.smartrh.core.payroll.PayrollInput
import tn.smartrh.core.rules.ResolveMode
import tn.smartrh.core.docs.IndustrialPayslip
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Conformité avec les 3 bulletins réels de l'entreprise (août, septembre, octobre 2026).
 * Les montants sont ceux des bulletins ; toutes les données personnelles (nom, CIN, CNSS, RIB, adresse,
 * raison sociale) sont MASQUÉES et remplacées par des valeurs fictives.
 */
class ReferenceConformityTest {
    private fun b(s: String) = BigDecimal(s)
    private fun g(code: String, label: String, amount: String, qty: String? = null) = ReferenceLine(code, label, qty?.let(::b), b(amount), RefColumn.GAIN)
    private fun r(code: String, label: String, amount: String) = ReferenceLine(code, label, null, b(amount), RefColumn.RETENUE)
    private fun t(code: String, label: String, amount: String) = ReferenceLine(code, label, null, b(amount), RefColumn.TOTAL)

    private val aug = ReferencePayslip("ref-2026-08", "Fiche originale 1 (août 2026)", "e-ref", YearMonth.of(2026, 8), b("11.538"), listOf(
        g("HN", "Heures normales", "1545.861", "133.98"), g("HCONG", "Heures conges", "454.020", "39.35"), g("HNUIT", "heures nuit", "408.618", "70.83"),
        g("HS25", "heure supp 25 %", "113.505", "7.87"), g("IND_TRANSPORT", "Indemn. de transport", "75.786"), g("PRIME_PRESENCE", "Prime de présence", "14.043"),
        g("PRIME_TRANSPORT", "Prime de transport", "40.000"), g("PRIME_PROD", "PRIME PROD/QUALITE", "108.500"), t("BRUT", "Salaire brut", "2760.333"),
        r("CNSS", "C.N.S.S. COMPLETE", "267.200"), g("PRIME_RENTREE", "PRIME RENTREE SCOLAI", "150.000"), t("IMPOSABLE", "Salaire imposable", "2643.133"),
        r("IRPP", "IRPP (Formule Annuelle)", "505.655"), r("CSS", "contri.social.solid.", "12.159"), t("NET", "Salaire net", "2125.319"),
        r("PRET", "Ret Tunisie Télecom", "34.500"), r("PRET", "Ret Tunisie Télecom", "23.000"), t("NET_A_PAYER", "Net à payer", "2067.819"),
    ), "Solde congé 14,72 J ; solde prêts 575,000")

    private val sep = ReferencePayslip("ref-2026-09", "Fiche originale 2 (septembre 2026)", "e-ref", YearMonth.of(2026, 9), b("11.538"), listOf(
        g("HN", "Heures normales", "1998.497", "173.21"), g("HFER", "HEURS FERIEES", "90.804", "7.87"), g("HNUIT", "heures nuit", "316.660", "54.89"),
        g("HS25", "heure supp 25 %", "317.728", "22.03"), g("HS50", "heure supp 50%", "210.453", "12.16"), g("IND_TRANSPORT", "Indemn. de transport", "79.575"),
        g("PRIME_PRESENCE", "Prime de présence", "14.745"), g("PRIME_TRANSPORT", "Prime de transport", "40.000"), g("PRIME_PROD", "PRIME PROD/QUALITE", "113.000"),
        t("BRUT", "Salaire brut", "3181.462"), r("CNSS", "C.N.S.S. COMPLETE", "307.966"), t("IMPOSABLE", "Salaire imposable", "2873.496"),
        r("IRPP", "IRPP (Formule Annuelle)", "561.751"), r("CSS", "contri.social.solid.", "13.261"), t("NET", "Salaire net", "2298.484"),
        r("PRET", "Ret Tunisie Télecom", "34.500"), r("PRET", "Ret Tunisie Télecom", "23.000"), t("NET_A_PAYER", "Net à payer", "2240.984"),
    ), "Solde congé 16,64 J ; solde prêts 517,500")

    private val oct = ReferencePayslip("ref-2026-10", "Fiche originale 3 (octobre 2026)", "e-ref", YearMonth.of(2026, 10), b("11.538"), listOf(
        g("HN", "Heures normales", "1999.882", "173.33"), g("HNUIT", "heures nuit", "499.422", "86.57"), g("HS25", "heure supp 25 %", "228.885", "15.87"),
        g("HS50", "heure supp 50%", "133.956", "7.74"), g("IND_TRANSPORT", "Indemn. de transport", "79.575"), g("PRIME_PRESENCE", "Prime de présence", "14.745"),
        g("PRIME_TRANSPORT", "Prime de transport", "40.000"), g("PRIME_PROD", "PRIME PROD/QUALITE", "111.000"), t("BRUT", "Salaire brut", "3107.465"),
        r("CNSS", "C.N.S.S. COMPLETE", "300.803"), t("IMPOSABLE", "Salaire imposable", "2806.662"), r("IRPP", "IRPP (Formule Annuelle)", "558.657"),
        r("CSS", "contri.social.solid.", "12.987"), t("NET", "Salaire net", "2235.018"),
        r("PRET", "Ret Tunisie Télecom", "34.500"), r("PRET", "Ret Tunisie Télecom", "23.000"), t("NET_A_PAYER", "Net à payer", "2177.518"),
    ), "Solde congé 18,47 J ; solde prêts 460,000")

    private val refs = listOf(aug, sep, oct)

    private fun vars(m: YearMonth, q: Map<String, String>, a: Map<String, String>, leave: String, prorata: Pair<Int, Int>? = null, irpp: String? = null, css: String? = null) =
        MonthlyVariables("", "e-ref", m.toString(), q.mapValues { b(it.value) }, a.mapValues { b(it.value) },
            prorata?.first?.let { BigDecimal(it) }, prorata?.second?.let { BigDecimal(it) }, irpp?.let(::b), css?.let(::b),
            if (irpp != null) "Reprise du bulletin original (formule annuelle de l'entreprise à confirmer)" else "", b(leave))

    private fun monthVars(withTaxOverride: Boolean) = listOf(
        vars(aug.month, mapOf("HN" to "133.98", "HCONG" to "39.35", "HNUIT" to "70.83", "HS25" to "7.87"), mapOf("PRIME_PROD" to "108.500", "PRIME_RENTREE" to "150.000"),
            "14.72", 20 to 21, "505.655".takeIf { withTaxOverride }, "12.159".takeIf { withTaxOverride }),
        vars(sep.month, mapOf("HN" to "173.21", "HFER" to "7.87", "HNUIT" to "54.89", "HS25" to "22.03", "HS50" to "12.16"), mapOf("PRIME_PROD" to "113.000"),
            "16.64", null, "561.751".takeIf { withTaxOverride }, "13.261".takeIf { withTaxOverride }),
        vars(oct.month, mapOf("HN" to "173.33", "HNUIT" to "86.57", "HS25" to "15.87", "HS50" to "7.74"), mapOf("PRIME_PROD" to "111.000"),
            "18.47", null, "558.657".takeIf { withTaxOverride }, "12.987".takeIf { withTaxOverride }),
    )

    /** Données de l'entreprise et du salarié : toutes masquées. */
    private fun setup(withTaxOverride: Boolean): Fixture {
        val f = Fixture()
        f.hr.saveSettings(f.admin, f.hr.settings().copy(company = CompanyProfile("SOCIETE DE REFERENCE (MASQUEE)", "", "0000000/X/X/000", "XXXXXXXX",
            "Adresse masquée", "Ville masquée", activity = "Activité industrielle (à confirmer)")))
        f.hr.saveGrid(f.admin, SalaryGrid(
            categories = listOf(Category("c-m", "M3", "Catégorie M3 (libellé à confirmer)", 1)),
            titles = listOf(JobTitle("t-maint", "c-m", "Maintenancier")),
            qualifications = listOf(Qualification("q-m3", "c-m", "M3", "M3", 1)),
            echelons = listOf(Echelon("ech-01", "q-m3", 1, label = "0/1"), Echelon("ech-02", "q-m3", 2, label = "0/2")),
            versions = listOf(GridVersion("gv-ref", "Taux observés sur les bulletins 2026", LocalDate.of(2026, 1, 1), null, WorkRegime.H40,
                listOf(EchelonValue("ech-01", hourlyRate = b("11.538")), EchelonValue("ech-02", hourlyRate = b("11.538"))),
                "Bulletins de référence 08-10/2026 (taux horaire inchangé au passage 0/1 → 0/2)", GridStatus.BROUILLON)),
        ), "grille de référence")
        f.hr.saveEmployee(f.rh, Employee("e-ref", "00000", "SALARIE", "REFERENCE", cin = "XXXXXXXX", hireDate = LocalDate.of(2015, 1, 1), regime = WorkRegime.H40,
            headOfFamily = true, dependentChildren = 3, cnssNumber = "XXXXXXXXXX", rib = "XXXXXXXXXXXXXXXXXXXX", address = "", qualificationLabel = "MAINTENANCIER",
            statusLabel = "Titulaire", maritalStatus = MaritalStatus.MARIE, service = "MAINTENANCE", group = "GROUPE (masqué)", paymentMode = "Virement"))
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e-ref", from = LocalDate.of(2015, 1, 1), type = CareerEventType.EMBAUCHE, categoryId = "c-m",
            titleId = "t-maint", qualificationId = "q-m3", echelonId = "ech-01"))
        f.hr.recordCareerEvent(f.admin, Assignment(employeeId = "e-ref", from = LocalDate.of(2026, 10, 1), type = CareerEventType.AVANCEMENT_ECHELON, categoryId = "c-m",
            titleId = "t-maint", qualificationId = "q-m3", echelonId = "ech-02"))
        // Retenues « Ret Tunisie Télecom » (code 02) : deux prêts dont le solde baisse de 57,500 par mois.
        f.hr.saveLoan(f.admin, Loan(employeeId = "e-ref", label = "Ret Tunisie Télecom", grantDate = LocalDate.of(2026, 7, 20), principal = b("379.500"),
            firstMonth = YearMonth.of(2026, 8), installmentsCount = 11, printCode = "02"), approve = true)
        f.hr.saveLoan(f.admin, Loan(employeeId = "e-ref", label = "Ret Tunisie Télecom", grantDate = LocalDate.of(2026, 7, 20), principal = b("253.000"),
            firstMonth = YearMonth.of(2026, 8), installmentsCount = 11, printCode = "02"), approve = true)
        f.hr.savePayrollProfile(f.admin, ObservedProfile.profile(), "Profil reconstitué des bulletins de référence")
        monthVars(withTaxOverride).forEach { f.hr.saveVariables(f.paie, it) }
        refs.forEach { f.hr.saveReference(f.paie, it) }
        return f
    }

    private fun run(withTaxOverride: Boolean): Pair<List<ConformityReport>, List<Payslip>> {
        val f = setup(withTaxOverride)
        val emp = f.hr.employee("e-ref")!!
        val slips = refs.map { ref -> f.hr.payroll.saveDraft(f.paie, f.hr.simulate(f.paie, emp, ref.month)) }
        val reports = refs.map { f.hr.conformity(f.paie, it.id) }
        val out = File("build/test-output").apply { mkdirs() }
        if (withTaxOverride) slips.forEachIndexed { i, p -> File(out, "bulletin_industriel_${i + 1}.pdf").writeBytes(IndustrialPayslip.pdf(p, emp, f.hr.settings().company)) }
        return reports to slips
    }

    @Test
    fun `toutes les rubriques jusqu'au salaire imposable sont identiques au millime`() {
        val (reports, _) = run(false)
        reports.forEach { rep ->
            val bad = rep.rows.filter { it.status != RowStatus.IDENTIQUE && it.code !in setOf("IRPP", "CSS", "NET", "NET_A_PAYER") }
            assertTrue(bad.isEmpty(), "${rep.title} : ${bad.joinToString { "${it.code} ${it.refAmount} vs ${it.genAmount} (${it.explanation})" }}")
            // Les écarts restants sont expliqués
            rep.differences.forEach { assertTrue(it.explanation.isNotBlank()) }
            assertTrue(rep.differences.filter { it.code == "IRPP" }.all { it.explanation.contains("formule annuelle") })
        }
        val out = File("build/test-output").apply { mkdirs() }
        val intro = "Calcul 100 % automatique : profil de rubriques reconstitué, IRPP par la méthode annuelle cumulée (non confirmée) sans les cumuls janvier–juillet."
        File(out, "conformite_calcul_automatique.md").writeText(ConformityChecker.markdown(reports, intro))
        File(out, "conformite_calcul_automatique.pdf").writeBytes(ConformityChecker.pdf(reports, intro))
        File(out, "conformite_calcul_automatique.xlsx").writeBytes(ConformityChecker.xlsx(reports))
    }

    @Test
    fun `avec reprise de l'IRPP et de la CSS les trois fiches sont identiques jusqu'au net a payer`() {
        val (reports, slips) = run(true)
        reports.forEach { rep ->
            assertTrue(rep.conform, "${rep.title} : ${rep.differences.joinToString { "${it.code} ${it.refAmount} vs ${it.genAmount}" }}")
        }
        assertEquals(listOf("2067.819", "2240.984", "2177.518"), slips.map { it.netToPay.toPlainString() })
        assertEquals(listOf("575.000", "517.500", "460.000"), slips.map { it.header!!.loanBalance!!.setScale(3).toPlainString() })
        assertEquals(listOf("0/1", "0/1", "0/2"), slips.map { it.header!!.echelon })
        assertEquals("11.538", slips[0].header!!.hourlyRate!!.toPlainString())
        assertEquals("Marié 3 Enf. 0 Etu. 0 Infir Total 3 Chef.Fam.", slips[0].header!!.familyLine)
        val out = File("build/test-output").apply { mkdirs() }
        val intro = "IRPP et CSS repris des originaux (méthode de l'entreprise à confirmer) : toutes les autres rubriques sont calculées."
        File(out, "conformite_avec_reprise_irpp.md").writeText(ConformityChecker.markdown(reports, intro))
        File(out, "conformite_avec_reprise_irpp.pdf").writeBytes(ConformityChecker.pdf(reports, intro))
        File(out, "conformite_avec_reprise_irpp.xlsx").writeBytes(ConformityChecker.xlsx(reports))
    }

    @Test
    fun `heures de conges et de feries deduites des jours et de 173,33 sur 22 jours`() {
        val f = Fixture()
        val e = Employee("x", "1", "A", "B", hireDate = LocalDate.of(2020, 1, 1), regime = WorkRegime.H40)
        val p = ProfileEngine(f.hr.rules).compute(PayrollInput(e, YearMonth.of(2026, 8), null, "", profile = ObservedProfile.profile(),
            hourlyRate = b("11.538"), paidLeaveDays = b("5"), paidHolidayDays = 1), ResolveMode.SIMULATION, emptyMap(), "test")
        assertEquals("39.35", p.line("HCONG")!!.quantity!!.toPlainString())
        assertEquals("454.020", p.line("HCONG")!!.amount.toPlainString())
        // Fériés chômés : compris dans les heures normales, pas de ligne HFER sans heures travaillées un jour férié
        assertEquals(null, p.line("HFER"))
    }
}
