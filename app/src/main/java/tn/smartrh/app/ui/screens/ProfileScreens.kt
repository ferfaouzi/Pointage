package tn.smartrh.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import tn.smartrh.core.payroll.YearCumuls
import tn.smartrh.core.payroll.conformity.RefColumn
import tn.smartrh.core.payroll.conformity.ReferenceLine
import tn.smartrh.core.payroll.conformity.ReferencePayslip
import tn.smartrh.core.payroll.conformity.RowStatus
import tn.smartrh.core.payroll.profile.BulletinModel
import tn.smartrh.core.payroll.profile.CalcMode
import tn.smartrh.core.payroll.profile.CumulReprise
import tn.smartrh.core.payroll.profile.HourSource
import tn.smartrh.core.payroll.profile.IrppMethod
import tn.smartrh.core.payroll.profile.MonthlyVariables
import tn.smartrh.core.payroll.profile.ObservedProfile
import tn.smartrh.core.payroll.profile.PayrollProfile
import tn.smartrh.core.payroll.profile.RubriqueDef
import tn.smartrh.core.payroll.profile.RubriqueNature
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import java.math.BigDecimal
import java.time.YearMonth

private fun BigDecimal?.s() = this?.stripTrailingZeros()?.toPlainString() ?: ""

// =============================================================== VARIABLES MENSUELLES (profil de rubriques)
@Composable
fun VariablesDialog(state: AppState, e: Employee, onClose: () -> Unit) {
    val profile = state.hr.payrollProfile() ?: return
    val month = state.month
    val v0 = remember { state.hr.variables(e.id, month) ?: MonthlyVariables("", e.id, month.toString()) }
    val qty = remember { mutableStateMapOf<String, String>().apply { v0.quantities.forEach { (k, v) -> put(k, v.s()) } } }
    val amt = remember { mutableStateMapOf<String, String>().apply { v0.amounts.forEach { (k, v) -> put(k, v.s()) } } }
    var num by remember { mutableStateOf(v0.prorataNumerator.s()) }; var den by remember { mutableStateOf(v0.prorataDenominator.s()) }
    var irpp by remember { mutableStateOf(v0.irppOverride.s()) }; var css by remember { mutableStateOf(v0.cssOverride.s()) }
    var reason by remember { mutableStateOf(v0.overrideReason) }; var leave by remember { mutableStateOf(v0.leaveBalanceOverride.s()) }
    FormDialog("Variables de ${monthLabel(month)} — ${e.fullName}", onClose, {
        val v = v0.copy(
            quantities = qty.filterValues { it.isNotBlank() }.mapNotNull { (k, s) -> parseAmount(s)?.let { k to it } }.toMap(),
            amounts = amt.filterValues { it.isNotBlank() }.mapNotNull { (k, s) -> parseAmount(s)?.let { k to it } }.toMap(),
            prorataNumerator = parseAmount(num), prorataDenominator = parseAmount(den), irppOverride = parseAmount(irpp), cssOverride = parseAmount(css),
            overrideReason = reason.trim(), leaveBalanceOverride = parseAmount(leave),
        )
        if (state.act("Variables enregistrées") { state.hr.saveVariables(state.me, v) }) onClose()
    }) {
        Hint("Laisser vide = valeur calculée (pointage, congés, montant fixe). Une quantité saisie remplace le pointage.")
        profile.active().forEach { r ->
            when (r.calc) {
                CalcMode.HEURES_X_TAUX -> Field("${r.label} — heures (${r.hourSource.label})", qty[r.code] ?: "", { qty[r.code] = it }, number = true)
                CalcMode.MONTANT_SAISI -> Field("${r.label} — montant (DT)", amt[r.code] ?: "", { amt[r.code] = it }, number = true)
                else -> Field("${r.label} — remplacer le montant fixe ${Money.format(r.fixedAmount ?: Money.ZERO)} (facultatif)", amt[r.code] ?: "", { amt[r.code] = it }, number = true)
            }
        }
        if (profile.rubriques.any { it.active && it.calc == CalcMode.MONTANT_FIXE_PRORATA }) Row {
            Field("Prorata : numérateur", num, { num = it }, Modifier.weight(1f).padding(end = 4.dp), number = true)
            Field("dénominateur", den, { den = it }, Modifier.weight(1f), number = true)
        }
        Field("Solde congé imprimé (facultatif)", leave, { leave = it }, number = true)
        HorizontalDivider()
        Text("Reprise d'IRPP / CSS (bulletins historiques uniquement)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row {
            Field("IRPP repris", irpp, { irpp = it }, Modifier.weight(1f).padding(end = 4.dp), number = true)
            Field("CSS reprise", css, { css = it }, Modifier.weight(1f), number = true)
        }
        Field("Justification (obligatoire en cas de reprise)", reason, { reason = it })
    }
}

