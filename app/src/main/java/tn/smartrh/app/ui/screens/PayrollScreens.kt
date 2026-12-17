package tn.smartrh.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tn.smartrh.app.ui.AppState
import tn.smartrh.app.ui.Route
import tn.smartrh.app.ui.components.*
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.finance.Advance
import tn.smartrh.core.finance.FinanceStatus
import tn.smartrh.core.finance.Loan
import tn.smartrh.core.leave.LeaveRequest
import tn.smartrh.core.leave.LeaveStatus
import tn.smartrh.core.leave.LeaveType
import tn.smartrh.core.payroll.ItemCategory
import tn.smartrh.core.payroll.LineKind
import tn.smartrh.core.payroll.PayItem
import tn.smartrh.core.payroll.PayslipComparison
import tn.smartrh.core.payroll.PayslipStatus
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.Money
import java.time.LocalDate
import java.time.LocalTime

// =============================================================== PAIE
@Composable
fun PayrollScreen(state: AppState) {
    val month = state.month
    val slips = remember(state.tick, month) { state.hr.payslips(month) }
    val emps = remember(state.tick, month) { state.hr.payableEmployees(month) }
    val closed = remember(state.tick, month) { state.hr.payroll.isClosed(month) }
    var items by remember { mutableStateOf<Employee?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    var resim by remember { mutableStateOf<List<PayslipComparison>?>(null) }
    var vars by remember { mutableStateOf<Employee?>(null) }
    val profile = remember(state.tick) { state.hr.payrollProfile() }
    Column(Modifier.fillMaxSize()) {
        MonthSelector(month) { state.month = it }
        LazyColumn(Modifier.weight(1f)) {
            item {
                Section("Période ${monthLabel(month)}", actions = { Badge(if (closed) "Clôturée" else "Ouverte", if (closed) Navy else Ok) }) {
                    Hint(profile?.let { "Moteur : profil de rubriques « ${it.label} » (${it.ref}). « Variables » : heures, primes du mois, prorata." }
                        ?: "Moteur : standard (grille + règles). Profil de rubriques : Paramètres › Paie.")
                    KeyValue("Salariés à payer", emps.size.toString())
                    KeyValue("Bulletins simulés / validés", "${slips.count { it.status == PayslipStatus.SIMULATION }} / ${slips.count { it.status != PayslipStatus.SIMULATION }}")
                    KeyValue("Masse brute", Money.format(slips.fold(Money.ZERO) { a, p -> a + p.gross }) + " DT")
                    KeyValue("Net à payer", Money.format(slips.fold(Money.ZERO) { a, p -> a + p.netToPay }) + " DT", bold = true)
                    if (!closed) Row {
                        SmallButton("Simuler tous") { state.act("Simulation enregistrée") { state.hr.simulateAndSaveAll(state.me, month) } }
                        if (state.can(Permission.VALIDER_PAIE)) SmallButton("Valider tous") {
                            val errors = mutableListOf<String>()
                            emps.filter { e -> slips.none { it.employeeId == e.id && it.status != PayslipStatus.SIMULATION } }.forEach { e ->
                                try { state.hr.validatePayslip(state.me, e, month) } catch (x: Exception) { errors += "${e.fullName} : ${x.message}" }
                            }
                            state.refresh(); state.message = if (errors.isEmpty()) "Tous les bulletins sont validés" else "${errors.size} bulletin(s) non validé(s) :\n" + errors.joinToString("\n").take(600)
                        }
                    }
                    Row {
                        if (!closed && state.can(Permission.CLOTURER_PERIODE)) SmallButton("Clôturer la période") { confirmClose = true }
                        if (closed) SmallButton("Recalcul de contrôle (simulation)") { state.act { resim = state.hr.resimulateMonth(state.me, month) } }
                        if (closed) SmallButton("Vérifier l'intégrité") {
                            val bad = state.hr.payroll.verifyClosed(month)
                            state.message = if (bad.isEmpty()) "Intégrité vérifiée : aucun bulletin altéré." else bad.joinToString("\n")
                        }
                    }
                }
            }
            items(emps) { e ->
                val p = slips.firstOrNull { it.employeeId == e.id }
                Row(Modifier.fillMaxWidth().clickable(enabled = p != null) { p?.let { state.go(Route.PayslipDetail(it.id)) } }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.matricule} — ${e.fullName}", fontWeight = FontWeight.Bold)
                        Text(p?.let { "Brut ${Money.format(it.gross)} · Net à payer ${Money.format(it.netToPay)}" } ?: "Non calculé", fontSize = 12.sp, color = Color.Gray)
                        p?.warnings?.count { it.blocking }?.takeIf { it > 0 }?.let { Text("$it anomalie(s) bloquante(s)", color = Danger, fontSize = 12.sp) }
                    }
                    if (p != null) Badge(p.status.label, when (p.status) { PayslipStatus.SIMULATION -> Warn; PayslipStatus.VALIDE -> Ok; PayslipStatus.CLOTURE -> Navy })
                    if (!closed && profile != null) SmallButton("Variables") { vars = e }
                    if (!closed) SmallButton("Éléments") { items = e }
                }
                HorizontalDivider()
            }
        }
    }
    if (confirmClose) ConfirmDialog("Clôturer ${monthLabel(month)} ?", "Tous les bulletins doivent être validés. Après clôture, aucun bulletin, pointage ou élément de paie de ce mois ne pourra être modifié. Les empreintes seront scellées.",
        { state.act("Période clôturée et verrouillée") { state.hr.closePeriod(state.me, month) } }, { confirmClose = false }, "Clôturer")
    items?.let { e -> ItemsDialog(state, e) { items = null } }
    vars?.let { e -> VariablesDialog(state, e) { vars = null } }
    resim?.let { list ->
        FormDialog("Recalcul de contrôle — ${monthLabel(month)}", { resim = null }, { resim = null }, "Fermer") {
            Hint("Simulation avec les règles actuelles. Les bulletins clôturés ne sont pas modifiés.")
            list.forEach { c -> Text(c.a.employeeName, fontWeight = FontWeight.Bold); c.explanations.forEach { Text("• $it", fontSize = 12.sp) } }
        }
    }
}

