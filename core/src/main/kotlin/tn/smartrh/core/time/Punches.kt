package tn.smartrh.core.time

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

@Serializable
enum class PunchType(val label: String) { ENTREE("Entrée"), SORTIE("Sortie"), DEBUT_PAUSE("Début de pause"), FIN_PAUSE("Fin de pause") }

@Serializable
enum class PunchSource(val label: String) { INDIVIDUEL("Individuel"), COLLECTIF("Collectif"), CORRECTION("Correction validée"), IMPORT("Import") }

@Serializable
data class Punch(
    val id: String = Ids.new(),
    val employeeId: String,
    @Contextual val at: LocalDateTime,
    val type: PunchType,
    val source: PunchSource = PunchSource.INDIVIDUEL,
    val deviceId: String = "",
    val recordedBy: String = "",
    val batchId: String? = null,
    /** Authentification utilisée (PIN, biométrie de l'appareil, badge…) — jamais la donnée biométrique. */
    val authMethod: String = "",
    val voided: Boolean = false,
    val voidReason: String = "",
    val correctionId: String? = null,
)

@Serializable
enum class Severity { INFO, ALERTE, BLOQUANT }

@Serializable
enum class AnomalyType(val label: String, val severity: Severity) {
    OUBLI_SORTIE("Oubli de pointage de sortie", Severity.BLOQUANT),
    SORTIE_SANS_ENTREE("Sortie sans entrée", Severity.BLOQUANT),
    DOUBLE_POINTAGE("Double pointage", Severity.ALERTE),
    PAUSE_INCOHERENTE("Pause incohérente", Severity.ALERTE),
    PAUSE_NON_TERMINEE("Pause non terminée", Severity.ALERTE),
    RETARD("Retard", Severity.INFO),
    DEPART_ANTICIPE("Départ anticipé", Severity.INFO),
    HORS_PLANNING("Pointage hors planning", Severity.ALERTE),
    CHANGEMENT_POSTE("Changement de poste", Severity.INFO),
    TRAVAIL_JOUR_REPOS("Travail un jour de repos", Severity.INFO),
    DEPASSEMENT_DUREE("Durée de présence anormale", Severity.ALERTE),
    ABSENCE_NON_JUSTIFIEE("Absence sans pointage ni congé", Severity.ALERTE),
}

@Serializable
data class Anomaly(
    val type: AnomalyType,
    val employeeId: String,
    @Contextual val date: LocalDate,
    val message: String,
    val punchIds: List<String> = emptyList(),
)

@Serializable
data class BreakInterval(@Contextual val start: LocalDateTime, @Contextual val end: LocalDateTime)

@Serializable
data class WorkSession(
    val employeeId: String,
    /** Date de rattachement = date de début du poste (un poste de nuit 22h–6h appartient au jour où il commence). */
    @Contextual val shiftDate: LocalDate,
    val plannedShift: String?,
    val actualShift: String?,
    @Contextual val inAt: LocalDateTime,
    @Contextual val outAt: LocalDateTime?,
    val breaks: List<BreakInterval> = emptyList(),
    val presenceMinutes: Long = 0,
    val breakMinutes: Long = 0,
    val workedMinutes: Long = 0,
    val nightMinutes: Long = 0,
    val lateMinutes: Long = 0,
    val earlyLeaveMinutes: Long = 0,
) {
    val complete get() = outAt != null
}

/** Plage de nuit (ex. 22:00-05:00). */
@Serializable
data class NightWindow(@Contextual val start: LocalTime, @Contextual val end: LocalTime) {
    companion object {
        fun parse(text: String?): NightWindow? {
            if (text.isNullOrBlank()) return null
            val p = text.trim().split("-")
            if (p.size != 2) throw BusinessException("Plage de nuit invalide : « $text » (format attendu 22:00-05:00)")
            return NightWindow(LocalTime.parse(p[0].trim()), LocalTime.parse(p[1].trim()))
        }
    }

    /** Minutes de l'intervalle [a, b[ tombant dans la plage de nuit, sur tous les jours traversés. */
    fun overlapMinutes(a: LocalDateTime, b: LocalDateTime): Long {
        if (!b.isAfter(a)) return 0
        var total = 0L
        var day = a.toLocalDate().minusDays(1)
        while (!day.isAfter(b.toLocalDate())) {
            val ws = day.atTime(start)
            val we = if (end.isAfter(start)) day.atTime(end) else day.plusDays(1).atTime(end)
            val s = maxOf(a, ws)
            val e = minOf(b, we)
            if (e.isAfter(s)) total += Duration.between(s, e).toMinutes()
            day = day.plusDays(1)
        }
        return total
    }
}

