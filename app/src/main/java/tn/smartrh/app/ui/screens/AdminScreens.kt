package tn.smartrh.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tn.smartrh.app.data.SyncClient
import tn.smartrh.app.ui.AppState
import tn.smartrh.app.ui.MainActivity
import tn.smartrh.app.ui.components.*
import tn.smartrh.app.work.BackupWorker
import tn.smartrh.core.employee.Department
import tn.smartrh.core.employee.Team
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Permission
import tn.smartrh.core.security.Role
import tn.smartrh.core.time.DefaultShifts
import tn.smartrh.core.time.Holiday
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

// =============================================================== ÉTATS ET EXPORTS
@Composable
fun ReportsScreen(state: AppState) {
    val m = state.month
    val xlsx = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    LazyColumn(Modifier.fillMaxSize()) {
        item { MonthSelector(m) { state.month = it } }
        item {
            Section("États mensuels — ${monthLabel(m)}") {
                Row { SmallButton("État des salaires (PDF)") { state.act { state.app.vault.open("etat_salaires_$m.pdf", state.hr.etatMensuelPdf(state.me, m), "application/pdf") } }
                    SmallButton("Excel") { state.act { state.app.vault.share("etat_salaires_$m.xlsx", state.hr.etatMensuelXlsx(state.me, m), xlsx) } } }
                Row { SmallButton("Export comptable (Excel)") { state.act { state.app.vault.share("ecriture_paie_$m.xlsx", state.hr.exportComptableXlsx(state.me, m), xlsx) } }
                    SmallButton("CSV") { state.act { state.app.vault.share("ecriture_paie_$m.csv", state.hr.exportComptableCsv(state.me, m), "text/csv") } } }
                if (!state.hr.settings().accounting.validatedByAccountant) Hint("Plan de comptes proposé par défaut : à faire valider par l'expert-comptable (Paramètres).", Warn)
            }
        }
        item {
            Section("Livre de paie") {
                Row { listOf(m.year - 1, m.year).forEach { y -> SmallButton("Livre de paie $y") { state.act { state.app.vault.share("livre_de_paie_$y.xlsx", state.hr.livreDePaie(state.me, y), xlsx) } } } }
            }
        }
        item { Hint("  Attestations de travail, de salaire et certificats de présence : depuis le dossier de chaque employé.") }
    }
}

// =============================================================== ASSISTANT IA
@Composable
fun AssistantScreen(state: AppState) {
    val messages = remember { mutableStateListOf("Assistant RH local : je fonctionne hors ligne, je cite uniquement vos règles et vos données, et je ne modifie jamais une paie.") }
    var q by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size - 1) }
    fun ask(text: String) {
        messages.add("❓ $text")
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { state.hr.assistant(state.me).answer(text, state.month) }.getOrElse { "Erreur : ${it.message}" } }
            messages.add(r)
        }
    }
    Column(Modifier.fillMaxSize()) {
        MonthSelector(state.month) { state.month = it }
        Row(Modifier.padding(horizontal = 8.dp)) {
            listOf("Rapport mensuel", "Anomalies de pointage", "Heures supplémentaires", "Prévision", "Coûts").forEach { s ->
                SmallButton(s) { ask(when (s) { "Rapport mensuel" -> "rapport"; "Anomalies de pointage" -> "anomalies de pointage"; "Heures supplémentaires" -> "heures sup"; "Prévision" -> "prévision"; else -> "coût" }) }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(8.dp), state = list) {
            items(messages) { m -> Text(m, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp), color = if (m.startsWith("❓")) Navy else Color.Black, fontWeight = if (m.startsWith("❓")) FontWeight.Bold else FontWeight.Normal) }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Votre question RH", q, { q = it }, Modifier.weight(1f))
            Button(onClick = { if (q.isNotBlank()) { ask(q); q = "" } }, modifier = Modifier.padding(start = 6.dp)) { Text("Envoyer") }
        }
    }
}

