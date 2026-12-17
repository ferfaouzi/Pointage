package tn.smartrh.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import tn.smartrh.app.ui.AppState
import tn.smartrh.app.ui.Route
import tn.smartrh.app.ui.components.*
import tn.smartrh.core.docs.DocType
import tn.smartrh.core.employee.ContractType
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.CareerEventType
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import java.time.LocalDate

@Composable
fun EmployeesScreen(state: AppState) {
    var q by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    val list = remember(state.tick) { state.hr.employees() }
    Column(Modifier.fillMaxSize()) {
        Field("Rechercher (nom, matricule)", q, { q = it }, Modifier.padding(horizontal = 12.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(list.filter { q.isBlank() || it.fullName.contains(q, true) || it.matricule.contains(q, true) }) { e ->
                Column(Modifier.fillMaxWidth().clickable { state.go(Route.EmployeeDetail(e.id)) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${e.matricule} — ${e.fullName}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (!e.active) Badge("Sorti", Color.Gray)
                    }
                    Text("${e.contractType.label} · embauche ${e.hireDate} · ${state.hr.categoryLabel(e.id, state.month)}", fontSize = 12.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        }
        if (state.can(Permission.GERER_EMPLOYES)) Button(onClick = { create = true }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Nouvel employé") }
    }
    if (create) EmployeeForm(state, null) { create = false }
}

@Composable
fun EmployeeForm(state: AppState, existing: Employee?, onClose: () -> Unit) {
    val e0 = existing ?: Employee(Ids.new(), "", "", "", hireDate = LocalDate.now())
    var mat by remember { mutableStateOf(e0.matricule) }
    var nom by remember { mutableStateOf(e0.lastName) }
    var prenom by remember { mutableStateOf(e0.firstName) }
    var cin by remember { mutableStateOf(e0.cin) }
    var birth by remember { mutableStateOf(e0.birthDate?.toString() ?: "") }
    var hire by remember { mutableStateOf(e0.hireDate.toString()) }
    var contract by remember { mutableStateOf(e0.contractType) }
    var end by remember { mutableStateOf(e0.contractEnd?.toString() ?: "") }
    var trial by remember { mutableStateOf(e0.trialEnd?.toString() ?: "") }
    var regime by remember { mutableStateOf(e0.regime) }
    var team by remember { mutableStateOf(e0.teamId) }
    var dept by remember { mutableStateOf(e0.departmentId) }
    var head by remember { mutableStateOf(e0.headOfFamily) }
    var kids by remember { mutableStateOf(e0.dependentChildren.toString()) }
    var cnss by remember { mutableStateOf(e0.cnssNumber) }
    var rib by remember { mutableStateOf(e0.rib) }
    var phone by remember { mutableStateOf(e0.phone) }
    var address by remember { mutableStateOf(e0.address) }
    var active by remember { mutableStateOf(e0.active) }
    var exit by remember { mutableStateOf(e0.exitDate?.toString() ?: "") }
    var qualif by remember { mutableStateOf(e0.qualificationLabel) }
    var statut by remember { mutableStateOf(e0.statusLabel) }
    var marital by remember { mutableStateOf(e0.maritalStatus) }
    var students by remember { mutableStateOf(e0.studentChildren.toString()) }
    var infirm by remember { mutableStateOf(e0.infirmChildren.toString()) }
    var service by remember { mutableStateOf(e0.service) }
    var group by remember { mutableStateOf(e0.group) }
    var payMode by remember { mutableStateOf(e0.paymentMode) }
    var hourly by remember { mutableStateOf(e0.hourlyRate?.toPlainString() ?: "") }
    var rating by remember { mutableStateOf(e0.rating) }
    val teams = state.hr.teams(); val depts = state.hr.departments()
    FormDialog(if (existing == null) "Nouvel employé" else "Modifier ${e0.fullName}", onClose, {
        val hd = parseDate(hire)
        if (hd == null) state.message = "Date d'embauche invalide (AAAA-MM-JJ)"
        else if (state.act("Fiche enregistrée") {
                state.hr.saveEmployee(state.me, e0.copy(matricule = mat.trim(), lastName = nom.trim().uppercase(), firstName = prenom.trim(), cin = cin.trim(),
                    birthDate = parseDate(birth), hireDate = hd, contractType = contract, contractEnd = parseDate(end), trialEnd = parseDate(trial), regime = regime,
                    teamId = team, departmentId = dept, headOfFamily = head, dependentChildren = kids.toIntOrNull() ?: 0, cnssNumber = cnss.trim(), rib = rib.trim(),
                    phone = phone.trim(), address = address.trim(), active = active, exitDate = parseDate(exit),
                    qualificationLabel = qualif.trim(), statusLabel = statut.trim(), maritalStatus = marital, studentChildren = students.toIntOrNull() ?: 0,
                    infirmChildren = infirm.toIntOrNull() ?: 0, service = service.trim(), group = group.trim(), paymentMode = payMode.trim(),
                    hourlyRate = parseAmount(hourly), rating = rating.trim()))
            }) onClose()
    }) {
        Field("Matricule", mat, { mat = it }); Field("Nom", nom, { nom = it }); Field("Prénom", prenom, { prenom = it })
        Field("N° CIN", cin, { cin = it }, number = true); Field("Date de naissance (AAAA-MM-JJ)", birth, { birth = it })
        Field("Date d'embauche (AAAA-MM-JJ)", hire, { hire = it })
        Dropdown("Contrat", ContractType.entries, contract, { it.label }, { contract = it })
        Field("Fin de contrat (si CDD)", end, { end = it }); Field("Fin de période d'essai", trial, { trial = it })
        Dropdown("Régime horaire", WorkRegime.entries, regime, { it.label }, { regime = it })
        Dropdown("Équipe", listOf<String?>(null) + teams.map { it.id }, team, { id -> teams.firstOrNull { it.id == id }?.label ?: "Aucune" }, { team = it })
        Dropdown("Département", listOf<String?>(null) + depts.map { it.id }, dept, { id -> depts.firstOrNull { it.id == id }?.label ?: "Aucun" }, { dept = it })
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Chef de famille", Modifier.weight(1f)); Switch(head, { head = it }) }
        Dropdown("Situation familiale", tn.smartrh.core.employee.MaritalStatus.entries, marital, { it.label.ifBlank { "Non renseignée" } }, { marital = it })
        Field("Enfants à charge", kids, { kids = it }, number = true)
        Field("dont enfants étudiants", students, { students = it }, number = true); Field("dont enfants infirmes", infirm, { infirm = it }, number = true)
        Text("Bulletin de paie", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Field("Qualification imprimée (ex. MAINTENANCIER)", qualif, { qualif = it }); Field("Statut (ex. Titulaire)", statut, { statut = it })
        Field("Service", service, { service = it }); Field("Groupe", group, { group = it }); Field("Mode de paiement", payMode, { payMode = it })
        Field("Taux horaire contractuel (vide = grille)", hourly, { hourly = it }, number = true); Field("Notation agent (Not.Ag)", rating, { rating = it })
        Field("N° CNSS", cnss, { cnss = it }); Field("RIB", rib, { rib = it }); Field("Téléphone", phone, { phone = it }); Field("Adresse", address, { address = it })
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Actif", Modifier.weight(1f)); Switch(active, { active = it }) }
        if (!active) Field("Date de sortie", exit, { exit = it })
    }
}

@Composable
fun EmployeeDetailScreen(state: AppState, id: String) {
    val ctx = LocalContext.current
    val e = remember(state.tick) { state.hr.employee(id) } ?: return Text("Employé introuvable")
    var edit by remember { mutableStateOf(false) }
    var career by remember { mutableStateOf(false) }
    var docType by remember { mutableStateOf<DocType?>(null) }
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    var presence by remember { mutableStateOf(false) }

    fun storeDocument(bytes: ByteArray, name: String, mime: String, ocr: String) = state.act("Document classé") {
        val d = state.hr.addDocument(state.me, e.id, name, mime, bytes, ocr, docType)
        state.app.vault.put(d.id, bytes)
        state.message = "Document classé : ${d.type.label}" + if (d.autoClassified) " (confiance ${(d.confidence * 100).toInt()} %)" else ""
    }

    fun ocrThenStore(uri: Uri, name: String, mime: String) {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
        if (mime.startsWith("image/")) {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromFilePath(ctx, uri))
                .addOnSuccessListener { storeDocument(bytes, name, mime, it.text) }
                .addOnFailureListener { storeDocument(bytes, name, mime, "") }
        } else storeDocument(bytes, name, mime, name)
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingCamera
        if (ok && u != null) ocrThenStore(u, "scan_${System.currentTimeMillis()}.jpg", "image/jpeg")
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) ocrThenStore(u, u.lastPathSegment ?: "document", ctx.contentResolver.getType(u) ?: "application/octet-stream")
    }

    val today = LocalDate.now()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("${e.matricule} — ${e.fullName}", actions = { if (state.can(Permission.GERER_EMPLOYES)) SmallButton("Modifier") { edit = true } }) {
                KeyValue("CIN", e.cin.ifBlank { "—" }); KeyValue("Contrat", e.contractType.label + (e.contractEnd?.let { " jusqu'au $it" } ?: ""))
                KeyValue("Embauche", "${e.hireDate} (${e.seniority(today).years} an(s) ${e.seniority(today).months} mois)")
                KeyValue("Régime", e.regime.label); KeyValue("Équipe", state.hr.teams().firstOrNull { it.id == e.teamId }?.label ?: "—")
                KeyValue("Situation", "${if (e.headOfFamily) "Chef de famille" else "—"}, ${e.dependentChildren} enfant(s)")
                KeyValue("N° CNSS", e.cnssNumber.ifBlank { "—" })
            }
        }
        item {
            val pos = state.hr.positionAt(e, today, allowDraft = true)
            Section("Carrière et grille", actions = { if (state.can(Permission.GERER_GRILLE)) SmallButton("Événement") { career = true } }) {
                if (pos != null && state.can(Permission.VOIR_SALAIRES)) {
                    KeyValue("Position actuelle", state.hr.grid().echelonLabel(pos.assignment.echelonId), bold = true)
                    KeyValue("Salaire de base", pos.baseSalary?.let { Money.format(it) + " DT" } ?: "non défini (${pos.gridVersionLabel ?: "aucune grille"})")
                }
                state.hr.careerOf(e.id).reversed().forEach { a ->
                    Text("${a.from} — ${a.type.label} : ${state.hr.grid().echelonLabel(a.echelonId)} · ${state.hr.grid().titles.firstOrNull { it.id == a.titleId }?.label ?: ""}" +
                        (if (a.individualSupplement.signum() > 0) " (+${Money.format(a.individualSupplement)})" else "") + (if (a.decisionRef.isNotBlank()) " [${a.decisionRef}]" else ""), fontSize = 13.sp)
                }
            }
        }
        item {
            val b = state.hr.leaveBalance(e, today.year)
            Section("Congés ${today.year}") {
                KeyValue("Acquis", b.acquired.toPlainString() + " j"); KeyValue("Report", b.carriedOver.toPlainString() + " j")
                KeyValue("Pris", b.taken.toPlainString() + " j"); KeyValue("En attente", b.pending.toPlainString() + " j"); KeyValue("Solde", b.remaining.toPlainString() + " j", bold = true)
            }
        }
        if (state.can(Permission.VOIR_SALAIRES)) item {
            Section("Bulletins de paie") {
                state.hr.allPayslips().filter { it.employeeId == e.id }.sortedByDescending { it.month }.take(24).forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable { state.go(Route.PayslipDetail(p.id)) }.padding(vertical = 3.dp)) {
                        Text(monthLabel(p.month), Modifier.weight(1f)); Text("${Money.format(p.netToPay)} DT  ", fontWeight = FontWeight.Bold); Badge(p.status.label, if (p.status.name == "SIMULATION") Warn else Ok)
                    }
                }
            }
        }
        if (state.can(Permission.EXPORTER)) item {
            Section("Documents à générer") {
                Row {
                    SmallButton("Attestation de travail") { state.act { state.app.vault.open("attestation_travail_${e.matricule}.pdf", state.hr.attestationTravail(state.me, e), "application/pdf") } }
                    SmallButton("Attestation de salaire") { state.act { state.app.vault.open("attestation_salaire_${e.matricule}.pdf", state.hr.attestationSalaire(state.me, e), "application/pdf") } }
                }
                SmallButton("Certificat de présence") { presence = true }
            }
        }
        if (state.can(Permission.GERER_DOCUMENTS)) item {
            Section("Dossier numérique") {
                Dropdown("Type (laisser « automatique » pour le classement par IA)", listOf<DocType?>(null) + DocType.entries, docType, { it?.label ?: "Automatique" }, { docType = it })
                Row {
                    SmallButton("Scanner (caméra)") { val (_, uri) = state.app.vault.cameraTarget(); pendingCamera = uri; camera.launch(uri) }
                    SmallButton("Importer un fichier") { picker.launch("*/*") }
                }
                state.hr.documents(e.id).forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { state.app.vault.get(d.id)?.let { state.app.vault.open(d.fileName, it, d.mimeType) } }.padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${d.type.label} — ${d.title}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${d.addedAt.toLocalDate()} · ${d.fileName} · ${d.sizeBytes / 1024} Ko" + if (d.autoClassified) " · auto ${(d.confidence * 100).toInt()} %" else "", fontSize = 11.sp, color = Color.Gray)
                        }
                        if (d.confidential) Badge("Confidentiel", Danger)
                    }
                }
            }
        }
    }
    if (edit) EmployeeForm(state, e) { edit = false }
    if (career) CareerDialog(state, e) { career = false }
    if (presence) {
        var from by remember { mutableStateOf(today.withDayOfMonth(1).minusMonths(1).toString()) }
        var to by remember { mutableStateOf(today.toString()) }
        FormDialog("Certificat de présence", { presence = false }, {
            val f = parseDate(from); val t = parseDate(to)
            if (f != null && t != null && state.act { state.app.vault.open("certificat_presence_${e.matricule}.pdf", state.hr.certificatPresence(state.me, e, f, t), "application/pdf") }) presence = false
        }, "Générer") { Field("Du (AAAA-MM-JJ)", from, { from = it }); Field("Au (AAAA-MM-JJ)", to, { to = it }) }
    }
}