@Composable
private fun ItemsDialog(state: AppState, e: Employee, onClose: () -> Unit) {
    val list = remember { mutableStateListOf<PayItem>().apply { addAll(state.hr.monthlyItems(e.id, state.month)) } }
    var label by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(ItemCategory.PRIME) }; var cot by remember { mutableStateOf(true) }; var imp by remember { mutableStateOf(true) }
    FormDialog("Primes, indemnités, retenues — ${e.fullName}", onClose, { if (state.act("Éléments enregistrés") { state.hr.saveMonthlyItems(state.me, e.id, state.month, list.toList()) }) onClose() }) {
        list.forEachIndexed { i, it ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${it.category.label} : ${it.label} = ${Money.format(it.amount)}${if (!it.cotisable) " · non cotisable" else ""}${if (!it.imposable) " · non imposable" else ""}", Modifier.weight(1f), fontSize = 13.sp)
                SmallButton("Retirer") { list.removeAt(i) }
            }
        }
        HorizontalDivider()
        Dropdown("Nature", ItemCategory.entries, cat, { it.label }, { cat = it })
        Field("Libellé", label, { label = it }); Field("Montant (DT)", amount, { amount = it }, number = true)
        if (cat != ItemCategory.RETENUE) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Soumis CNSS", Modifier.weight(1f)); Switch(cot, { cot = it }) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Imposable", Modifier.weight(1f)); Switch(imp, { imp = it }) }
            Hint("Le régime social et fiscal de chaque indemnité doit être vérifié (texte ou convention).")
        }
        SmallButton("Ajouter") {
            val a = parseAmount(amount)
            if (label.isBlank() || a == null) state.message = "Libellé et montant requis"
            else { list.add(PayItem(label.uppercase().replace(' ', '_').take(20), label, a, cot, imp, cat)); label = ""; amount = "" }
        }
    }
}