// =============================================================== TABLEAUX DE BORD
@Composable
fun DashboardScreen(state: AppState) {
    val m = state.month
    val data = remember(state.tick, m) {
        val d = state.hr.dashboard(); val slips = state.hr.allPayslips()
        object {
            val kpis = d.monthlyKpis(slips, m); val year = d.yearComparison(slips, m.year)
            val byCat = d.payrollMassByCategory(slips, m); val byDept = d.payrollMassByDepartment(slips, m)
            val heads = d.headcountByCategory(m); val evo = d.salaryEvolution(slips, m.minusMonths(11), m)
            val abs = d.absenteeismRate(m, state.hr.leaves()) { state.hr.isWorkingDay(it) }
            val late = d.lateByTeam(state.hr.employees().filter { it.active }.map { state.hr.monthTime(it, m).summary })
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { MonthSelector(m) { state.month = it } }
        item {
            Section("Indicateurs du mois") {
                data.kpis.forEach { k -> KeyValue(k.label, (if (k.unit == "DT") Money.format(k.value) else k.value.stripTrailingZeros().toPlainString()) + " " + k.unit + (k.deltaPercent?.let { "  (${if (it.signum() >= 0) "+" else ""}${it.toPlainString()} %)" } ?: "")) }
                KeyValue("Taux d'absentéisme", data.abs.toPlainString() + " %", bold = true)
            }
        }
        item {
            Section("Évolution de la masse salariale (12 mois)") {
                val max = data.evo.maxOfOrNull { it.second }?.toFloat()?.takeIf { it > 0f } ?: 1f
                Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                    val w = size.width / data.evo.size.coerceAtLeast(1)
                    data.evo.forEachIndexed { i, (_, v) ->
                        val h = size.height * (v.toFloat() / max)
                        drawRect(Navy, topLeft = Offset(i * w + w * 0.15f, size.height - h), size = Size(w * 0.7f, h))
                    }
                }
                Row { Text(monthLabel(data.evo.first().first), fontSize = 10.sp, modifier = Modifier.weight(1f)); Text(monthLabel(data.evo.last().first), fontSize = 10.sp) }
            }
        }
        item { Section("Masse salariale par catégorie") { BarList(data.byCat.map { "${it.key} (${it.count})" to it.amount }) { Money.format(it) } } }
        item { Section("Masse salariale par département") { BarList(data.byDept.map { "${it.key} (${it.count})" to it.amount }) { Money.format(it) } } }
        item { Section("Effectif par catégorie") { BarList(data.heads.map { it.key to it.amount }) { it.toPlainString() } } }
        item { Section("Retards par équipe") { BarList(data.late.map { "${it.key} (${it.count} retards)" to it.amount }) { "${it.toPlainString()} min" } } }
        item { Section("Comparaison annuelle ${m.year} / ${m.year - 1}") { data.year.forEach { k -> KeyValue(k.label, Money.format(k.value) + (k.deltaPercent?.let { "  (${if (it.signum() >= 0) "+" else ""}${it.toPlainString()} %)" } ?: "")) } } }
    }
}

// =============================================================== AUDIT
@Composable
fun AuditScreen(state: AppState) {
    val entries = remember(state.tick) { state.hr.auditEntries(state.me) }
    val bad = remember(state.tick) { state.hr.audit.verify() }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("Intégrité du journal") {
                if (bad.isEmpty()) Text("Chaîne d'empreintes SHA-256 vérifiée : aucune altération (${entries.size} opérations).", color = Ok)
                else Text("ALERTE : ${bad.size} entrée(s) altérée(s) : ${bad.take(10).joinToString()}", color = Danger, fontWeight = FontWeight.Bold)
                Hint("Le journal est en ajout seul : aucun utilisateur ne peut le modifier depuis l'application.")
            }
        }
        items(entries.take(500)) { e ->
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                Text("${e.at.toString().replace('T', ' ').take(16)} — ${e.userName} — ${e.action}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (e.details.isNotBlank()) Text(e.details, fontSize = 12.sp)
                Text("${e.entity} ${e.entityId.take(12)} · appareil ${e.deviceId} · #${e.seq}", fontSize = 10.sp, color = Color.Gray)
            }
            HorizontalDivider()
        }
    }
}