// =============================================================== PROFIL DE PAIE (Paramètres › Paie)
@Composable
fun PayrollProfileTab(state: AppState) {
    val p = remember(state.tick) { state.hr.payrollProfile() }
    var edit by remember { mutableStateOf<RubriqueDef?>(null) }
    var editIsNew by remember { mutableStateOf(false) }
    var params by remember { mutableStateOf(false) }
    var reprise by remember { mutableStateOf(false) }
    val canEdit = state.can(Permission.MODIFIER_REGLES)
    Section("Moteur de paie") {
        if (p == null) {
            Hint("Moteur standard : salaire de base de la grille, majorations et primes issues de la bibliothèque de règles.")
            if (canEdit) SmallButton("Activer le profil reconstitué des bulletins de référence") {
                state.act("Profil activé : vérifiez les rubriques « à confirmer »") { state.hr.savePayrollProfile(state.me, ObservedProfile.profile(), "Activation du profil reconstitué") }
            }
        } else {
            KeyValue("Profil", "${p.label} (${p.ref})")
            KeyValue("Méthode IRPP", p.irppMethod.label + if (p.irppMethodConfirmed) "" else " — à confirmer")
            KeyValue("Heures mensuelles / jours ouvrables", "${p.monthlyHours.s().ifBlank { "règle légale" }} h / ${p.workingDays.s().ifBlank { "—" }} j")
            KeyValue("Seuil HS 2e taux (h/semaine)", p.overtimeTier1WeeklyHours.s().ifBlank { "à confirmer" })
            KeyValue("Modèle de bulletin", p.bulletinModel.label)
            if (p.source.isNotBlank()) Hint(p.source)
            if (canEdit) Row {
                SmallButton("Paramètres") { params = true }
                SmallButton("Nouvelle rubrique") { editIsNew = true; edit = RubriqueDef("", "", order = (p.rubriques.maxOfOrNull { it.order } ?: 0) + 10) }
                SmallButton("Revenir au moteur standard") { state.act("Moteur standard rétabli") { state.hr.disablePayrollProfile(state.me) } }
            }
            SmallButton("Reprise des cumuls de début d'année") { reprise = true }
        }
    }
    if (p != null) {
        Section("Rubriques (${p.rubriques.count { it.active }} actives)") {
            p.rubriques.sortedBy { it.order }.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
                        Text("${r.order} · ${r.label}${if (r.printCode.isNotBlank()) " (code ${r.printCode})" else ""}", fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            color = if (r.active) Color.Unspecified else Color.Gray)
                        Text("${r.nature.label} · ${r.calc.label}" + (r.percent?.let { " · ${it.s()} %" } ?: "") + (r.fixedAmount?.let { " · ${Money.format(it)} DT" } ?: "") +
                            (if (!r.cotisable) " · non CNSS" else "") + (if (!r.imposable) " · non imposable" else ""), fontSize = 12.sp)
                        if (!r.confirmed) Text("À confirmer" + (r.note.takeIf { it.isNotBlank() }?.let { " : $it" } ?: ""), fontSize = 11.sp, color = Warn)
                        if (r.source.isNotBlank()) Text("Source : ${r.source}", fontSize = 11.sp, color = Color.Gray)
                    }
                    if (canEdit) SmallButton("Modifier") { editIsNew = false; edit = r }
                }
                HorizontalDivider()
            }
        }
        Section("Historique du profil") { p.history.reversed().forEach { Text("v${it.version} · ${it.at} · ${it.by} — ${it.comment}", fontSize = 12.sp) } }
    }
    edit?.let { r0 -> RubriqueDialog(state, p!!, r0, editIsNew) { edit = null } }
    if (params && p != null) ProfileParamsDialog(state, p) { params = false }
    if (reprise) CumulRepriseDialog(state) { reprise = false }
}

