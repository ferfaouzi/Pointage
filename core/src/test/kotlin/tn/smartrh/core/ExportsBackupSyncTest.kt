package tn.smartrh.core

import tn.smartrh.core.backup.BackupService
import tn.smartrh.core.docs.DocType
import tn.smartrh.core.docs.DocumentClassifier
import tn.smartrh.core.docs.DocumentGenerator
import tn.smartrh.core.leave.LeaveRequest
import tn.smartrh.core.leave.LeaveStatus
import tn.smartrh.core.leave.LeaveType
import tn.smartrh.core.finance.Advance
import tn.smartrh.core.finance.Loan
import tn.smartrh.core.security.AuditEntry
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.store.Cols
import tn.smartrh.core.store.DeviceSettings
import tn.smartrh.core.store.InMemoryDocStore
import tn.smartrh.core.sync.PushRequest
import tn.smartrh.core.sync.SyncClientCore
import tn.smartrh.core.sync.SyncServerCore
import tn.smartrh.core.time.Punch
import tn.smartrh.core.time.PunchType
import tn.smartrh.core.util.BusinessException
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ExportsBackupSyncTest {
    private val out = File("build/test-output").apply { mkdirs() }
    private val nov = YearMonth.of(2026, 11)

    private fun closedFixture(): Fixture {
        val f = Fixture(); f.setupCompany(); f.validateAllRules()
        f.employee("e1", "001", "t-central", echelon = "e-am1-1", head = true, children = 3)
        f.employee("e2", "002", "t-a", echelon = "e-os1-2")
        f.hr.saveAdvance(f.paie, Advance(employeeId = "e1", date = LocalDate.of(2026, 11, 10), amount = BigDecimal("100"), deductionMonth = nov), approve = true)
        f.hr.saveLoan(f.paie, Loan(employeeId = "e2", grantDate = LocalDate.of(2026, 10, 1), principal = BigDecimal("1000"), firstMonth = nov, installmentsCount = 3), approve = true)
        var d = nov.atDay(1)
        while (!d.isAfter(nov.atEndOfMonth())) {
            if (d.dayOfWeek.value != 7) for ((e, h) in listOf("e1" to 8, "e2" to 6)) {
                f.store.put(Cols.PUNCHES, Punch(employeeId = e, at = d.atTime(h, 0), type = PunchType.ENTREE), "t", "D")
                f.store.put(Cols.PUNCHES, Punch(employeeId = e, at = d.atTime(h, 0).plusMinutes(if (e == "e1") 510 else 480), type = PunchType.SORTIE), "t", "D")
            }
            d = d.plusDays(1)
        }
        f.hr.validatePayslip(f.paie, f.hr.employee("e1")!!, nov)
        f.hr.validatePayslip(f.paie, f.hr.employee("e2")!!, nov)
        f.hr.closePeriod(f.paie, nov)
        return f
    }

    private fun parseXml(bytes: ByteArray) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun checkXlsx(bytes: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry }.forEach { entries[it.name] = z.readBytes() } }
        assertTrue("[Content_Types].xml" in entries && "xl/workbook.xml" in entries && "xl/styles.xml" in entries)
        entries.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.values.forEach { parseXml(it) } // XML bien formé
        return entries
    }

    private fun checkPdf(bytes: ByteArray, minPages: Int = 1) {
        val s = String(bytes, Charsets.ISO_8859_1)
        assertTrue(s.startsWith("%PDF-1.4")); assertTrue(s.trimEnd().endsWith("%%EOF"))
        val xref = s.substring(s.lastIndexOf("startxref") + 10).trim().lines().first().toInt()
        assertTrue(s.substring(xref).startsWith("xref"))
        assertTrue(Regex("/Type /Page ").findAll(s).count() >= minPages)
    }

    @Test fun `bulletins PDF, attestations, etats Excel, livre de paie, export comptable`() {
        val f = closedFixture()
        val slips = f.hr.payslips(nov)
        assertEquals(2, slips.size)
        val e1 = f.hr.employee("e1")!!
        val pdf = f.hr.payslipPdf(f.paie, slips.first { it.employeeId == "e1" }); checkPdf(pdf); File(out, "bulletin_e1.pdf").writeBytes(pdf)
        assertTrue(String(pdf, Charsets.ISO_8859_1).contains("NET À PAYER"))
        val at = f.hr.attestationTravail(f.rh, e1); checkPdf(at); File(out, "attestation_travail.pdf").writeBytes(at)
        val asal = f.hr.attestationSalaire(f.paie, e1); checkPdf(asal); File(out, "attestation_salaire.pdf").writeBytes(asal)
        val cp = f.hr.certificatPresence(f.rh, e1, nov.atDay(1), nov.atEndOfMonth()); checkPdf(cp); File(out, "certificat_presence.pdf").writeBytes(cp)
        assertTrue(String(cp, Charsets.ISO_8859_1).contains("pendant 25 jour"))
        val etatPdf = f.hr.etatMensuelPdf(f.paie, nov); checkPdf(etatPdf); File(out, "etat_mensuel.pdf").writeBytes(etatPdf)
        val etat = f.hr.etatMensuelXlsx(f.paie, nov); val ent = checkXlsx(etat); File(out, "etat_mensuel.xlsx").writeBytes(etat)
        assertTrue(String(ent["xl/worksheets/sheet1.xml"]!!).contains(slips.first().netToPay.toPlainString()))
        val livre = f.hr.livreDePaie(f.paie, 2026); checkXlsx(livre); File(out, "livre_de_paie_2026.xlsx").writeBytes(livre)
        val xc = f.hr.exportComptableXlsx(f.paie, nov); checkXlsx(xc); File(out, "export_comptable.xlsx").writeBytes(xc)
        File(out, "export_comptable.csv").writeBytes(f.hr.exportComptableCsv(f.paie, nov))
        // Écriture équilibrée
        val lines = DocumentGenerator.accountingEntries(nov, slips, f.hr.settings().accounting)
        assertEquals(lines.sumOf { it.debit }, lines.sumOf { it.credit })
        // Avance et prêt retenus
        assertEquals(BigDecimal("100.000"), slips.first { it.employeeId == "e1" }.otherDeductions)
        assertEquals(BigDecimal("333.333"), slips.first { it.employeeId == "e2" }.otherDeductions)
        assertTrue(f.hr.loans().first().schedule.first { it.month == nov }.paid)
        assertEquals(BigDecimal("666.667"), f.hr.loans().first().remaining)
    }

    @Test fun `sauvegarde chiffree - restauration, mauvais mot de passe, alteration`() {
        val f = closedFixture()
        f.store.put(Cols.DEVICE, DeviceSettings(deviceId = "DEVICE-TEST", biometricUnlockUserIds = setOf("u-paie")), "t", "D")
        val bak = f.hr.backup(f.admin, "MotDePasse!2027")
        val n = f.store.allDocs().size
        File(out, "sauvegarde.srhb").writeBytes(bak)
        assertEquals(n - 1, BackupService.readManifest(bak).documents) // paramètres de l'appareil exclus
        assertTrue(!String(bak, Charsets.ISO_8859_1).contains("NOM001")) // contenu chiffré
        assertFailsWith<BusinessException> { BackupService.decrypt(bak, "mauvais-mdp") }
        val bad = bak.copyOf().also { it[it.size - 20] = (it[it.size - 20] + 1).toByte() }
        assertFailsWith<BusinessException> { BackupService.decrypt(bad, "MotDePasse!2027") }
        // Restauration dans une base vierge
        val store2 = InMemoryDocStore()
        val hr2 = tn.smartrh.core.app.HrService(store2, "DEVICE-2") { f.now }
        assertEquals(n - 1, BackupService.restore(store2, bak, "MotDePasse!2027"))
        assertEquals(f.hr.payslips(nov).map { it.hash }, hr2.payslips(nov).map { it.hash })
        assertTrue(hr2.payroll.isClosed(nov) && hr2.payroll.verifyClosed(nov).isEmpty())
        assertTrue(hr2.audit.verify().isEmpty())
        assertEquals("u-paie", hr2.login("paie", "paiepass1")!!.id)
    }

    @Test fun `journal d audit infalsifiable`() {
        val f = Fixture()
        f.hr.saveEmployee(f.rh, tn.smartrh.core.employee.Employee("x", "009", "A", "B", hireDate = LocalDate.of(2020, 1, 1)))
        assertTrue(f.hr.audit.verify().isEmpty())
        val e = f.store.list(Cols.AUDIT).first { it.action == "EMPLOYE_CREATION" }
        val forged = e.copy(details = "falsifié")
        f.store.upsertRaw(f.store.rawGet("audit", Cols.AUDIT.idOf(e))!!.copy(json = Cols.AUDIT.encode(forged)))
        assertTrue(f.hr.audit.verify().isNotEmpty())
    }

    @Test fun `mots de passe et chiffrement`() {
        val h = Crypto.hashPassword("123456", 1000)
        assertTrue(Crypto.verifyPassword("123456", h)); assertTrue(!Crypto.verifyPassword("123457", h)); assertTrue(!h.contains("123456"))
        val k = Crypto.randomBytes(32)
        assertEquals("donnée sensible", Crypto.decryptString(k, Crypto.encryptString(k, "donnée sensible")))
    }

    @Test fun `synchronisation - biometrie jamais envoyee, periode cloturee protegee, conflits`() {
        val f = closedFixture()
        f.store.put(Cols.DEVICE, DeviceSettings(deviceId = "DEVICE-TEST", biometricUnlockUserIds = setOf("u-paie")), "t", "DEVICE-TEST")
        f.store.write("device_biometric", "x", "{\"template\":\"interdit\"}", "t", "DEVICE-TEST")
        val client = SyncClientCore(f.store, "DEVICE-TEST")
        val outgoing = client.outgoing(0)
        assertTrue(outgoing.none { it.collection == "device_settings" || it.collection == "device_biometric" })
        val server = SyncServerCore(InMemoryDocStore())
        val r = server.push(PushRequest("DEVICE-TEST", outgoing))
        assertEquals(outgoing.size, r.accepted)
        // Tentative de modifier un bulletin clôturé depuis un autre appareil
        val slip = outgoing.first { it.collection == "payslips" }
        val hack = slip.copy(json = slip.json.replace("\"status\":\"CLOTURE\"", "\"status\":\"SIMULATION\""), version = slip.version + 5, deviceId = "AUTRE")
        val r2 = server.push(PushRequest("AUTRE", listOf(hack)))
        assertEquals(0, r2.accepted); assertTrue(r2.rejected.single().contains("clôturée"))
        val forced = server.push(PushRequest("AUTRE", listOf(outgoing.first { it.collection == "device_settings" || it.collection == "employees" }.copy(collection = "device_biometric"))))
        assertEquals(0, forced.accepted)
        // Un 2e appareil récupère les données, sans biométrie
        val store2 = InMemoryDocStore()
        val pulled = server.pull(0, "DEVICE-2")
        assertEquals(outgoing.size, SyncClientCore(store2, "DEVICE-2").applyIncoming(pulled.docs))
        assertTrue(store2.raw("device_biometric").isEmpty())
        // Conflit : version serveur plus récente
        val emp = outgoing.first { it.collection == "employees" }
        server.push(PushRequest("D3", listOf(emp.copy(version = emp.version + 1, json = emp.json.replace("NOM001", "NOM001-MAJ"), deviceId = "D3"))))
        val r3 = server.push(PushRequest("DEVICE-TEST", listOf(emp)))
        assertEquals(1, r3.conflicts.size)
    }

    @Test fun `conges - solde automatique, validation a deux niveaux, absences non payees`() {
        val f = Fixture(now = LocalDateTime.of(2026, 12, 1, 9, 0)); f.setupCompany(); f.validateAllRules()
        f.employee("e-chef", "100", "t-a", echelon = "e-am1-1")
        val e = f.employee("e1", "001", "t-a", hire = LocalDate.of(2020, 1, 6))
        val empUser = f.hr.saveUser(f.admin, tn.smartrh.core.security.AppUser("u-e1", "e1", "Employé", setOf(tn.smartrh.core.security.Role.EMPLOYE), employeeId = "e1"), "emppass1")
        val b = f.hr.leaveBalance(e, 2026)
        // 11 mois révolus × 1 j + 1 j par tranche de 5 ans d'ancienneté (proratisé 11/12) = 11,92 j
        assertEquals(BigDecimal("11.92"), b.acquired)
        val req = f.hr.submitLeave(empUser, LeaveRequest(employeeId = "e1", type = LeaveType.CONGE_ANNUEL, from = LocalDate.of(2026, 12, 14), to = LocalDate.of(2026, 12, 19)))
        assertFailsWith<BusinessException> { f.hr.submitLeave(empUser, LeaveRequest(employeeId = "e1", type = LeaveType.CONGE_MALADIE, from = LocalDate.of(2026, 12, 18), to = LocalDate.of(2026, 12, 20))) }
        assertFailsWith<BusinessException> { f.hr.decideLeave(empUser, req.id, true, "") }
        val l1 = f.hr.decideLeave(f.chef, req.id, true, "OK équipe")
        assertEquals(LeaveStatus.VALIDEE_RESPONSABLE, l1.status)
        val l2 = f.hr.decideLeave(f.rh, req.id, true, "OK RH")
        assertEquals(LeaveStatus.APPROUVEE, l2.status)
        // 14→19 décembre : lundi→samedi, 17/12 férié proposé → 5 jours ouvrables décomptés
        assertEquals(BigDecimal("5"), f.hr.leaveService().countDays(l2))
        assertEquals(b.remaining - BigDecimal("5"), f.hr.leaveBalance(e, 2026).remaining)
        // Absence injustifiée : retenue sur la paie
        f.store.put(Cols.LEAVES, LeaveRequest(employeeId = "e1", type = LeaveType.ABSENCE_INJUSTIFIEE, from = LocalDate.of(2026, 12, 2), to = LocalDate.of(2026, 12, 3)), "t", "D")
        assertEquals(BigDecimal("2"), f.hr.leaveService().unpaidDaysInMonth("e1", YearMonth.of(2026, 12), f.hr.leaves()))
        val p = f.hr.simulate(f.paie, e, YearMonth.of(2026, 12))
        assertEquals(BigDecimal("-46.154"), p.line("ABSENCE")!!.amount) // 2 × 600 / 26
    }

    @Test fun `classement automatique des documents scannes`() {
        assertEquals(DocType.CONTRAT, DocumentClassifier.classify("CONTRAT DE TRAVAIL À DURÉE INDÉTERMINÉE entre l'employeur et le salarié").type)
        assertEquals(DocType.CIN, DocumentClassifier.classify("الجمهورية التونسية بطاقة التعريف الوطنية").type)
        assertEquals(DocType.CERTIFICAT_MEDICAL, DocumentClassifier.classify("Certificat médical : arrêt de travail de 3 jours. Docteur X").type)
        assertEquals(DocType.AVERTISSEMENT, DocumentClassifier.classify("Objet : avertissement pour retards répétés").type)
        assertEquals(DocType.PROMOTION, DocumentClassifier.classify("Décision de promotion : avancement à l'échelon 3").type)
        assertEquals(DocType.AUTRE, DocumentClassifier.classify("texte illisible").type)
        val f = Fixture(); f.setupCompany(); f.employee("e1", "001", "t-a")
        val d = f.hr.addDocument(f.rh, "e1", "scan.jpg", "image/jpeg", byteArrayOf(1, 2, 3), "Bulletin de paie novembre net à payer")
        assertEquals(DocType.BULLETIN, d.type); assertTrue(d.autoClassified)
    }
}