@Serializable
data class TimeParams(
    val duplicateWindowMinutes: Long = 3,
    val lateGraceMinutes: Long = 5,
    val earlyLeaveGraceMinutes: Long = 5,
    /** Délai après la fin prévue du poste avant l'alerte d'oubli de sortie. */
    val forgotOutGraceMinutes: Long = 120,
    val maxSessionHours: Long = 16,
    /** Écart maximal entre l'entrée et le début d'un poste pour l'y rattacher. */
    val matchToleranceMinutes: Long = 240,
    /** Repos minimal entre deux postes (contrôle de planning). */
    val minRestHours: Long = 8,
)

class TimeEngine(
    private val shifts: List<ShiftDef>,
    private val night: NightWindow?,
    private val params: TimeParams = TimeParams(),
) {
    private fun shift(code: String?) = code?.let { c -> shifts.firstOrNull { it.code == c } }

    data class Result(val sessions: List<WorkSession>, val anomalies: List<Anomaly>, val openSession: WorkSession?)

    /**
     * Construit les sessions de travail d'un employé à partir de ses pointages.
     * @param planned poste prévu à une date (code ou REPOS ou null si pas de planning)
     */
    fun buildSessions(employeeId: String, punches: List<Punch>, planned: (LocalDate) -> String?, now: LocalDateTime): Result {
        val anomalies = mutableListOf<Anomaly>()
        val kept = mutableListOf<Punch>()
        for (p in punches.filter { it.employeeId == employeeId && !it.voided }.sortedBy { it.at }) {
            val last = kept.lastOrNull()
            if (last != null && last.type == p.type && Duration.between(last.at, p.at).toMinutes() < params.duplicateWindowMinutes) {
                anomalies += Anomaly(AnomalyType.DOUBLE_POINTAGE, employeeId, p.at.toLocalDate(),
                    "${p.type.label} enregistrée deux fois (${last.at.toLocalTime()} et ${p.at.toLocalTime()}) : le second pointage est ignoré.", listOf(last.id, p.id))
                continue
            }
            kept += p
        }

        val sessions = mutableListOf<WorkSession>()
        var openIn: Punch? = null
        var pauseStart: LocalDateTime? = null
        var breaks = mutableListOf<BreakInterval>()
        var openSession: WorkSession? = null

        fun close(inP: Punch, outAt: LocalDateTime) {
            sessions += finalize(employeeId, inP.at, outAt, breaks.toList(), planned, anomalies, listOf(inP.id))
        }

        for (p in kept) {
            when (p.type) {
                PunchType.ENTREE -> {
                    openIn?.let { prev ->
                        anomalies += Anomaly(AnomalyType.OUBLI_SORTIE, employeeId, prev.at.toLocalDate(),
                            "Entrée du ${prev.at} sans sortie avant la nouvelle entrée du ${p.at}. Correction nécessaire.", listOf(prev.id, p.id))
                    }
                    openIn = p; pauseStart = null; breaks = mutableListOf()
                }
                PunchType.DEBUT_PAUSE -> when {
                    openIn == null -> anomalies += Anomaly(AnomalyType.PAUSE_INCOHERENTE, employeeId, p.at.toLocalDate(), "Début de pause sans entrée", listOf(p.id))
                    pauseStart != null -> anomalies += Anomaly(AnomalyType.PAUSE_INCOHERENTE, employeeId, p.at.toLocalDate(), "Deux débuts de pause consécutifs", listOf(p.id))
                    else -> pauseStart = p.at
                }
                PunchType.FIN_PAUSE -> {
                    val ps = pauseStart
                    if (openIn == null || ps == null) anomalies += Anomaly(AnomalyType.PAUSE_INCOHERENTE, employeeId, p.at.toLocalDate(), "Fin de pause sans début de pause", listOf(p.id))
                    else { breaks += BreakInterval(ps, p.at); pauseStart = null }
                }
                PunchType.SORTIE -> {
                    val i = openIn
                    if (i == null) {
                        anomalies += Anomaly(AnomalyType.SORTIE_SANS_ENTREE, employeeId, p.at.toLocalDate(), "Sortie à ${p.at.toLocalTime()} sans entrée correspondante", listOf(p.id))
                    } else {
                        pauseStart?.let { ps ->
                            anomalies += Anomaly(AnomalyType.PAUSE_NON_TERMINEE, employeeId, p.at.toLocalDate(), "Pause commencée à ${ps.toLocalTime()} non terminée : clôturée à la sortie", listOf(p.id))
                            breaks += BreakInterval(ps, p.at)
                        }
                        close(i, p.at)
                        openIn = null; pauseStart = null; breaks = mutableListOf()
                    }
                }
            }
        }

        openIn?.let { i ->
            val (code, date) = matchShift(i.at, planned)
            val sd = shift(code)
            val expectedEnd = sd?.endAt(date) ?: i.at.plusHours(params.maxSessionHours)
            openSession = WorkSession(employeeId, date, planned(date), code, i.at, null)
            if (now.isAfter(expectedEnd.plusMinutes(params.forgotOutGraceMinutes)) || Duration.between(i.at, now).toHours() >= params.maxSessionHours) {
                anomalies += Anomaly(AnomalyType.OUBLI_SORTIE, employeeId, date,
                    "Entrée du ${i.at} sans sortie (fin prévue ${expectedEnd.toLocalTime()}). Pensez à pointer la sortie ou à demander une correction.", listOf(i.id))
            }
        }
        return Result(sessions, anomalies, openSession)
    }

    /** Rattache une entrée à un poste : le poste prévu le plus proche (jour J ou J-1 pour la nuit), sinon le poste réel le plus proche. */
    private fun matchShift(inAt: LocalDateTime, planned: (LocalDate) -> String?): Pair<String?, LocalDate> {
        val tol = params.matchToleranceMinutes
        val dates = listOf(inAt.toLocalDate(), inAt.toLocalDate().minusDays(1))
        val plannedMatch = dates.mapNotNull { d -> shift(planned(d))?.let { s -> Triple(s, d, kotlin.math.abs(Duration.between(s.startAt(d), inAt).toMinutes())) } }
            .filter { it.third <= tol }.minByOrNull { it.third }
        if (plannedMatch != null) return plannedMatch.first.code to plannedMatch.second
        val any = dates.flatMap { d -> shifts.map { s -> Triple(s, d, kotlin.math.abs(Duration.between(s.startAt(d), inAt).toMinutes())) } }
            .filter { it.third <= tol }
            // À écart égal, on préfère le jour de l'entrée.
            .minWithOrNull(compareBy<Triple<ShiftDef, LocalDate, Long>> { it.third }.thenBy { if (it.second == inAt.toLocalDate()) 0 else 1 })
        return if (any != null) any.first.code to any.second else null to inAt.toLocalDate()
    }

    private fun finalize(
        employeeId: String, inAt: LocalDateTime, outAt: LocalDateTime, breaks: List<BreakInterval>,
        planned: (LocalDate) -> String?, anomalies: MutableList<Anomaly>, ids: List<String>,
    ): WorkSession {
        val (code, date) = matchShift(inAt, planned)
        val plannedCode = planned(date)
        val sd = shift(code)
        when {
            code == null -> anomalies += Anomaly(AnomalyType.HORS_PLANNING, employeeId, date, "Entrée à ${inAt.toLocalTime()} ne correspond à aucun poste connu", ids)
            plannedCode == DefaultShifts.REPOS -> anomalies += Anomaly(AnomalyType.TRAVAIL_JOUR_REPOS, employeeId, date, "Travail le ${date} (jour de repos planifié) au ${sd?.label}", ids)
            plannedCode == null -> anomalies += Anomaly(AnomalyType.HORS_PLANNING, employeeId, date, "Aucun planning pour le ${date}", ids)
            plannedCode != code -> anomalies += Anomaly(AnomalyType.CHANGEMENT_POSTE, employeeId, date,
                "Poste prévu ${shift(plannedCode)?.label ?: plannedCode}, poste effectué ${sd?.label}", ids)
        }
        val presence = Duration.between(inAt, outAt).toMinutes()
        val recordedBreak = breaks.sumOf { Duration.between(it.start, it.end).toMinutes() }
        // Pause non rémunérée prévue au poste (ex. 30 min au poste central) appliquée si la présence la couvre.
        val fixed = sd?.unpaidBreakMinutes?.toLong() ?: 0L
        val breakMin = if (presence > fixed * 2) maxOf(recordedBreak, fixed) else recordedBreak
        val worked = (presence - breakMin).coerceAtLeast(0)
        var nightMin = 0L
        if (night != null) {
            nightMin = night.overlapMinutes(inAt, outAt) - breaks.sumOf { night.overlapMinutes(it.start, it.end) }
            // La pause forfaitaire non pointée est imputée hors nuit sauf si tout le poste est de nuit.
            val extraBreak = breakMin - recordedBreak
            if (extraBreak > 0 && nightMin > worked) nightMin = worked
            nightMin = nightMin.coerceIn(0, worked)
        }
        var late = 0L
        var early = 0L
        if (sd != null) {
            val st = sd.startAt(date)
            val en = sd.endAt(date)
            val lateBy = Duration.between(st, inAt).toMinutes()
            if (lateBy > params.lateGraceMinutes) {
                late = lateBy
                anomalies += Anomaly(AnomalyType.RETARD, employeeId, date, "Retard de $lateBy min (${sd.label}, début ${sd.start})", ids)
            }
            val earlyBy = Duration.between(outAt, en).toMinutes()
            if (earlyBy > params.earlyLeaveGraceMinutes) {
                early = earlyBy
                anomalies += Anomaly(AnomalyType.DEPART_ANTICIPE, employeeId, date, "Départ $earlyBy min avant la fin du poste (${sd.end})", ids)
            }
        }
        if (presence > params.maxSessionHours * 60) anomalies += Anomaly(AnomalyType.DEPASSEMENT_DUREE, employeeId, date, "Présence de ${presence / 60} h ${presence % 60} min", ids)
        return WorkSession(employeeId, date, plannedCode, code, inAt, outAt, breaks, presence, breakMin, worked, nightMin, late, early)
    }
}