@Composable
fun PayslipDetailScreen(state: AppState, id: String) {
    val p = remember(state.tick) { state.hr.allPayslips().firstOrNull { it.id == id } } ?: return Text("Bulletin introuvable")
    val e = state.hr.employee(p.employeeId)
    val prev = remember(state.tick) { state.hr.allPayslips().filter { it.employeeId == p.employeeId && it.month == p.month.minusMonths(1) }.maxByOrNull { it.computedAt } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("${p.employeeName} — ${monthLabel(p.month)}", actions = { Badge(p.status.label, if (p.status == PayslipStatus.SIMULATION) Warn else Ok) }) {
                Text(p.positionLabel, fontSize = 13.sp); Text(p.regimeLabel + " · ancienneté ${p.seniorityYears} an(s)", fontSize = 13.sp, color = Color.Gray)
                Row {
                    SmallButton("PDF") { state.act { state.app.vault.open("bulletin_${p.matricule}_${p.month}.pdf", state.hr.payslipPdf(state.me, p), "application/pdf") } }
                    val other = if ((state.hr.payrollProfile()?.bulletinModel ?: tn.smartrh.core.payroll.profile.BulletinModel.STANDARD) == tn.smartrh.core.payroll.profile.BulletinModel.STANDARD)
                        tn.smartrh.core.payroll.profile.BulletinModel.INDUSTRIEL else tn.smartrh.core.payroll.profile.BulletinModel.STANDARD
                    if (e != null) SmallButton(if (other == tn.smartrh.core.payroll.profile.BulletinModel.INDUSTRIEL) "PDF industriel" else "PDF standard") {
                        state.act { state.app.vault.open("bulletin_${p.matricule}_${p.month}_${other.name.lowercase()}.pdf", state.hr.payslipPdf(state.me, p, other), "application/pdf") }
                    }
                    SmallButton("Partager") { state.act { state.app.vault.share("bulletin_${p.matricule}_${p.month}.pdf", state.hr.payslipPdf(state.me, p), "application/pdf") } }
                    if (prev != null) SmallButton("Comparer M-1") { state.go(Route.Compare(prev.id, p.id)) }
                }
                Row {
                    if (p.status == PayslipStatus.SIMULATION && e != null && state.can(Permission.VALIDER_PAIE))
                        SmallButton("Valider") { state.act("Bulletin validé") { state.hr.validatePayslip(state.me, e, p.month) }; state.back() }
                    if (p.status == PayslipStatus.VALIDE && state.can(Permission.VALIDER_PAIE))
                        SmallButton("Annuler la validation") { state.act("Validation annulée") { state.hr.payroll.unvalidate(state.me, p.id, "Annulation depuis l'application") } }
                }
            }
        }
        if (p.warnings.isNotEmpty()) item {
            Section("Points d'attention") { p.warnings.forEach { Text((if (it.blocking) "⛔ " else "⚠ ") + it.message, color = if (it.blocking) Danger else Warn, fontSize = 13.sp) } }
        }
        item {
            Section("Détail du calcul") {
                p.lines.forEach { l ->
                    Column(Modifier.padding(vertical = 3.dp)) {
                        Row {
                            Text(l.label, Modifier.weight(1f), fontWeight = if (l.kind == LineKind.TOTAL) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                            Text((if (l.kind == LineKind.RETENUE_SALARIALE || l.kind == LineKind.RETENUE_DIVERSE) "− " else "") + Money.format(l.amount),
                                fontWeight = if (l.kind == LineKind.TOTAL) FontWeight.Bold else FontWeight.Normal,
                                color = when (l.kind) { LineKind.INFO -> Color.Gray; LineKind.PATRONAL -> Navy; LineKind.RETENUE_SALARIALE, LineKind.RETENUE_DIVERSE -> Danger; else -> Color.Black })
                        }
                        if (l.explanation.isNotBlank()) Text(l.explanation + (l.ruleRef?.let { "  [$it]" } ?: ""), fontSize = 11.sp, color = Color.Gray)
                    }
                    if (l.kind == LineKind.TOTAL) HorizontalDivider()
                }
            }
        }
        item {
            Section("Explication") { Text(state.hr.assistant(state.me).explainPayslip(p), fontSize = 13.sp) }
        }
    }
}

@Composable
fun CompareScreen(state: AppState, aId: String, bId: String) {
    val all = remember(state.tick) { state.hr.allPayslips() }
    val a = all.firstOrNull { it.id == aId }; val b = all.firstOrNull { it.id == bId }
    if (a == null || b == null) { Text("Bulletins introuvables"); return }
    val c = remember(a, b) { state.hr.compare(a, b) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Section("Explications automatiques") { c.explanations.forEach { Text("• $it", fontSize = 13.sp) } } }
        item {
            Section("${monthLabel(a.month)} → ${monthLabel(b.month)}") {
                c.diffs.forEach { d -> Row { Text(d.label, Modifier.weight(1f), fontSize = 13.sp); Text("${Money.format(d.before)} → ${Money.format(d.after)}", fontSize = 13.sp)
                    Text("  ${if (d.delta.signum() >= 0) "+" else ""}${Money.format(d.delta)}", fontSize = 13.sp, color = if (d.delta.signum() >= 0) Ok else Danger) } }
            }
        }
    }
}