// =============================================================== UTILISATEURS
@Composable
fun UsersScreen(state: AppState) {
    val users = remember(state.tick) { state.hr.users(state.me) }
    var edit by remember { mutableStateOf<AppUser?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SmallButton("Nouvel utilisateur") { edit = AppUser(Ids.new(), "", "", setOf(Role.EMPLOYE)) } }
        items(users) { u ->
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("${u.displayName} (${u.login})", fontWeight = FontWeight.Bold); Text(u.roles.joinToString { it.label }, fontSize = 12.sp, color = Color.Gray) }
                if (!u.active) Badge("Désactivé", Color.Gray)
                SmallButton("Modifier") { edit = u }
            }
            HorizontalDivider()
        }
        item {
            Section("Matrice des droits") {
                Role.entries.forEach { r -> Text(r.label, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text(AccessControl.permissionsOf(r).joinToString { it.label }, fontSize = 11.sp, color = Color.DarkGray) }
            }
        }
    }
    edit?.let { u0 ->
        val isNew = users.none { it.id == u0.id }
        var login by remember(u0) { mutableStateOf(u0.login) }; var name by remember(u0) { mutableStateOf(u0.displayName) }
        var pwd by remember(u0) { mutableStateOf("") }; var active by remember(u0) { mutableStateOf(u0.active) }
        val roles = remember(u0) { mutableStateListOf<Role>().apply { addAll(u0.roles) } }
        val teamIds = remember(u0) { mutableStateListOf<String>().apply { addAll(u0.teamIds) } }
        var emp by remember(u0) { mutableStateOf(u0.employeeId) }
        val emps = state.hr.employees(); val teams = state.hr.teams()
        FormDialog(if (isNew) "Nouvel utilisateur" else "Modifier ${u0.displayName}", { edit = null }, {
            if (state.act("Utilisateur enregistré") { state.hr.saveUser(state.me, u0.copy(login = login.trim(), displayName = name.trim(), roles = roles.toSet(), employeeId = emp, teamIds = teamIds.toSet(), active = active), pwd.ifBlank { null }) }) edit = null
        }) {
            Field("Identifiant", login, { login = it }); Field("Nom affiché", name, { name = it })
            Field(if (isNew) "Mot de passe" else "Nouveau mot de passe (laisser vide)", pwd, { pwd = it }, password = true)
            Dropdown("Fiche employé liée", listOf<String?>(null) + emps.map { it.id }, emp, { id -> emps.firstOrNull { it.id == id }?.fullName ?: "Aucune" }, { emp = it })
            Text("Rôles", fontWeight = FontWeight.Bold)
            Role.entries.forEach { r -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(r in roles, { if (it) roles.add(r) else roles.remove(r) }); Text(r.label, fontSize = 13.sp) } }
            Text("Équipes supervisées", fontWeight = FontWeight.Bold)
            teams.forEach { t -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(t.id in teamIds, { if (it) teamIds.add(t.id) else teamIds.remove(t.id) }); Text(t.label, fontSize = 13.sp) } }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Compte actif", Modifier.weight(1f)); Switch(active, { active = it }) }
        }
    }
}

