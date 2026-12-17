package tn.smartrh.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tn.smartrh.app.ui.AppState
import tn.smartrh.app.ui.MainActivity
import tn.smartrh.app.ui.components.*
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.security.Permission
import tn.smartrh.core.time.CorrectionAction
import tn.smartrh.core.time.CorrectionRequest
import tn.smartrh.core.time.CorrectionStatus
import tn.smartrh.core.time.DefaultShifts
import tn.smartrh.core.time.PlanningEntry
import tn.smartrh.core.time.PunchType
import tn.smartrh.core.time.Severity
import tn.smartrh.core.util.Money
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val DHM = DateTimeFormatter.ofPattern("dd/MM HH:mm")

@Composable
fun Tabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        options.forEachIndexed { i, o -> FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(o) }, modifier = Modifier.padding(4.dp)) }
    }
}

@Composable
fun PointageScreen(state: AppState, activity: MainActivity) {
    var tab by remember { mutableStateOf(0) }
    val tabs = buildList {
        add("Pointer")
        if (state.can(Permission.POINTAGE_COLLECTIF)) add("Collectif")
        add("Corrections")
        if (state.can(Permission.VALIDER_CORRECTION) || state.can(Permission.GERER_EMPLOYES)) add("Anomalies")
    }
    Column(Modifier.fillMaxSize()) {
        Tabs(tabs, tab) { tab = it }
        when (tabs.getOrNull(tab)) {
            "Pointer" -> IndividualPunch(state, activity)
            "Collectif" -> CollectivePunch(state)
            "Corrections" -> Corrections(state)
            "Anomalies" -> Anomalies(state)
        }
    }
}

private fun visibleEmployees(state: AppState): List<Employee> {
    val all = state.hr.employees().filter { it.active }
    val u = state.me
    return when {
        state.can(Permission.GERER_EMPLOYES) -> all
        state.can(Permission.POINTAGE_COLLECTIF) && u.teamIds.isNotEmpty() -> all.filter { it.teamId in u.teamIds || it.id == u.employeeId }
        state.can(Permission.POINTAGE_COLLECTIF) -> all
        else -> all.filter { it.id == u.employeeId }
    }
}

@Composable
private fun IndividualPunch(state: AppState, activity: MainActivity) {
    val emps = remember(state.tick) { visibleEmployees(state) }
    var selected by remember { mutableStateOf(emps.firstOrNull { it.id == state.me.employeeId } ?: emps.firstOrNull()) }
    val e = selected
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("Pointage") {
                if (emps.size > 1) Dropdown("Employé", emps, e, { "${it.matricule} — ${it.fullName}" }, { selected = it })
                if (e == null) Hint("Aucun employé associé à votre compte. Demandez à l'administrateur de lier votre compte à votre fiche.")
                else {
                    val plan = state.hr.plannedShift(e, LocalDate.now())
                    val sd = state.hr.settings().shifts.firstOrNull { it.code == plan }
                    KeyValue("Poste prévu aujourd'hui", sd?.let { "${it.label} (${it.start}–${it.end})" } ?: if (plan == DefaultShifts.REPOS) "Repos" else "Non planifié", bold = true)
                    Text(LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy HH:mm", java.util.Locale.FRANCE)), color = Color.Gray)
                    Row(Modifier.fillMaxWidth()) {
                        PunchType.entries.forEach { t ->
                            Button(onClick = {
                                val doIt = { auth: String -> state.act("${t.label} enregistrée pour ${e.fullName} à ${LocalDateTime.now().format(HM)}") { state.hr.punch(state.me, e.id, t, auth) }; Unit }
                                if (e.id == state.me.employeeId && activity.biometricAvailable()) activity.authenticate("Confirmer : ${t.label}", { doIt("BIOMETRIE_APPAREIL") }, { state.message = it })
                                else doIt(if (e.id == state.me.employeeId) "SESSION" else "COLLECTIF")
                            }, modifier = Modifier.weight(1f).padding(2.dp), colors = ButtonDefaults.buttonColors(containerColor = when (t) {
                                PunchType.ENTREE -> Ok; PunchType.SORTIE -> Danger; else -> Navy
                            })) { Text(t.label, fontSize = 11.sp, textAlign = TextAlign.Center) }
                        }
                    }
                }
            }
        }
        if (e != null) item {
            val t = remember(state.tick, e.id) { state.hr.monthTime(e, java.time.YearMonth.now()) }
            Section("Ce mois-ci") {
                KeyValue("Jours travaillés", t.summary.workedDays.toString())
                KeyValue("Heures normales", Money.formatHours(t.summary.normalMinutes))
                KeyValue("Heures supplémentaires", Money.formatHours(t.summary.overtimeMinutes))
                KeyValue("Heures de nuit", Money.formatHours(t.summary.nightMinutesTotal))
                KeyValue("Retards", "${t.summary.lateCount} (${t.summary.lateMinutes} min)")
                t.result.openSession?.let { Hint("Poste en cours depuis ${it.inAt.format(DHM)}", Warn) }
            }
            Section("Derniers pointages") {
                state.hr.punches().filter { it.employeeId == e.id }.sortedByDescending { it.at }.take(15).forEach { p ->
                    Row { Text(p.at.format(DHM), Modifier.width(90.dp)); Text(p.type.label, Modifier.weight(1f)); Text(p.source.label + if (p.voided) " (annulé)" else "", fontSize = 12.sp, color = Color.Gray) }
                }
            }
        }
    }
}