@Composable
private fun RubriqueDialog(state: AppState, p: PayrollProfile, r0: RubriqueDef, isNew: Boolean, onClose: () -> Unit) {
    var code by remember { mutableStateOf(r0.code) }; var label by remember { mutableStateOf(r0.label) }; var printCode by remember { mutableStateOf(r0.printCode) }
    var nature by remember { mutableStateOf(r0.nature) }; var calc by remember { mutableStateOf(r0.calc) }; var src by remember { mutableStateOf(r0.hourSource) }
    var pct by remember { mutableStateOf(r0.percent.s()) }; var fixed by remember { mutableStateOf(r0.fixedAmount.s()) }
    var cot by remember { mutableStateOf(r0.cotisable) }; var imp by remember { mutableStateOf(r0.imposable) }; var order by remember { mutableStateOf(r0.order.toString()) }
    var active by remember { mutableStateOf(r0.active) }; var confirmed by remember { mutableStateOf(r0.confirmed) }
    var source by remember { mutableStateOf(r0.source) }; var note by remember { mutableStateOf(r0.note) }; var comment by remember { mutableStateOf("") }
    FormDialog(if (isNew) "Nouvelle rubrique" else "Rubrique ${r0.label}", onClose, {
        val r = RubriqueDef(code.trim().uppercase(), label.trim(), printCode.trim(), nature, calc, src, parseAmount(pct), parseAmount(fixed), cot, imp,
            order.toIntOrNull() ?: r0.order, active, source.trim(), confirmed, note.trim())
        val list = if (isNew) p.rubriques + r else p.rubriques.map { if (it.code == r0.code) r else it }
        if (state.act("Profil mis à jour (nouvelle version)") { state.hr.savePayrollProfile(state.me, p.copy(rubriques = list), comment.ifBlank { "Rubrique ${r.code}" }) }) onClose()
    }) {
        Field("Code interne (ex. HS25)", code, { code = it }); Field("Libellé imprimé", label, { label = it }); Field("Code imprimé (colonne quantité)", printCode, { printCode = it })
        Dropdown("Place dans le bulletin", RubriqueNature.entries, nature, { it.label }, { nature = it })
        Dropdown("Mode de calcul", CalcMode.entries, calc, { it.label }, { calc = it })
        if (calc == CalcMode.HEURES_X_TAUX) {
            Dropdown("Origine des heures", HourSource.entries, src, { it.label }, { src = it })
            Field("% du taux horaire (100, 50, 125, 150…)", pct, { pct = it }, number = true)
        }
        if (calc == CalcMode.MONTANT_FIXE || calc == CalcMode.MONTANT_FIXE_PRORATA) Field("Montant fixe (DT)", fixed, { fixed = it }, number = true)
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Soumis CNSS", Modifier.weight(1f)); Switch(cot, { cot = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Imposable", Modifier.weight(1f)); Switch(imp, { imp = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Active", Modifier.weight(1f)); Switch(active, { active = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Règle confirmée par l'entreprise", Modifier.weight(1f)); Switch(confirmed, { confirmed = it }) }
        Field("Ordre d'affichage", order, { order = it }, number = true)
        Field("Source (convention, note interne, bulletins…)", source, { source = it }); Field("Remarque", note, { note = it })
        Field("Motif de la modification", comment, { comment = it })
    }
}

@Composable
private fun ProfileParamsDialog(state: AppState, p: PayrollProfile, onClose: () -> Unit) {
    var label by remember { mutableStateOf(p.label) }; var method by remember { mutableStateOf(p.irppMethod) }; var methodOk by remember { mutableStateOf(p.irppMethodConfirmed) }
    var hours by remember { mutableStateOf(p.monthlyHours.s()) }; var days by remember { mutableStateOf(p.workingDays.s()) }; var hpd by remember { mutableStateOf(p.hoursPerDay.s()) }
    var tier by remember { mutableStateOf(p.overtimeTier1WeeklyHours.s()) }; var model by remember { mutableStateOf(p.bulletinModel) }; var comment by remember { mutableStateOf("") }
    FormDialog("Paramètres du profil", onClose, {
        val np = p.copy(label = label.trim(), irppMethod = method, irppMethodConfirmed = methodOk, monthlyHours = parseAmount(hours), workingDays = parseAmount(days),
            hoursPerDay = parseAmount(hpd), overtimeTier1WeeklyHours = parseAmount(tier), bulletinModel = model)
        if (state.act("Profil mis à jour (nouvelle version)") { state.hr.savePayrollProfile(state.me, np, comment.ifBlank { "Paramètres" }) }) onClose()
    }) {
        Field("Nom du profil", label, { label = it })
        Dropdown("Méthode IRPP / CSS", IrppMethod.entries, method, { it.label }, { method = it })
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Méthode confirmée par l'entreprise", Modifier.weight(1f)); Switch(methodOk, { methodOk = it }) }
        Field("Heures mensuelles (ex. 173,33 ; vide = règle légale)", hours, { hours = it }, number = true)
        Field("Jours ouvrables du mois (ex. 22)", days, { days = it }, number = true)
        Field("Heures par jour de congé (vide = heures / jours, tronqué)", hpd, { hpd = it }, number = true)
        Field("HS au 1er taux par semaine avant le 2e taux (vide = à confirmer)", tier, { tier = it }, number = true)
        Dropdown("Modèle de bulletin", BulletinModel.entries, model, { it.label }, { model = it })
        Field("Motif de la modification", comment, { comment = it })
    }
}

