package tn.smartrh.core

import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.time.AnomalyType
import tn.smartrh.core.time.DefaultShifts
import tn.smartrh.core.time.HoursCalculator
import tn.smartrh.core.time.NightWindow
import tn.smartrh.core.time.Punch
import tn.smartrh.core.time.PunchType
import tn.smartrh.core.time.TimeEngine
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimeTest {
    private val night = NightWindow.parse("22:00-05:00")
    private val engine = TimeEngine(DefaultShifts.all, night)
    private val now = LocalDateTime.of(2026, 12, 31, 23, 0)
    private fun p(at: String, t: PunchType) = Punch(employeeId = "e", at = LocalDateTime.parse(at), type = t)
    private fun run(plan: String?, vararg ps: Punch) = engine.buildSessions("e", ps.toList(), { plan }, now)

    @Test fun `poste matin 06-14`() {
        val r = run(DefaultShifts.MATIN, p("2026-12-07T05:58", PunchType.ENTREE), p("2026-12-07T14:02", PunchType.SORTIE))
        val s = r.sessions.single()
        assertEquals(DefaultShifts.MATIN, s.actualShift); assertEquals(484, s.workedMinutes); assertEquals(0, s.nightMinutes); assertEquals(0, s.lateMinutes)
    }

    @Test fun `poste apres-midi 14-22 sans heure de nuit`() {
        val s = run(DefaultShifts.APRES_MIDI, p("2026-12-07T14:00", PunchType.ENTREE), p("2026-12-07T22:00", PunchType.SORTIE)).sessions.single()
        assertEquals(480, s.workedMinutes); assertEquals(0, s.nightMinutes)
    }

    @Test fun `poste nuit 22-06 - passage de minuit rattache au jour de debut`() {
        val s = run(DefaultShifts.NUIT, p("2026-12-07T22:00", PunchType.ENTREE), p("2026-12-08T06:00", PunchType.SORTIE)).sessions.single()
        assertEquals(LocalDate.of(2026, 12, 7), s.shiftDate)
        assertEquals(480, s.workedMinutes); assertEquals(420, s.nightMinutes) // 22h-05h
    }

    @Test fun `poste nuit - entree en retard apres minuit reste rattachee a la veille`() {
        val r = engine.buildSessions("e", listOf(p("2026-12-08T00:10", PunchType.ENTREE), p("2026-12-08T06:00", PunchType.SORTIE)),
            { d -> if (d == LocalDate.of(2026, 12, 7)) DefaultShifts.NUIT else DefaultShifts.REPOS }, now)
        val s = r.sessions.single()
        assertEquals(LocalDate.of(2026, 12, 7), s.shiftDate); assertEquals(130, s.lateMinutes)
        assertTrue(r.anomalies.any { it.type == AnomalyType.RETARD })
    }

    @Test fun `poste central 08h00-16h30 - pause de 30 min deduite`() {
        val s = run(DefaultShifts.CENTRAL, p("2026-12-07T08:00", PunchType.ENTREE), p("2026-12-07T16:30", PunchType.SORTIE)).sessions.single()
        assertEquals(DefaultShifts.CENTRAL, s.actualShift); assertEquals(510, s.presenceMinutes); assertEquals(480, s.workedMinutes)
    }

    @Test fun `pause pointee plus longue que la pause prevue`() {
        val s = run(DefaultShifts.CENTRAL, p("2026-12-07T08:00", PunchType.ENTREE), p("2026-12-07T12:00", PunchType.DEBUT_PAUSE),
            p("2026-12-07T12:45", PunchType.FIN_PAUSE), p("2026-12-07T16:30", PunchType.SORTIE)).sessions.single()
        assertEquals(45, s.breakMinutes); assertEquals(465, s.workedMinutes)
    }

    @Test fun `pause pendant la nuit exclue des heures de nuit`() {
        val s = run(DefaultShifts.NUIT, p("2026-12-07T22:00", PunchType.ENTREE), p("2026-12-08T01:00", PunchType.DEBUT_PAUSE),
            p("2026-12-08T01:30", PunchType.FIN_PAUSE), p("2026-12-08T06:00", PunchType.SORTIE)).sessions.single()
        assertEquals(450, s.workedMinutes); assertEquals(390, s.nightMinutes)
    }

    @Test fun `double pointage ignore et signale`() {
        val r = run(DefaultShifts.MATIN, p("2026-12-07T06:00", PunchType.ENTREE), p("2026-12-07T06:01", PunchType.ENTREE), p("2026-12-07T14:00", PunchType.SORTIE))
        assertEquals(1, r.sessions.size); assertEquals(480, r.sessions[0].workedMinutes)
        assertTrue(r.anomalies.any { it.type == AnomalyType.DOUBLE_POINTAGE })
    }

    @Test fun `oubli de sortie - alerte apres la fin prevue`() {
        val r = engine.buildSessions("e", listOf(p("2026-12-07T06:00", PunchType.ENTREE)), { DefaultShifts.MATIN }, LocalDateTime.of(2026, 12, 7, 16, 30))
        assertTrue(r.anomalies.any { it.type == AnomalyType.OUBLI_SORTIE }); assertTrue(r.sessions.isEmpty())
        val enCours = engine.buildSessions("e", listOf(p("2026-12-07T06:00", PunchType.ENTREE)), { DefaultShifts.MATIN }, LocalDateTime.of(2026, 12, 7, 12, 0))
        assertTrue(enCours.anomalies.none { it.type == AnomalyType.OUBLI_SORTIE }); assertEquals(DefaultShifts.MATIN, enCours.openSession!!.actualShift)
    }

    @Test fun `deux entrees successives - oubli de sortie`() {
        val r = run(DefaultShifts.MATIN, p("2026-12-07T06:00", PunchType.ENTREE), p("2026-12-08T06:00", PunchType.ENTREE), p("2026-12-08T14:00", PunchType.SORTIE))
        assertTrue(r.anomalies.any { it.type == AnomalyType.OUBLI_SORTIE }); assertEquals(1, r.sessions.size)
    }

    @Test fun `sortie sans entree`() {
        assertTrue(run(DefaultShifts.MATIN, p("2026-12-07T14:00", PunchType.SORTIE)).anomalies.any { it.type == AnomalyType.SORTIE_SANS_ENTREE })
    }

    @Test fun `changement de poste detecte`() {
        val r = run(DefaultShifts.MATIN, p("2026-12-07T14:00", PunchType.ENTREE), p("2026-12-07T22:00", PunchType.SORTIE))
        assertEquals(DefaultShifts.APRES_MIDI, r.sessions.single().actualShift)
        assertTrue(r.anomalies.any { it.type == AnomalyType.CHANGEMENT_POSTE })
    }

    @Test fun `plage de nuit absente - pas d heures de nuit inventees`() {
        val s = TimeEngine(DefaultShifts.all, null).buildSessions("e", listOf(p("2026-12-07T22:00", PunchType.ENTREE), p("2026-12-08T06:00", PunchType.SORTIE)), { DefaultShifts.NUIT }, now).sessions.single()
        assertEquals(0, s.nightMinutes)
        assertNull(NightWindow.parse(""))
    }

    @Test fun `heures sup hebdomadaires regime 48h`() {
        // Lundi 7 → samedi 12 décembre 2026 : 6 × 9 h = 54 h → 6 h sup le samedi
        val ps = (7..12).flatMap { d -> listOf(p("2026-12-%02dT06:00".format(d), PunchType.ENTREE), p("2026-12-%02dT15:00".format(d), PunchType.SORTIE)) }
        val r = run(DefaultShifts.MATIN, *ps.toTypedArray())
        val h = HoursCalculator.summarize("e", YearMonth.of(2026, 12), WorkRegime.H48, r.sessions, { false }, { it.dayOfWeek.value == 7 })
        assertEquals(54 * 60L, h.totalWorkedMinutes); assertEquals(360, h.overtimeDayMinutes); assertEquals(48 * 60L, h.normalMinutes)
    }

    @Test fun `heures sup regime 40h et dimanche travaille isole`() {
        val ps = (7..13).flatMap { d -> listOf(p("2026-12-%02dT06:00".format(d), PunchType.ENTREE), p("2026-12-%02dT14:00".format(d), PunchType.SORTIE)) }
        val r = run(DefaultShifts.MATIN, *ps.toTypedArray())
        val h = HoursCalculator.summarize("e", YearMonth.of(2026, 12), WorkRegime.H40, r.sessions, { false }, { it.dayOfWeek.value == 7 })
        assertEquals(480, h.overtimeDayMinutes); assertEquals(480, h.restDayMinutes); assertEquals(7, h.workedDays)
    }

    @Test fun `jour ferie travaille isole`() {
        val r = run(DefaultShifts.MATIN, p("2026-12-17T06:00", PunchType.ENTREE), p("2026-12-17T14:00", PunchType.SORTIE))
        val h = HoursCalculator.summarize("e", YearMonth.of(2026, 12), WorkRegime.H48, r.sessions, { it == LocalDate.of(2026, 12, 17) }, { false })
        assertEquals(480, h.holidayMinutes); assertEquals(0, h.normalMinutes)
    }

    @Test fun `heures sup de nuit ventilees`() {
        // 6 nuits de 9 h (21h-06h) : 54 h dont 6 h sup le dernier jour, part de nuit 7/9
        val ps = (7..12).flatMap { d -> listOf(p("2026-12-%02dT21:00".format(d), PunchType.ENTREE), p("2026-12-%02dT06:00".format(d + 1), PunchType.SORTIE)) }
        val r = run(DefaultShifts.NUIT, *ps.toTypedArray())
        val h = HoursCalculator.summarize("e", YearMonth.of(2026, 12), WorkRegime.H48, r.sessions, { false }, { false })
        assertEquals(360, h.overtimeMinutes); assertEquals(280, h.overtimeNightMinutes); assertEquals(80, h.overtimeDayMinutes)
        assertEquals(6 * 420L - 280, h.nightNormalMinutes)
    }

    @Test fun `semaine a cheval sur deux mois - HS comptees dans le bon mois`() {
        // Lundi 28/12/2026 → samedi 02/01/2027, 6 × 9 h ; HS au 6e jour (janvier)
        val days = listOf("2026-12-28", "2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01", "2027-01-02")
        val ps = days.flatMap { listOf(p("${it}T06:00", PunchType.ENTREE), p("${it}T15:00", PunchType.SORTIE)) }
        val r = engine.buildSessions("e", ps, { DefaultShifts.MATIN }, LocalDateTime.of(2027, 1, 10, 0, 0))
        val dec = HoursCalculator.summarize("e", YearMonth.of(2026, 12), WorkRegime.H48, r.sessions, { false }, { false })
        val jan = HoursCalculator.summarize("e", YearMonth.of(2027, 1), WorkRegime.H48, r.sessions, { false }, { false })
        assertEquals(0, dec.overtimeMinutes); assertEquals(360, jan.overtimeMinutes); assertEquals(4, dec.workedDays)
    }
}