@Serializable
data class HoursSummary(
    val employeeId: String,
    @Contextual val month: YearMonth,
    val workedDays: Int = 0,
    val totalWorkedMinutes: Long = 0,
    val normalMinutes: Long = 0,
    /** Heures supplémentaires de jour (au-delà de la durée hebdomadaire). */
    val overtimeDayMinutes: Long = 0,
    /** Heures supplémentaires effectuées de nuit. */
    val overtimeNightMinutes: Long = 0,
    /** Heures normales effectuées de nuit. */
    val nightNormalMinutes: Long = 0,
    val holidayMinutes: Long = 0,
    val restDayMinutes: Long = 0,
    val lateCount: Int = 0,
    val lateMinutes: Long = 0,
    val incompleteSessions: Int = 0,
    val weeklyOvertime: Map<String, Long> = emptyMap(),
) {
    val overtimeMinutes get() = overtimeDayMinutes + overtimeNightMinutes
    val nightMinutesTotal get() = nightNormalMinutes + overtimeNightMinutes
}

object HoursCalculator {
    /**
     * Ventile les heures d'un mois. Les heures supplémentaires sont calculées par semaine civile (lundi→dimanche)
     * au-delà de la durée hebdomadaire du régime : passer les sessions depuis le lundi de la première semaine.
     * Les heures d'un jour férié ou d'un jour de repos sont isolées (majorations propres) et n'entrent pas
     * dans le décompte hebdomadaire.
     */
    fun summarize(
        employeeId: String,
        month: YearMonth,
        regime: WorkRegime,
        sessions: List<WorkSession>,
        isHoliday: (LocalDate) -> Boolean,
        isRestDay: (LocalDate) -> Boolean,
        openSessionsCount: Int = 0,
    ): HoursSummary {
        val threshold = regime.weeklyHours * 60L
        val byDay = sessions.filter { it.employeeId == employeeId && it.complete }.groupBy { it.shiftDate }.toSortedMap()
        var normal = 0L; var otDay = 0L; var otNight = 0L; var nightNormal = 0L; var hol = 0L; var rest = 0L
        var worked = 0L; var days = 0; var lateN = 0; var lateM = 0L
        val weekly = mutableMapOf<String, Long>()
        val cumulByWeek = mutableMapOf<LocalDate, Long>()
        for ((date, list) in byDay) {
            val w = list.sumOf { it.workedMinutes }
            val n = list.sumOf { it.nightMinutes }
            val week = PlanningService.mondayOf(date)
            val inMonth = YearMonth.from(date) == month
            if (isHoliday(date) || isRestDay(date)) {
                if (inMonth) { if (isHoliday(date)) hol += w else rest += w; worked += w; days++ }
                continue
            }
            val before = cumulByWeek.getOrDefault(week, 0L)
            val after = before + w
            cumulByWeek[week] = after
            val ot = (after - maxOf(before, threshold)).coerceAtLeast(0)
            val norm = w - ot
            if (!inMonth) continue
            days++; worked += w
            lateN += list.count { it.lateMinutes > 0 }; lateM += list.sumOf { it.lateMinutes }
            // Part de nuit des heures sup : au prorata de la part de nuit de la journée.
            val otN = if (w > 0) (ot * n + w / 2) / w else 0
            otNight += otN; otDay += ot - otN
            nightNormal += (n - otN).coerceAtLeast(0)
            normal += norm
            if (ot > 0) weekly[week.toString()] = (weekly[week.toString()] ?: 0) + ot
        }
        return HoursSummary(employeeId, month, days, worked, normal, otDay, otNight, nightNormal, hol, rest, lateN, lateM, openSessionsCount, weekly)
    }
}