@Composable
private fun CollectivePunch(state: AppState) {
    val emps = remember(state.tick) { visibleEmployees(state) }
    val teams = remember(state.tick) { state.hr.teams() }
    var team by remember { mutableStateOf<tn.smartrh.core.employee.Team?>(null) }
    var type by remember { mutableStateOf(PunchType.ENTREE) }
    val checked = remember { mutableStateListOf<String>() }
    val list = emps.filter { team == null || it.teamId == team!!.id }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("Pointage collectif autorisé") {
                Hint("Réservé aux chefs d'équipe et agents habilités. Chaque pointage est tracé (auteur, appareil, lot).")
                Dropdown("Équipe", listOf<tn.smartrh.core.employee.Team?>(null) + teams, team, { it?.label ?: "Toutes" }, { team = it; checked.clear() })
                Dropdown("Type", PunchType.entries, type, { it.label }, { type = it })
                Row {
                    SmallButton("Tout cocher") { checked.clear(); checked.addAll(list.map { it.id }) }
                    SmallButton("Tout décocher") { checked.clear() }
                }
                Button(onClick = { state.act("${checked.size} pointage(s) « ${type.label} » enregistré(s)") { state.hr.collectivePunch(state.me, checked.toList(), type); checked.clear() } },
                    enabled = checked.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Enregistrer pour ${checked.size} employé(s)") }
            }
        }
        items(list) { e ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { if (e.id in checked) checked.remove(e.id) else checked.add(e.id) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = e.id in checked, onCheckedChange = { if (it) checked.add(e.id) else checked.remove(e.id) })
                Text("${e.matricule} — ${e.fullName}")
            }
        }
    }
}

@Composable
private fun Corrections(state: AppState) {
    var show by remember { mutableStateOf(false) }
    val list = remember(state.tick) { state.hr.corrections() }
    val names = remember(state.tick) { state.hr.employees().associate { it.id to it.fullName } }
    var refuse by remember { mutableStateOf<CorrectionRequest?>(null) }
    var comment by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Button(onClick = { show = true }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Nouvelle demande de correction") } }
        items(list) { c ->
            Section("${names[c.employeeId] ?: c.employeeId} — ${c.action.label}") {
                KeyValue("Statut", c.status.label, bold = true, color = when (c.status) { CorrectionStatus.APPROUVEE -> Ok; CorrectionStatus.REFUSEE -> Danger; else -> Warn })
                c.newAt?.let { KeyValue("Nouvelle heure", it.format(DHM) + (c.newType?.let { t -> " — ${t.label}" } ?: "")) }
                Text("Justification : ${c.justification}", fontSize = 13.sp)
                KeyValue("Demandée le", c.requestedAt.format(DHM))
                if (c.decisionComment.isNotBlank()) Hint("Décision : ${c.decisionComment}")
                if (c.status == CorrectionStatus.EN_ATTENTE && state.can(Permission.VALIDER_CORRECTION)) Row {
                    SmallButton("Approuver") { state.act("Correction approuvée et appliquée") { state.hr.decideCorrection(state.me, c.id, true, "Validé") } }
                    SmallButton("Refuser") { refuse = c; comment = "" }
                }
            }
        }
    }
    refuse?.let { c ->
        FormDialog("Motif du refus", { refuse = null }, { if (state.act("Correction refusée") { state.hr.decideCorrection(state.me, c.id, false, comment) }) refuse = null }, "Refuser") {
            Field("Motif", comment, { comment = it }, singleLine = false)
        }
    }
    if (show) CorrectionDialog(state) { show = false }
}