@Composable
private fun CumulRepriseDialog(state: AppState, onClose: () -> Unit) {
    val emps = remember { state.hr.employees() }
    var e by remember { mutableStateOf(emps.firstOrNull()) }; var through by remember { mutableStateOf((state.month.monthValue - 1).coerceAtLeast(1).toString()) }
    var gross by remember { mutableStateOf("") }; var taxable by remember { mutableStateOf("") }; var cnss by remember { mutableStateOf("") }
    var irpp by remember { mutableStateOf("") }; var css by remember { mutableStateOf("") }; var net by remember { mutableStateOf("") }; var source by remember { mutableStateOf("") }
    FormDialog("Reprise des cumuls ${state.month.year}", onClose, {
        val m = through.toIntOrNull()
        if (e == null || m == null || m !in 1..12) state.message = "Salarié et mois requis"
        else if (state.act("Cumuls repris") {
                state.hr.saveCumulReprise(state.me, CumulReprise("", e!!.id, state.month.year, m, YearCumuls(m, parseAmount(gross) ?: Money.ZERO, parseAmount(taxable) ?: Money.ZERO,
                    parseAmount(cnss) ?: Money.ZERO, parseAmount(irpp) ?: Money.ZERO, parseAmount(css) ?: Money.ZERO, parseAmount(net) ?: Money.ZERO), source.trim()))
            }) onClose()
    }) {
        Hint("Pour l'IRPP « annuel cumulé » : cumuls de janvier jusqu'au mois indiqué inclus, repris de l'ancien logiciel ou des bulletins.")
        Dropdown("Salarié", emps, e, { "${it.matricule} — ${it.fullName}" }, { e = it })
        Field("Jusqu'au mois (1 à 12)", through, { through = it }, number = true)
        Field("Cumul brut", gross, { gross = it }, number = true); Field("Cumul imposable", taxable, { taxable = it }, number = true)
        Field("Cumul CNSS", cnss, { cnss = it }, number = true); Field("Cumul IRPP", irpp, { irpp = it }, number = true)
        Field("Cumul CSS", css, { css = it }, number = true); Field("Cumul net", net, { net = it }, number = true)
        Field("Source", source, { source = it })
    }
}