@Serializable
enum class CorrectionAction(val label: String) { AJOUT("Ajout d'un pointage"), MODIFICATION("Modification de l'heure"), SUPPRESSION("Annulation d'un pointage") }

@Serializable
enum class CorrectionStatus(val label: String) { EN_ATTENTE("En attente"), APPROUVEE("Approuvée"), REFUSEE("Refusée") }

@Serializable
data class CorrectionRequest(
    val id: String = Ids.new(),
    val employeeId: String,
    val action: CorrectionAction,
    val punchId: String? = null,
    @Contextual val newAt: LocalDateTime? = null,
    val newType: PunchType? = null,
    val justification: String,
    val requestedBy: String,
    @Contextual val requestedAt: LocalDateTime = LocalDateTime.now(),
    val status: CorrectionStatus = CorrectionStatus.EN_ATTENTE,
    val decidedBy: String? = null,
    @Contextual val decidedAt: LocalDateTime? = null,
    val decisionComment: String = "",
) {
    fun check(): List<String> = buildList {
        if (justification.trim().length < 10) add("La justification est obligatoire (10 caractères minimum).")
        when (action) {
            CorrectionAction.AJOUT -> { if (newAt == null || newType == null) add("Indiquer l'heure et le type du pointage à ajouter.") }
            CorrectionAction.MODIFICATION -> { if (punchId == null || newAt == null) add("Indiquer le pointage et la nouvelle heure.") }
            CorrectionAction.SUPPRESSION -> { if (punchId == null) add("Indiquer le pointage à annuler.") }
        }
    }
}