@Composable
fun CareerDialog(state: AppState, e: Employee, onClose: () -> Unit) {
    val g = state.hr.grid()
    var type by remember { mutableStateOf(if (state.hr.careerOf(e.id).isEmpty()) CareerEventType.EMBAUCHE else CareerEventType.AVANCEMENT_ECHELON) }
    var date by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()) }
    var cat by remember { mutableStateOf(g.categories.firstOrNull()) }
    var title by remember { mutableStateOf<tn.smartrh.core.grid.JobTitle?>(null) }
    var qual by remember { mutableStateOf<tn.smartrh.core.grid.Qualification?>(null) }
    var ech by remember { mutableStateOf<tn.smartrh.core.grid.Echelon?>(null) }
    var supp by remember { mutableStateOf("0") }
    var ref by remember { mutableStateOf("") }
    FormDialog("Événement de carrière — ${e.fullName}", onClose, {
        val d = parseDate(date)
        if (d == null || cat == null || title == null || qual == null || ech == null) state.message = "Compléter tous les champs."
        else if (state.act("Carrière mise à jour") {
                state.hr.recordCareerEvent(state.me, Assignment(employeeId = e.id, from = d, type = type, categoryId = cat!!.id, titleId = title!!.id,
                    qualificationId = qual!!.id, echelonId = ech!!.id, individualSupplement = parseAmount(supp) ?: Money.ZERO, decisionRef = ref))
            }) onClose()
    }) {
        if (g.categories.isEmpty()) Hint("La grille est vide : créez d'abord catégories, titres, qualifications et échelons.", Danger)
        Dropdown("Type d'événement", CareerEventType.entries, type, { it.label }, { type = it })
        Field("Date d'effet (AAAA-MM-JJ)", date, { date = it })
        Dropdown("Catégorie", g.categories, cat, { it.label }, { cat = it; title = null; qual = null; ech = null })
        Dropdown("Titre / fonction", g.titles.filter { it.categoryId == cat?.id }, title, { it.label }, { title = it })
        Dropdown("Qualification", g.qualifications.filter { it.categoryId == cat?.id }.sortedBy { it.order }, qual, { "${it.code} — ${it.label}" }, { qual = it; ech = null })
        Dropdown("Échelon", g.echelons.filter { it.qualificationId == qual?.id }.sortedBy { it.number }, ech, { "Échelon ${it.label ?: it.number}" }, { ech = it })
        Field("Complément individuel mensuel (DT)", supp, { supp = it }, number = true)
        Field("Référence de la décision", ref, { ref = it })
    }
}
