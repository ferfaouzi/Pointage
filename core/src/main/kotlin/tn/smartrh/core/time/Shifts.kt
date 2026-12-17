package tn.smartrh.core.time

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.Team
import tn.smartrh.core.util.BusinessException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Définition d'un poste (horaire). Les horaires sont paramétrables. */
@Serializable
data class ShiftDef(
    val code: String,
    val label: String,
    @Contextual val start: LocalTime,
    @Contextual val end: LocalTime,
    /** Pause non rémunérée en minutes, déduite du temps de présence. */
    val unpaidBreakMinutes: Int = 0,
    val colorHex: String = "#607D8B",
) {
    val crossesMidnight: Boolean get() = !end.isAfter(start)
    fun startAt(date: LocalDate): LocalDateTime = date.atTime(start)
    fun endAt(date: LocalDate): LocalDateTime = if (crossesMidnight) date.plusDays(1).atTime(end) else date.atTime(end)
    val presenceMinutes: Long get() = Duration.between(startAt(LocalDate.of(2000, 1, 3)), endAt(LocalDate.of(2000, 1, 3))).toMinutes()
    val paidMinutes: Long get() = presenceMinutes - unpaidBreakMinutes
}

object DefaultShifts {
    const val MATIN = "MATIN"
    const val APRES_MIDI = "APRES_MIDI"
    const val NUIT = "NUIT"
    const val CENTRAL = "CENTRAL"
    const val REPOS = "REPOS"

    /**
     * Les quatre horaires. Le poste central 08:00–16:30 est demandé explicitement ; les trois postes
     * en rotation sont proposés en 06–14 / 14–22 / 22–06 et doivent être ajustés dans les paramètres
     * s'ils diffèrent dans l'entreprise. La pause du poste central (30 min) est paramétrable.
     */
    val all = listOf(
        ShiftDef(MATIN, "Poste 1 — Matin", LocalTime.of(6, 0), LocalTime.of(14, 0), 0, "#F9A825"),
        ShiftDef(APRES_MIDI, "Poste 2 — Après-midi", LocalTime.of(14, 0), LocalTime.of(22, 0), 0, "#EF6C00"),
        ShiftDef(NUIT, "Poste 3 — Nuit", LocalTime.of(22, 0), LocalTime.of(6, 0), 0, "#283593"),
        ShiftDef(CENTRAL, "Poste central", LocalTime.of(8, 0), LocalTime.of(16, 30), 30, "#2E7D32"),
    )
}

@Serializable
data class RotationConfig(
    /** Ordre du cycle de rotation. */
    val cycle: List<String> = listOf(DefaultShifts.MATIN, DefaultShifts.APRES_MIDI, DefaultShifts.NUIT),
    /** Durée d'un poste avant changement (jours). 7 = rotation hebdomadaire. */
    val daysPerStep: Int = 7,
    /** Date de référence (lundi) où l'équipe de décalage 0 commence le premier poste du cycle. */
    @Contextual val anchor: LocalDate = LocalDate.of(2026, 1, 5),
    val restDays: Set<DayOfWeek> = setOf(DayOfWeek.SUNDAY),
)

@Serializable
data class PlanningEntry(
    @Contextual val date: LocalDate,
    val teamId: String,
    val shiftCode: String,
    /** Saisie manuelle qui remplace la rotation automatique. */
    val manual: Boolean = false,
    val employeeId: String? = null,
    val note: String = "",
)

class PlanningService(private val shifts: List<ShiftDef>, private val rotation: RotationConfig) {

    fun shift(code: String): ShiftDef? = shifts.firstOrNull { it.code == code }

    /** Poste automatique d'une équipe à une date. */
    fun autoShift(team: Team, date: LocalDate): String {
        if (date.dayOfWeek in rotation.restDays) return DefaultShifts.REPOS
        if (!team.rotating) return team.fixedShiftCode ?: DefaultShifts.CENTRAL
        if (rotation.cycle.isEmpty() || rotation.daysPerStep <= 0) throw BusinessException("Cycle de rotation invalide")
        val days = ChronoUnit.DAYS.between(rotation.anchor, date)
        val step = Math.floorDiv(days, rotation.daysPerStep.toLong()).toInt()
        val idx = Math.floorMod(step + team.rotationOffset, rotation.cycle.size)
        return rotation.cycle[idx]
    }

    /** Planning mensuel : rotation automatique, puis remplacements manuels (par équipe ou par employé). */
    fun monthPlanning(month: YearMonth, teams: List<Team>, overrides: List<PlanningEntry> = emptyList()): List<PlanningEntry> {
        val out = mutableListOf<PlanningEntry>()
        var d = month.atDay(1)
        while (!d.isAfter(month.atEndOfMonth())) {
            for (t in teams) {
                val o = overrides.firstOrNull { it.date == d && it.teamId == t.id && it.employeeId == null }
                out += o ?: PlanningEntry(d, t.id, autoShift(t, d))
            }
            d = d.plusDays(1)
        }
        return out
    }

    /** Poste prévu pour un employé à une date (remplacement individuel prioritaire). */
    fun plannedShiftFor(employeeId: String, team: Team?, date: LocalDate, overrides: List<PlanningEntry>): String? {
        overrides.firstOrNull { it.employeeId == employeeId && it.date == date }?.let { return it.shiftCode }
        if (team == null) return null
        overrides.firstOrNull { it.employeeId == null && it.teamId == team.id && it.date == date }?.let { return it.shiftCode }
        return autoShift(team, date)
    }

    /** Vérifie un planning : repos minimal entre deux postes (ex. passage Nuit → Matin). */
    fun restViolations(sequence: List<Pair<LocalDate, String>>, minRestHours: Long): List<String> {
        val list = sequence.filter { it.second != DefaultShifts.REPOS }.sortedBy { it.first }
        val out = mutableListOf<String>()
        for (i in 1 until list.size) {
            val a = shift(list[i - 1].second) ?: continue
            val b = shift(list[i].second) ?: continue
            val rest = Duration.between(a.endAt(list[i - 1].first), b.startAt(list[i].first)).toHours()
            if (rest < minRestHours) out += "Repos de ${rest} h seulement entre ${a.label} du ${list[i - 1].first} et ${b.label} du ${list[i].first}"
        }
        return out
    }

    companion object {
        fun mondayOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}