object CorrectionApplier {
    /** Applique une correction approuvée : rien n'est effacé, l'original est annulé (voided) et tracé. */
    fun apply(req: CorrectionRequest, punches: List<Punch>, deviceId: String): List<Punch> {
        if (req.status != CorrectionStatus.APPROUVEE) throw BusinessException("Correction non approuvée")
        val out = punches.toMutableList()
        fun voidOriginal(): Punch {
            val i = out.indexOfFirst { it.id == req.punchId }
            if (i < 0) throw BusinessException("Pointage d'origine introuvable")
            val o = out[i]
            out[i] = o.copy(voided = true, voidReason = "Correction ${req.id} : ${req.justification}", correctionId = req.id)
            return o
        }
        when (req.action) {
            CorrectionAction.AJOUT -> out += Punch(employeeId = req.employeeId, at = req.newAt!!, type = req.newType!!, source = PunchSource.CORRECTION,
                deviceId = deviceId, recordedBy = req.decidedBy ?: "", correctionId = req.id)
            CorrectionAction.MODIFICATION -> {
                val o = voidOriginal()
                out += o.copy(id = Ids.new(), at = req.newAt!!, type = req.newType ?: o.type, source = PunchSource.CORRECTION,
                    recordedBy = req.decidedBy ?: "", voided = false, voidReason = "", correctionId = req.id)
            }
            CorrectionAction.SUPPRESSION -> voidOriginal()
        }
        return out
    }
}