// =============================================================== CONFORMITÉ
@Composable
fun ConformityScreen(state: AppState) {
    val refs = remember(state.tick) { state.hr.references() }
    var editing by remember { mutableStateOf<ReferencePayslip?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section("Bulletins originaux de référence") {
                Hint("Saisissez un bulletin papier (rubriques, quantités, montants), associez-le au salarié : l'application recalcule le même mois et compare chaque rubrique. " +
                    "Ne saisissez ni CIN, ni n° CNSS, ni RIB.")
                Row {
                    SmallButton("Nouveau bulletin original") { editing = ReferencePayslip(label = "Fiche originale ${refs.size + 1}", month = state.month, lines = emptyList()) }
                    if (refs.isNotEmpty()) SmallButton("Rapport PDF") { state.act { state.app.vault.open("rapport_conformite.pdf", state.hr.conformityPdf(state.me, refs.map { it.id }), "application/pdf") } }
                    if (refs.isNotEmpty()) SmallButton("Excel") { state.act { state.app.vault.share("rapport_conformite.xlsx", state.hr.conformityXlsx(state.me, refs.map { it.id }),
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") } }
                }
            }
        }
        items(refs) { r ->
            Section("${r.label} — ${monthLabel(r.month)}") {
                Text("${r.lines.size} rubrique(s) · salarié : ${r.employeeId?.let { state.hr.employee(it)?.fullName } ?: "non associé"}", fontSize = 12.sp)
                Row {
                    SmallButton("Comparer") { state.go(Route.ConformityResult(r.id)) }
                    SmallButton("Modifier") { editing = r }
                    SmallButton("Supprimer") { state.act("Supprimé") { state.hr.deleteReference(state.me, r.id) } }
                }
            }
        }
    }
    editing?.let { ReferenceDialog(state, it) { editing = null } }
}

@Composable
private fun ReferenceDialog(state: AppState, r0: ReferencePayslip, onClose: () -> Unit) {
    val emps = remember { state.hr.employees() }
    val profile = remember { state.hr.payrollProfile() }
    var label by remember { mutableStateOf(r0.label) }; var month by remember { mutableStateOf(r0.month.toString()) }
    var emp by remember { mutableStateOf(emps.firstOrNull { it.id == r0.employeeId }) }
    val lines = remember { mutableStateListOf<ReferenceLine>().apply { addAll(r0.lines) } }
    val codes = remember { (profile?.active()?.map { it.code to it.label } ?: emptyList()) +
        listOf("BRUT" to "Salaire brut", "CNSS" to "C.N.S.S.", "IMPOSABLE" to "Salaire imposable", "IRPP" to "IRPP", "CSS" to "CSS", "NET" to "Salaire net",
            "PRET" to "Prêt / retenue (ex. Ret Tunisie Télecom)", "AVANCE" to "Avance", "NET_A_PAYER" to "Net à payer") }
    var code by remember { mutableStateOf(codes.firstOrNull()) }; var q by remember { mutableStateOf("") }; var a by remember { mutableStateOf("") }; var lbl by remember { mutableStateOf("") }
    FormDialog("Bulletin original", onClose, {
        val m = runCatching { YearMonth.parse(month.trim()) }.getOrNull()
        if (m == null) state.message = "Mois au format AAAA-MM"
        else if (state.act("Bulletin original enregistré") { state.hr.saveReference(state.me, r0.copy(label = label.trim(), month = m, employeeId = emp?.id, lines = lines.toList())) }) onClose()
    }) {
        Field("Libellé", label, { label = it }); Field("Mois (AAAA-MM)", month, { month = it })
        Dropdown("Salarié", emps, emp, { "${it.matricule} — ${it.fullName}" }, { emp = it })
        lines.forEachIndexed { i, l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${l.label} ${l.quantity?.let { "(${it.s()})" } ?: ""} = ${Money.format(l.amount)}", Modifier.weight(1f), fontSize = 12.sp)
                SmallButton("Retirer") { lines.removeAt(i) }
            }
        }
        HorizontalDivider()
        Dropdown("Rubrique", codes, code, { "${it.first} — ${it.second}" }, { code = it; lbl = it.second })
        Field("Libellé imprimé (facultatif)", lbl, { lbl = it })
        Row {
            Field("Quantité (heures)", q, { q = it }, Modifier.weight(1f).padding(end = 4.dp), number = true)
            Field("Montant", a, { a = it }, Modifier.weight(1f), number = true)
        }
        SmallButton("Ajouter la rubrique") {
            val c = code; val amount = parseAmount(a)
            if (c == null || amount == null) state.message = "Rubrique et montant requis" else {
                val col = when (c.first) { "BRUT", "IMPOSABLE", "NET", "NET_A_PAYER" -> RefColumn.TOTAL; "CNSS", "IRPP", "CSS", "PRET", "AVANCE" -> RefColumn.RETENUE; else -> RefColumn.GAIN }
                lines.add(ReferenceLine(c.first, lbl.ifBlank { c.second }, parseAmount(q), amount, col)); q = ""; a = ""
            }
        }
    }
}

@Composable
fun ConformityResultScreen(state: AppState, refId: String) {
    val rep = remember(state.tick, refId) { runCatching { state.hr.conformity(state.me, refId) } }
    rep.exceptionOrNull()?.let { Text(it.message ?: "Erreur", Modifier.padding(16.dp), color = Danger); return }
    val r = rep.getOrThrow()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section(r.title, actions = { Badge(if (r.conform) "Conforme" else "${r.differences.size} écart(s)", if (r.conform) Ok else Warn) }) {
                KeyValue("Rubriques identiques", "${r.identical} / ${r.rows.size}")
                r.netDiff?.let { KeyValue("Écart sur le net à payer", Money.format(it) + " DT", bold = true) }
                SmallButton("Rapport PDF") { state.act { state.app.vault.open("conformite_${r.month}.pdf", state.hr.conformityPdf(state.me, listOf(refId)), "application/pdf") } }
            }
        }
        items(r.rows) { x ->
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                Row {
                    Text(x.label, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(x.status.label, fontSize = 12.sp, color = if (x.status == RowStatus.IDENTIQUE) Ok else Danger)
                }
                Text("Original ${x.refAmount?.let { Money.format(it) } ?: "—"}${x.refQty?.let { " (${it.s()} h)" } ?: ""}  ·  Généré ${x.genAmount?.let { Money.format(it) } ?: "—"}${x.genQty?.let { " (${it.s()} h)" } ?: ""}", fontSize = 12.sp)
                if (x.status != RowStatus.IDENTIQUE) Text(x.explanation, fontSize = 11.sp, color = Color.Gray)
            }
            HorizontalDivider()
        }
    }
}