// =============================================================== PARAMÈTRES
@Composable
fun SettingsScreen(state: AppState, activity: MainActivity) {
    val ctx = LocalContext.current
    val s = remember(state.tick) { state.hr.settings() }
    var tab by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) restoreBytes = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }
    Column(Modifier.fillMaxSize()) {
        Tabs(listOf("Entreprise", "Horaires", "Équipes", "Fériés", "Sauvegarde", "Synchronisation", "Sécurité", "Paie"), tab) { tab = it }
        LazyColumn(Modifier.weight(1f)) {
            when (tab) {
                0 -> item {
                    var c by remember(s) { mutableStateOf(s.company) }
                    var acc by remember(s) { mutableStateOf(s.accounting) }
                    Section("Entreprise") {
                        Field("Raison sociale", c.name, { c = c.copy(name = it) }); Field("Forme juridique", c.legalForm, { c = c.copy(legalForm = it) })
                        Field("Matricule fiscal", c.taxId, { c = c.copy(taxId = it) }); Field("N° employeur CNSS", c.cnssEmployerNumber, { c = c.copy(cnssEmployerNumber = it) })
                        Field("Adresse", c.address, { c = c.copy(address = it) }); Field("Ville", c.city, { c = c.copy(city = it) }); Field("Téléphone", c.phone, { c = c.copy(phone = it) })
                        Field("Activité réelle (sert à identifier la convention collective)", c.activity, { c = c.copy(activity = it) }, singleLine = false)
                        Field("Signataire des attestations", c.signatoryName, { c = c.copy(signatoryName = it) }); Field("Qualité du signataire", c.signatoryTitle, { c = c.copy(signatoryTitle = it) })
                    }
                    Section("Plan de comptes de l'export comptable") {
                        Field("Journal", acc.journalCode, { acc = acc.copy(journalCode = it) }); Field("Salaires bruts (débit)", acc.salaries, { acc = acc.copy(salaries = it) })
                        Field("Charges patronales (débit)", acc.employerCharges, { acc = acc.copy(employerCharges = it) }); Field("Rémunérations dues (crédit)", acc.netDue, { acc = acc.copy(netDue = it) })
                        Field("CNSS (crédit)", acc.cnss, { acc = acc.copy(cnss = it) }); Field("État — impôts retenus (crédit)", acc.taxWithheld, { acc = acc.copy(taxWithheld = it) })
                        Field("Avances au personnel", acc.advances, { acc = acc.copy(advances = it) }); Field("Prêts au personnel", acc.loans, { acc = acc.copy(loans = it) })
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("Validé par l'expert-comptable", Modifier.weight(1f)); Switch(acc.validatedByAccountant, { acc = acc.copy(validatedByAccountant = it) }) }
                    }
                    Button(onClick = { state.act("Paramètres enregistrés") { state.hr.saveSettings(state.me, state.hr.settings().copy(company = c, accounting = acc)) } }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Enregistrer") }
                }
                1 -> item {
                    val shifts = remember(s) { mutableStateListOf<tn.smartrh.core.time.ShiftDef>().apply { addAll(s.shifts) } }
                    var anchor by remember(s) { mutableStateOf(s.rotation.anchor.toString()) }; var step by remember(s) { mutableStateOf(s.rotation.daysPerStep.toString()) }
                    var tp by remember(s) { mutableStateOf(s.timeParams) }
                    Section("Les quatre horaires") {
                        Hint("Postes en rotation (3×8) et poste central. Ajustez les heures à celles de l'entreprise.")
                        shifts.forEachIndexed { i, sh ->
                            Text(sh.label, fontWeight = FontWeight.Bold)
                            Row {
                                Field("Début", sh.start.toString(), { v -> runCatching { LocalTime.parse(v) }.getOrNull()?.let { shifts[i] = sh.copy(start = it) } }, Modifier.weight(1f))
                                Field("Fin", sh.end.toString(), { v -> runCatching { LocalTime.parse(v) }.getOrNull()?.let { shifts[i] = sh.copy(end = it) } }, Modifier.weight(1f))
                                Field("Pause (min)", sh.unpaidBreakMinutes.toString(), { v -> v.toIntOrNull()?.let { shifts[i] = sh.copy(unpaidBreakMinutes = it) } }, Modifier.weight(1f), number = true)
                            }
                        }
                    }
                    Section("Rotation automatique") {
                        Field("Date de référence (lundi où l'équipe de décalage 0 commence au poste 1)", anchor, { anchor = it })
                        Field("Jours par poste avant rotation (7 = hebdomadaire)", step, { step = it }, number = true)
                    }
                    Section("Règles de pointage") {
                        Field("Tolérance de retard (min)", tp.lateGraceMinutes.toString(), { v -> v.toLongOrNull()?.let { tp = tp.copy(lateGraceMinutes = it) } }, number = true)
                        Field("Fenêtre de double pointage (min)", tp.duplicateWindowMinutes.toString(), { v -> v.toLongOrNull()?.let { tp = tp.copy(duplicateWindowMinutes = it) } }, number = true)
                        Field("Alerte d'oubli de sortie après la fin du poste (min)", tp.forgotOutGraceMinutes.toString(), { v -> v.toLongOrNull()?.let { tp = tp.copy(forgotOutGraceMinutes = it) } }, number = true)
                        Field("Repos minimal entre deux postes (h)", tp.minRestHours.toString(), { v -> v.toLongOrNull()?.let { tp = tp.copy(minRestHours = it) } }, number = true)
                    }
                    Button(onClick = { state.act("Horaires enregistrés") {
                        state.hr.saveSettings(state.me, state.hr.settings().copy(shifts = shifts.toList(), timeParams = tp,
                            rotation = s.rotation.copy(anchor = parseDate(anchor) ?: s.rotation.anchor, daysPerStep = step.toIntOrNull() ?: s.rotation.daysPerStep)))
                    } }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Enregistrer") }
                }
                2 -> {
                    item {
                        var code by remember { mutableStateOf("") }; var label by remember { mutableStateOf("") }; var rot by remember { mutableStateOf(true) }; var off by remember { mutableStateOf("0") }
                        Section("Nouvelle équipe") {
                            Field("Code", code, { code = it }); Field("Libellé", label, { label = it })
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("En rotation 3×8 (sinon poste central fixe)", Modifier.weight(1f)); Switch(rot, { rot = it }) }
                            if (rot) Field("Décalage dans le cycle (0, 1 ou 2)", off, { off = it }, number = true)
                            SmallButton("Ajouter") { state.act("Équipe ajoutée") { state.hr.saveTeam(state.me, Team(Ids.new(), code, label, rot, off.toIntOrNull() ?: 0, if (rot) null else DefaultShifts.CENTRAL)) } }
                        }
                        var dc by remember { mutableStateOf("") }; var dl by remember { mutableStateOf("") }
                        Section("Nouveau département") { Field("Code", dc, { dc = it }); Field("Libellé", dl, { dl = it }); SmallButton("Ajouter") { state.act("Département ajouté") { state.hr.saveDepartment(state.me, Department(Ids.new(), dc, dl)) } } }
                    }
                    items(state.hr.teams()) { t -> Text("Équipe ${t.code} — ${t.label} · ${if (t.rotating) "rotation, décalage ${t.rotationOffset}" else "poste ${t.fixedShiftCode}"}", modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) }
                    items(state.hr.departments()) { d -> Text("Département ${d.code} — ${d.label}", modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) }
                }
                3 -> {
                    item {
                        var date by remember { mutableStateOf("") }; var label by remember { mutableStateOf("") }; var src by remember { mutableStateOf("") }
                        Section("Jours fériés") {
                            Hint("Les fêtes nationales sont proposées « à confirmer ». Les fêtes religieuses (calendrier lunaire) sont à saisir chaque année selon l'annonce officielle.")
                            Field("Date (AAAA-MM-JJ)", date, { date = it }); Field("Libellé", label, { label = it }); Field("Source", src, { src = it })
                            SmallButton("Ajouter (confirmé)") { val d = parseDate(date); if (d == null) state.message = "Date invalide" else state.act("Jour férié ajouté") { state.hr.saveHoliday(state.me, Holiday(d, label, true, true, src)) } }
                        }
                    }
                    items(state.hr.holidays().holidays.sortedBy { it.date }) { h ->
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${h.date} — ${h.label}", Modifier.weight(1f)); if (!h.confirmed) SmallButton("Confirmer") { state.act("Confirmé") { state.hr.saveHoliday(state.me, h.copy(confirmed = true, source = "Confirmé par ${state.me.displayName}")) } } else Badge("Confirmé", Ok)
                        }
                    }
                }
                4 -> item {
                    var pwd by remember { mutableStateOf("") }; var auto by remember { mutableStateOf("") }; var rpwd by remember { mutableStateOf("") }
                    Section("Sauvegarde manuelle chiffrée") {
                        Hint("Fichier .srhb chiffré AES-256 (mot de passe ≥ 8 caractères). Conservez-le hors du téléphone (PC, clé USB).")
                        Field("Mot de passe de la sauvegarde", pwd, { pwd = it }, password = true)
                        SmallButton("Créer et partager") { state.act { state.app.vault.share("smart-rh-${LocalDate.now()}.srhb", state.hr.backup(state.me, pwd), "application/octet-stream") } }
                    }
                    Section("Sauvegarde automatique") {
                        Hint("Quotidienne, dans Android/data/tn.smartrh.payroll2027/files/backups (14 dernières conservées).")
                        Field("Mot de passe des sauvegardes automatiques", auto, { auto = it }, password = true)
                        SmallButton("Activer") { if (auto.length < 8) state.message = "8 caractères minimum" else { state.app.setAutoBackupPassword(auto); BackupWorker.schedule(ctx, s.autoBackupDays); state.message = "Sauvegarde automatique activée" } }
                        val files = BackupWorker.backupDir(ctx).listFiles()?.sortedByDescending { it.name }.orEmpty()
                        files.take(5).forEach { Text("${it.name} (${it.length() / 1024} Ko)", fontSize = 12.sp) }
                    }
                    if (state.me.roles.contains(Role.ADMIN)) Section("Restauration") {
                        Hint("Remplace TOUTES les données de ce téléphone par celles de la sauvegarde.", Danger)
                        SmallButton("Choisir un fichier .srhb") { restorePicker.launch(arrayOf("*/*")) }
                        if (restoreBytes != null) {
                            Field("Mot de passe", rpwd, { rpwd = it }, password = true)
                            SmallButton("Restaurer") { state.act("Restauration terminée : reconnectez-vous") { state.hr.restore(state.me, restoreBytes!!, rpwd); restoreBytes = null; state.logout() } }
                        }
                    }
                }
                5 -> item {
                    var dev by remember(state.tick) { mutableStateOf(state.app.device()) }
                    var url by remember(dev) { mutableStateOf(dev.serverUrl) }; var code by remember { mutableStateOf("") }; var pwd by remember { mutableStateOf("") }
                    var busy by remember { mutableStateOf(false) }
                    Section("Mode de fonctionnement") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (dev.mode == "MULTI") "Mode 2 : multi-utilisateurs synchronisé" else "Mode 1 : autonome hors ligne", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(dev.mode == "MULTI", { state.app.saveDevice(dev.copy(mode = if (it) "MULTI" else "AUTONOME")); state.refresh() })
                        }
                        Hint("Le mode autonome reste pleinement fonctionnel sans Internet. Les données biométriques ne sont jamais synchronisées.")
                    }
                    if (dev.mode == "MULTI") Section("Serveur central") {
                        Field("Adresse HTTPS du serveur", url, { url = it.trim().trimEnd('/') })
                        Field("Code d'appairage (premier appareil seulement)", code, { code = it })
                        Field("ou votre mot de passe (appareils suivants)", pwd, { pwd = it }, password = true)
                        Button(enabled = !busy, onClick = {
                            busy = true
                            state.app.saveDevice(state.app.device().copy(serverUrl = url))
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { runCatching {
                                    val client = SyncClient(state.app.store)
                                    val token = if (code.isNotBlank()) client.pair(url, code, state.app.deviceId) else client.login(url, state.me.login, pwd, state.app.deviceId)
                                    client.synchronize(url, token)
                                } }
                                busy = false; state.refresh()
                                state.message = r.fold({ "Synchronisé : ${it.sent} envoyé(s), ${it.received} reçu(s), ${it.conflicts} conflit(s)" + if (it.rejected.isNotEmpty()) ", ${it.rejected.size} refusé(s)" else "" }, { "Échec : ${it.message}" })
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Synchronisation…" else "Synchroniser maintenant") }
                        KeyValue("Identifiant de l'appareil", dev.deviceId)
                    }
                }
                7 -> item { PayrollProfileTab(state) }
                else -> item {
                    val dev = state.app.device()
                    Section("Déverrouillage biométrique") {
                        Hint("Utilise l'empreinte ou le visage enregistrés dans Android. L'application ne lit, ne stocke ni ne transmet aucune donnée biométrique.")
                        val on = state.me.id in dev.biometricUnlockUserIds
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Activer pour ${state.me.displayName} sur ce téléphone", Modifier.weight(1f))
                            Switch(on, { v ->
                                if (!activity.biometricAvailable()) state.message = "Aucune biométrie configurée sur ce téléphone."
                                else if (v) activity.authenticate("Activer le déverrouillage", { state.app.saveDevice(dev.copy(biometricUnlockUserIds = dev.biometricUnlockUserIds + state.me.id)); state.refresh() }, { state.message = it })
                                else { state.app.saveDevice(dev.copy(biometricUnlockUserIds = dev.biometricUnlockUserIds - state.me.id)); state.refresh() }
                            })
                        }
                    }
                    Section("Protection des données") {
                        Text("• Base locale chiffrée AES-256-GCM, clé protégée par l'Android Keystore.\n• Sauvegarde Android/cloud désactivée.\n• Journal d'audit chaîné SHA-256.\n• Périodes de paie clôturées scellées.\n• Mots de passe hachés PBKDF2 (120 000 itérations).", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