@Composable
private fun CorrectionDialog(state: AppState, onClose: () -> Unit) {
    val emps = remember { visibleEmployees(state) }
    var e by remember { mutableStateOf(emps.firstOrNull { it.id == state.me.employeeId } ?: emps.firstOrNull()) }
    var action by remember { mutableStateOf(CorrectionAction.AJOUT) }
    var punchId by remember { mutableStateOf<String?>(null) }
    var dt by remember { mutableStateOf(LocalDateTime.now().withSecond(0).withNano(0).toString().replace('T', ' ')) }
    var type by remember { mutableStateOf(PunchType.SORTIE) }
    var just by remember { mutableStateOf("") }
    FormDialog("Correction de pointage", onClose, {
        val at = runCatching { LocalDateTime.parse(dt.trim().replace(' ', 'T')) }.getOrNull()
        if (state.act("Demande envoyée pour validation") {
                state.hr.requestCorrection(state.me, CorrectionRequest(employeeId = e!!.id, action = action, punchId = punchId,
                    newAt = if (action == CorrectionAction.SUPPRESSION) null else at, newType = type, justification = just, requestedBy = state.me.id))
            }) onClose()
    }, "Envoyer") {
        Dropdown("Employé", emps, e, { it.fullName }, { e = it })
        Dropdown("Action", CorrectionAction.entries, action, { it.label }, { action = it })
        if (action != CorrectionAction.AJOUT && e != null) {
            val ps = state.hr.punches().filter { it.employeeId == e!!.id && !it.voided }.sortedByDescending { it.at }.take(30)
            Dropdown("Pointage concerné", ps, ps.firstOrNull { it.id == punchId }, { "${it.at.format(DHM)} ${it.type.label}" }, { punchId = it.id })
        }
        if (action != CorrectionAction.SUPPRESSION) {
            Field("Date et heure (AAAA-MM-JJ HH:MM)", dt, { dt = it })
            Dropdown("Type", PunchType.entries, type, { it.label }, { type = it })
        }
        Field("Justification (obligatoire)", just, { just = it }, singleLine = false)
    }
}

@Composable
private fun Anomalies(state: AppState) {
    val list = remember(state.tick, state.month) { state.hr.monthAnomalies(state.month) }
    val names = remember(state.tick) { state.hr.employees().associate { it.id to it.fullName } }
    Column(Modifier.fillMaxSize()) {
        MonthSelector(state.month) { state.month = it }
        Hint("  ${list.size} anomalie(s) — ${list.count { it.type.severity == Severity.BLOQUANT }} bloquante(s) pour la paie", Color.DarkGray)
        LazyColumn {
            items(list.sortedWith(compareBy({ -it.type.severity.ordinal }, { it.date }))) { a ->
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(when (a.type.severity) { Severity.BLOQUANT -> Danger; Severity.ALERTE -> Warn; Severity.INFO -> Navy })
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("${a.date} — ${names[a.employeeId] ?: a.employeeId} — ${a.type.label}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(a.message, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun PlanningScreen(state: AppState) {
    val teams = remember(state.tick) { state.hr.teams() }
    val plan = remember(state.tick, state.month) { state.hr.monthPlanning(state.month) }
    val shifts = state.hr.settings().shifts
    var edit by remember { mutableStateOf<PlanningEntry?>(null) }
    Column(Modifier.fillMaxSize()) {
        MonthSelector(state.month) { state.month = it }
        Row(Modifier.padding(horizontal = 12.dp)) {
            shifts.forEach { s -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) { Dot(colorOf(s.colorHex)); Text(" ${s.code}", fontSize = 11.sp) } }
        }
        if (teams.isEmpty()) Hint("  Créez d'abord les équipes dans Paramètres › Équipes.")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)) {
            Column {
                Box(Modifier.height(28.dp).width(80.dp)) { Text("Jour", fontWeight = FontWeight.Bold) }
                var d = state.month.atDay(1)
                while (!d.isAfter(state.month.atEndOfMonth())) {
                    val day = d
                    Box(Modifier.height(30.dp).width(80.dp)) { Text(day.format(DateTimeFormatter.ofPattern("EEE dd", java.util.Locale.FRANCE)), fontSize = 12.sp, color = if (state.hr.isWorkingDay(day)) Color.Black else Danger) }
                    d = d.plusDays(1)
                }
            }
            teams.forEach { t ->
                Column {
                    Box(Modifier.height(28.dp).width(86.dp)) { Text(t.label, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    plan.filter { it.teamId == t.id }.sortedBy { it.date }.forEach { p ->
                        val s = shifts.firstOrNull { it.code == p.shiftCode }
                        Box(Modifier.height(30.dp).width(86.dp).padding(1.dp).background(s?.let { colorOf(it.colorHex) } ?: Color(0xFFE0E0E0))
                            .border(if (p.manual) 2.dp else 0.dp, Color.Black)
                            .clickable(enabled = state.can(Permission.GERER_PLANNING)) { edit = p }, contentAlignment = Alignment.Center) {
                            Text(s?.code ?: "Repos", fontSize = 10.sp, color = if (s != null) Color.White else Color.DarkGray)
                        }
                    }
                }
            }
        }
    }
    edit?.let { p ->
        var code by remember(p) { mutableStateOf(p.shiftCode) }
        FormDialog("Modifier le ${p.date}", { edit = null }, { if (state.act("Planning modifié") { state.hr.setPlanning(state.me, p.copy(shiftCode = code)) }) edit = null }) {
            Hint("Rotation automatique remplacée pour cette équipe et ce jour (encadré noir).")
            Dropdown("Poste", shifts.map { it.code } + DefaultShifts.REPOS, code, { c -> shifts.firstOrNull { it.code == c }?.label ?: "Repos" }, { code = it })
        }
    }
}