// =============================================================== CONGÉS
@Composable
fun LeavesScreen(state: AppState) {
    val list = remember(state.tick) { state.hr.leaves() }
    val names = remember(state.tick) { state.hr.employees().associate { it.id to it.fullName } }
    var show by remember { mutableStateOf(false) }
    var refuse by remember { mutableStateOf<LeaveRequest?>(null) }
    var comment by remember { mutableStateOf("") }
    val canDecide = state.can(Permission.VALIDER_CONGE_RESPONSABLE) || state.can(Permission.VALIDER_CONGE_RH)
    val visible = if (canDecide || state.can(Permission.GERER_EMPLOYES)) list else list.filter { it.employeeId == state.me.employeeId }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            state.me.employeeId?.let { id -> state.hr.employee(id) }?.let { me ->
                val b = state.hr.leaveBalance(me, LocalDate.now().year)
                Section("Mon solde ${b.year}") { KeyValue("Solde disponible", "${b.remaining.toPlainString()} j", bold = true); KeyValue("En attente", "${b.pending.toPlainString()} j") }
            }
            Button(onClick = { show = true }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Nouvelle demande") }
        }
        items(visible) { r ->
            Section("${names[r.employeeId] ?: r.employeeId} — ${r.type.label}", actions = { Badge(r.status.label, when (r.status) { LeaveStatus.APPROUVEE -> Ok; LeaveStatus.REFUSEE, LeaveStatus.ANNULEE -> Color.Gray; else -> Warn }) }) {
                KeyValue("Période", "${r.from} → ${r.to}" + (if (r.type.inHours) " (${r.startTime}–${r.endTime})" else " · ${state.hr.leaveService().countDays(r).toPlainString()} j ouvrable(s)"))
                if (r.reason.isNotBlank()) Text("Motif : ${r.reason}", fontSize = 13.sp)
                KeyValue("Rémunéré", if (r.paid) "Oui" else "Non")
                r.decisions.forEach { Hint("${it.at.toLocalDate()} ${it.byName} : ${it.status.label}${if (it.comment.isNotBlank()) " — ${it.comment}" else ""}") }
                if (canDecide && (r.status == LeaveStatus.DEMANDEE || r.status == LeaveStatus.VALIDEE_RESPONSABLE) && r.employeeId != state.me.employeeId) Row {
                    SmallButton("Valider") { state.act("Décision enregistrée") { state.hr.decideLeave(state.me, r.id, true, "") } }
                    SmallButton("Refuser") { refuse = r; comment = "" }
                }
            }
        }
    }
    refuse?.let { r -> FormDialog("Refuser la demande", { refuse = null }, { if (state.act("Demande refusée") { state.hr.decideLeave(state.me, r.id, false, comment) }) refuse = null }, "Refuser") { Field("Motif", comment, { comment = it }) } }
    if (show) {
        val emps = remember { if (state.can(Permission.VALIDER_CONGE_RESPONSABLE)) state.hr.employees().filter { it.active } else state.hr.employees().filter { it.id == state.me.employeeId } }
        var e by remember { mutableStateOf(emps.firstOrNull { it.id == state.me.employeeId } ?: emps.firstOrNull()) }
        var type by remember { mutableStateOf(LeaveType.CONGE_ANNUEL) }
        var from by remember { mutableStateOf(LocalDate.now().plusDays(1).toString()) }; var to by remember { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
        var st by remember { mutableStateOf("10:00") }; var en by remember { mutableStateOf("12:00") }; var reason by remember { mutableStateOf("") }
        FormDialog("Demande de congé / absence", { show = false }, {
            val f = parseDate(from); val t = parseDate(to)
            if (e == null || f == null || t == null) state.message = "Compléter les champs"
            else if (state.act("Demande envoyée") { state.hr.submitLeave(state.me, LeaveRequest(employeeId = e!!.id, type = type, from = f, to = t,
                    startTime = if (type.inHours) runCatching { LocalTime.parse(st) }.getOrNull() else null,
                    endTime = if (type.inHours) runCatching { LocalTime.parse(en) }.getOrNull() else null, reason = reason)) }) show = false
        }, "Envoyer") {
            Dropdown("Employé", emps, e, { it.fullName }, { e = it })
            Dropdown("Type", LeaveType.entries, type, { it.label }, { type = it })
            Field("Du (AAAA-MM-JJ)", from, { from = it }); Field("Au (AAAA-MM-JJ)", to, { to = it })
            if (type.inHours) { Field("Heure de début (HH:MM)", st, { st = it }); Field("Heure de fin (HH:MM)", en, { en = it }) }
            Field("Motif", reason, { reason = it })
        }
    }
}

