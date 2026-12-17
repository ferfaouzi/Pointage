package tn.smartrh.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.smartrh.core.payroll.Payslip
import tn.smartrh.core.util.SmartJson

/** Les bulletins enregistrés avec la version 2027.1 restent lisibles et leur empreinte d'intégrité reste valide. */
class MigrationTest {
    @Test
    fun `un bulletin valide de la version precedente garde son empreinte`() {
        val json = javaClass.getResource("/bulletin_version_2027_1.json")!!.readText()
        val p = SmartJson.decodeFromString(Payslip.serializer(), json)
        assertTrue(p.hash.isNotBlank())
        assertEquals(p.hash, p.computeHash())
        assertTrue(p.integrityOk())
        assertEquals("STANDARD", p.engine)
        // Une modification est toujours détectée
        assertTrue(!p.copy(netToPay = p.netToPay.add(java.math.BigDecimal.ONE)).integrityOk())
    }
}