// =============================================================== AVANCES ET PRÊTS
@Composable
fun FinanceScreen(state: AppState) {
    val adv = remember(state.tick) { state.hr.advances().sortedByDescending { it.date } }
    val loans = remember(state.tick) { state.hr.loans().sortedByDescending { it.grantDate } }
    val names = remember(state.tick) { state.hr.employees().associate { it.id to it.fullName } }
    var newAdv by remember { mutableStateOf(false) }; var newLoan by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Row(Modifier.padding(8.dp)) { SmallButton("Nouvelle avance") { newAdv = true }; SmallButton("Nouveau prêt") { newLoan = true } } }
        item { Text("Avances sur salaire", fontWeight = FontWeight.Bold, color = Navy, modifier = Modifier.padding(start = 14.dp)) }
        items(adv) { a ->
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("${names[a.employeeId]} — ${Money.format(a.amount)} DT", fontWeight = FontWeight.Bold); Text("Retenue sur ${monthLabel(a.deductionMonth)} · ${a.status.label}", fontSize = 12.sp) }
                if (a.status == FinanceStatus.DEMANDEE) { SmallButton("Accorder") { state.act("Avance accordée") { state.hr.saveAdvance(state.me, a, true) } }; SmallButton("Refuser") { state.act("Refusée") { state.hr.saveAdvance(state.me, a, false) } } }
            }
        }
        item { Text("Prêts au personnel", fontWeight = FontWeight.Bold, color = Navy, modifier = Modifier.padding(start = 14.dp, top = 10.dp)) }
        items(loans) { l ->
            Section("${names[l.employeeId]} — ${Money.format(l.principal)} DT", actions = { Badge(l.status.label, if (l.status == FinanceStatus.ACCORDEE) Ok else Warn) }) {
                KeyValue("Mensualités", "${l.installmentsCount} à partir de ${monthLabel(l.firstMonth)}"); KeyValue("Restant dû", Money.format(l.remaining) + " DT", bold = true)
                l.schedule.forEach { Text("${monthLabel(it.month)} : ${Money.format(it.amount)}${if (it.paid) " ✓" else ""}", fontSize = 12.sp) }
                if (l.status == FinanceStatus.DEMANDEE) Row { SmallButton("Accorder") { state.act("Prêt accordé") { state.hr.saveLoan(state.me, l, true) } }; SmallButton("Refuser") { state.act("Refusé") { state.hr.saveLoan(state.me, l, false) } } }
            }
        }
    }
    val emps = state.hr.employees().filter { it.active }
    if (newAdv) {
        var e by remember { mutableStateOf(emps.firstOrNull()) }; var amt by remember { mutableStateOf("") }
        FormDialog("Avance sur salaire", { newAdv = false }, {
            val a = parseAmount(amt)
            if (e == null || a == null) state.message = "Compléter" else if (state.act("Avance enregistrée") { state.hr.saveAdvance(state.me, Advance(employeeId = e!!.id, date = LocalDate.now(), amount = a, deductionMonth = state.month)) }) newAdv = false
        }) { Dropdown("Employé", emps, e, { it.fullName }, { e = it }); Field("Montant (DT)", amt, { amt = it }, number = true); Hint("Retenue sur la paie de ${monthLabel(state.month)}") }
    }
    if (newLoan) {
        var e by remember { mutableStateOf(emps.firstOrNull()) }; var amt by remember { mutableStateOf("") }; var n by remember { mutableStateOf("10") }
        var lbl by remember { mutableStateOf("Prêt au personnel") }; var code by remember { mutableStateOf("") }; var first by remember { mutableStateOf(state.month.plusMonths(1).toString()) }
        FormDialog("Prêt au personnel", { newLoan = false }, {
            val a = parseAmount(amt); val k = n.toIntOrNull()
            if (e == null || a == null || k == null) state.message = "Compléter" else if (state.act("Prêt enregistré") { state.hr.saveLoan(state.me, Loan(employeeId = e!!.id, label = lbl.trim().ifBlank { "Prêt au personnel" }, grantDate = LocalDate.now(), principal = a,
                firstMonth = runCatching { java.time.YearMonth.parse(first.trim()) }.getOrDefault(state.month.plusMonths(1)), installmentsCount = k, printCode = code.trim())) }) newLoan = false
        }) { Dropdown("Employé", emps, e, { it.fullName }, { e = it }); Field("Libellé sur le bulletin (ex. Ret Tunisie Télecom)", lbl, { lbl = it })
            Field("Code imprimé (ex. 02)", code, { code = it }); Field("Montant (DT)", amt, { amt = it }, number = true); Field("Nombre de mensualités", n, { n = it }, number = true)
            Field("Première retenue (AAAA-MM)", first, { first = it }) }
    }
}
