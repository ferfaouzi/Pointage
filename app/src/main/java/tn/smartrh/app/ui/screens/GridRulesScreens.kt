package tn.smartrh.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import tn.smartrh.core.employee.WorkRegime
import tn.smartrh.core.grid.Category
import tn.smartrh.core.grid.Echelon
import tn.smartrh.core.grid.EchelonValue
import tn.smartrh.core.grid.GridStatus
import tn.smartrh.core.grid.GridVersion
import tn.smartrh.core.grid.JobTitle
import tn.smartrh.core.grid.Qualification
import tn.smartrh.core.grid.ScheduledRaise
import tn.smartrh.core.rules.Bracket
import tn.smartrh.core.rules.RuleKind
import tn.smartrh.core.rules.RuleStatus
import tn.smartrh.core.rules.RuleVersion
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.Ids
import tn.smartrh.core.util.Money
import java.math.BigDecimal
import java.time.LocalDate

// =============================================================== GRILLE SALARIALE
@Composable
fun GridScreen(state: AppState) {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Tabs(listOf("Structure", "Versions et salaires", "Augmentations", "Comparaison"), tab) { tab = it }
        when (tab) { 0 -> GridStructure(state); 1 -> GridVersions(state); 2 -> GridRaises(state); else -> SalaryComparison(state) }
    }
}

@Composable
private fun GridStructure(state: AppState) {
    val g = remember(state.tick) { state.hr.grid() }
    var dialog by remember { mutableStateOf<String?>(null) }
    var ctxId by remember { mutableStateOf<String?>(null) }
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var c by remember { mutableStateOf("") }
    fun open(kind: String, parent: String?) { dialog = kind; ctxId = parent; a = ""; b = ""; c = "" }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Hint("  Catégorie → Titre → Qualification → Échelon → Coefficient → Salaire de base. Aucune grille n'est pré-remplie : saisissez celle de votre convention collective.")
            Row {
                SmallButton("Ajouter une catégorie") { open("cat", null) }
                SmallButton("Ajouter la classification proposée") { state.act("13 titres ajoutés (sans salaire) : rattachez-les à vos catégories réelles") { state.hr.addDefaultClassification(state.me) } }
            }
            Hint("  Classification proposée : Opérateur, Opérateur spécialisé, Conducteur de machine, Contrôleur qualité, Maintenancier, Technicien, Chef d'équipe, " +
                "Chef de ligne, Agent de maîtrise, Responsable, Ingénieur, Cadre, Cadre supérieur. Aucun salaire ni coefficient n'est créé.")
        }
        items(g.categories.sortedBy { it.order }) { cat ->
            Section("${cat.code} — ${cat.label}") {
                Text("Titres / fonctions", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                g.titles.filter { it.categoryId == cat.id }.forEach { Text("• ${it.label}", fontSize = 13.sp) }
                SmallButton("Ajouter un titre") { open("title", cat.id) }
                Text("Qualifications et échelons", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                g.qualifications.filter { it.categoryId == cat.id }.sortedBy { it.order }.forEach { q ->
                    Text("${q.code} — ${q.label} : " + g.echelons.filter { it.qualificationId == q.id }.sortedBy { it.number }
                        .joinToString { "éch. ${it.label ?: it.number}" + (it.minYearsInPrevious?.let { y -> " (${y} ans)" } ?: "") }, fontSize = 13.sp)
                    SmallButton("Ajouter un échelon à ${q.code}") { open("ech", q.id) }
                }
                SmallButton("Ajouter une qualification") { open("qual", cat.id) }
            }
        }
    }
    dialog?.let { kind ->
        FormDialog(when (kind) { "cat" -> "Nouvelle catégorie"; "title" -> "Nouveau titre"; "qual" -> "Nouvelle qualification"; else -> "Nouvel échelon" }, { dialog = null }, {
            val gg = state.hr.grid()
            val ng = when (kind) {
                "cat" -> gg.copy(categories = gg.categories + Category(Ids.new(), a.trim(), b.trim(), gg.categories.size + 1))
                "title" -> gg.copy(titles = gg.titles + JobTitle(Ids.new(), ctxId!!, a.trim()))
                "qual" -> gg.copy(qualifications = gg.qualifications + Qualification(Ids.new(), ctxId!!, a.trim(), b.trim(), gg.qualifications.size + 1))
                else -> gg.copy(echelons = gg.echelons + Echelon(Ids.new(), ctxId!!, a.trim().toIntOrNull() ?: 1, b.trim().toIntOrNull(), c.trim().ifBlank { null }))
            }
            if (state.act("Grille mise à jour") { state.hr.saveGrid(state.me, ng, "Ajout $kind") }) dialog = null
        }) {
            when (kind) {
                "cat" -> { Field("Code (ex. OUV)", a, { a = it }); Field("Libellé (ex. Ouvriers)", b, { b = it }) }
                "title" -> Field("Titre / fonction", a, { a = it })
                "qual" -> { Field("Code (ex. OS1)", a, { a = it }); Field("Libellé", b, { b = it }) }
                else -> { Field("Numéro d'échelon", a, { a = it }, number = true); Field("Ancienneté minimale dans l'échelon précédent (années, facultatif)", b, { b = it }, number = true)
                    Field("Libellé imprimé (ex. 0/1, facultatif)", c, { c = it }) }
            }
        }
    }
}

@Composable
private fun GridVersions(state: AppState) {
    val g = remember(state.tick) { state.hr.grid() }
    var editing by remember { mutableStateOf<GridVersion?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SmallButton("Nouvelle version (avenant, nouvelle grille)") {
            val base = g.versions.maxByOrNull { it.validFrom }
            editing = GridVersion(label = "", validFrom = LocalDate.now().withDayOfMonth(1), pointValue = base?.pointValue, values = base?.values ?: g.echelons.map { EchelonValue(it.id) }, source = "")
        } }
        items(g.versions.sortedByDescending { it.validFrom }) { v ->
            Section("${v.label} — à partir du ${v.validFrom}", actions = { Badge(if (v.status == GridStatus.VALIDEE) "Validée" else "Brouillon", if (v.status == GridStatus.VALIDEE) Ok else Warn) }) {
                KeyValue("Régime", v.regime.label); KeyValue("Valeur du point", v.pointValue?.toPlainString() ?: "—"); Hint("Source : ${v.source}")
                g.echelons.sortedWith(compareBy({ g.qualificationOf(it.id)?.order }, { it.number })).forEach { e ->
                    val ev = v.values.firstOrNull { it.echelonId == e.id }
                    KeyValue(g.echelonLabel(e.id), (ev?.coefficient?.let { "coef ${it.toPlainString()} → " } ?: "") + (v.salaryOf(e.id)?.let { Money.format(it) + " DT" }
                        ?: ev?.hourlyRate?.let { Money.format(it) + " DT/h" } ?: "non défini"))
                }
                Row {
                    if (v.status != GridStatus.VALIDEE) SmallButton("Modifier") { editing = v }
                    if (v.status != GridStatus.VALIDEE && state.can(Permission.VALIDER_REGLES)) SmallButton("Valider") { state.act("Version validée") { state.hr.validateGridVersion(state.me, v.id) } }
                }
            }
        }
    }
    editing?.let { v0 ->
        var label by remember(v0) { mutableStateOf(v0.label) }
        var from by remember(v0) { mutableStateOf(v0.validFrom.toString()) }
        var point by remember(v0) { mutableStateOf(v0.pointValue?.toPlainString() ?: "") }
        var regime by remember(v0) { mutableStateOf(v0.regime) }
        var source by remember(v0) { mutableStateOf(v0.source) }
        val coefs = remember(v0) { mutableStateMapOf<String, String>().apply { g.echelons.forEach { e -> v0.values.firstOrNull { it.echelonId == e.id }?.coefficient?.let { put(e.id, it.toPlainString()) } } } }
        val bases = remember(v0) { mutableStateMapOf<String, String>().apply { g.echelons.forEach { e -> v0.values.firstOrNull { it.echelonId == e.id }?.baseSalary?.let { put(e.id, it.toPlainString()) } } } }
        val hourlies = remember(v0) { mutableStateMapOf<String, String>().apply { g.echelons.forEach { e -> v0.values.firstOrNull { it.echelonId == e.id }?.hourlyRate?.let { put(e.id, it.toPlainString()) } } } }
        FormDialog("Version de grille", { editing = null }, {
            val d = parseDate(from)
            if (d == null) state.message = "Date invalide" else {
                val nv = v0.copy(label = label, validFrom = d, pointValue = parseAmount(point), regime = regime, source = source,
                    values = g.echelons.map { e -> EchelonValue(e.id, coefs[e.id]?.let { parseAmount(it) }, bases[e.id]?.let { parseAmount(it) }, hourlies[e.id]?.let { parseAmount(it) }) })
                val gg = state.hr.grid()
                if (state.act("Version enregistrée (brouillon)") { state.hr.saveGrid(state.me, gg.copy(versions = gg.versions.filter { it.id != nv.id } + nv), "Version ${nv.label}") }) editing = null
            }
        }) {
            Field("Libellé (ex. Avenant 2026)", label, { label = it }); Field("Date d'effet (AAAA-MM-JJ)", from, { from = it })
            Dropdown("Régime", WorkRegime.entries, regime, { it.label }, { regime = it })
            Field("Valeur du point (si salaires par coefficient)", point, { point = it }, number = true)
            Field("Source (convention, avenant, JORT, décision)", source, { source = it })
            g.echelons.sortedWith(compareBy({ g.qualificationOf(it.id)?.order }, { it.number })).forEach { e ->
                Text(g.echelonLabel(e.id), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row {
                    Field("Coefficient", coefs[e.id] ?: "", { coefs[e.id] = it }, Modifier.weight(1f).padding(end = 4.dp), number = true)
                    Field("ou salaire de base", bases[e.id] ?: "", { bases[e.id] = it }, Modifier.weight(1f), number = true)
                }
                Field("ou taux horaire (salariés payés à l'heure)", hourlies[e.id] ?: "", { hourlies[e.id] = it }, number = true)
            }
        }
    }
}

@Composable
private fun GridRaises(state: AppState) {
    val g = remember(state.tick) { state.hr.grid() }
    var show by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SmallButton("Programmer une augmentation") { show = true } }
        items(g.raises.sortedByDescending { it.effectiveDate }) { r ->
            Section("${r.label} — ${r.effectiveDate}") {
                KeyValue("Pourcentage", r.percent?.toPlainString()?.plus(" %") ?: "—"); KeyValue("Montant fixe", r.fixedAmount?.let { Money.format(it) } ?: "—")
                KeyValue("Catégories", if (r.categoryIds.isEmpty()) "Toutes" else g.categories.filter { it.id in r.categoryIds }.joinToString { it.label })
                Hint("Source : ${r.source}")
                if (r.applied) Badge("Appliquée (nouvelle version de grille en brouillon)", Ok)
                else SmallButton("Appliquer (crée une version brouillon)") { state.act("Augmentation appliquée : validez la nouvelle version") { state.hr.applyRaise(state.me, r.id) } }
            }
        }
    }
    if (show) {
        var label by remember { mutableStateOf("") }; var date by remember { mutableStateOf(LocalDate.now().plusMonths(1).withDayOfMonth(1).toString()) }
        var pct by remember { mutableStateOf("") }; var amt by remember { mutableStateOf("") }; var source by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf<Category?>(null) }
        FormDialog("Augmentation programmée", { show = false }, {
            val d = parseDate(date)
            if (d == null) state.message = "Date invalide" else {
                val gg = state.hr.grid()
                if (state.act("Augmentation programmée") { state.hr.saveGrid(state.me, gg.copy(raises = gg.raises + ScheduledRaise(label = label, effectiveDate = d, percent = parseAmount(pct),
                        fixedAmount = parseAmount(amt), categoryIds = setOfNotNull(cat?.id), source = source)), "Augmentation $label") }) show = false
            }
        }) {
            Field("Libellé", label, { label = it }); Field("Date d'effet", date, { date = it })
            Field("Pourcentage", pct, { pct = it }, number = true); Field("ou montant fixe (DT)", amt, { amt = it }, number = true)
            Dropdown("Catégorie", listOf<Category?>(null) + g.categories, cat, { it?.label ?: "Toutes" }, { cat = it })
            Field("Source (accord, avenant, décision)", source, { source = it })
        }
    }
}

@Composable
private fun SalaryComparison(state: AppState) {
    if (!state.can(Permission.VOIR_SALAIRES)) { Hint("  Droit « Voir les salaires » requis."); return }
    val rows = remember(state.tick) { state.hr.career().compareSalaries(state.hr.assignments(), state.hr.employees(), LocalDate.now(), true) }
    LazyColumn(Modifier.fillMaxSize()) {
        items(rows) { r ->
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row { Text(r.employee.fullName, Modifier.weight(1f), fontWeight = FontWeight.Bold); Text(r.base?.let { Money.format(it) } ?: "—") }
                Row { Text(r.label, Modifier.weight(1f), fontSize = 12.sp, color = Color.Gray)
                    r.gapToCategoryAverage?.let { Text("écart moyenne catégorie : ${Money.format(it)}", fontSize = 12.sp, color = if (it.signum() < 0) Danger else Ok) } }
            }
            HorizontalDivider()
        }
    }
}

// =============================================================== RÈGLES
private fun ruleValue(r: RuleVersion): String = when (r.kind) {
    RuleKind.BAREME -> if (r.brackets.isEmpty()) "non renseigné" else r.brackets.joinToString(" | ") { "${it.from.toPlainString()}–${it.to?.toPlainString() ?: "∞"} : ${it.rate.toPlainString()} %" }
    RuleKind.TEXTE -> r.text ?: "non renseigné"
    RuleKind.TAUX -> r.value?.let { "${it.toPlainString()} %" + (r.cap?.let { c -> " (plafond ${c.toPlainString()})" } ?: "") } ?: "non renseigné"
    else -> r.value?.toPlainString() ?: "non renseigné"
}

@Composable
fun RulesScreen(state: AppState) {
    val rules = remember(state.tick) { state.hr.rules.all() }
    val conv = rules.firstOrNull { it.code == "CONVENTION_APPLICABLE" && it.text.isNullOrBlank() }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            val pending = rules.count { it.status == RuleStatus.BROUILLON }
            Section("Bibliothèque de règles") {
                Hint("Chaque règle est datée, sourcée et versionnée. Une règle validée n'est jamais modifiée : on crée une nouvelle version. Les bulletins clôturés gardent la version utilisée.")
                if (pending > 0) Text("$pending version(s) en attente de validation", color = Warn, fontWeight = FontWeight.Bold)
                if (conv != null) Text("Convention collective non renseignée : identifiez celle de l'activité réelle de l'entreprise (ne pas présumer la métallurgie).", color = Danger, fontSize = 13.sp)
            }
        }
        rules.groupBy { it.domain }.forEach { (domain, list) ->
            item { Text(domain.label, fontWeight = FontWeight.Bold, color = Navy, modifier = Modifier.padding(start = 14.dp, top = 10.dp)) }
            items(list.groupBy { it.code }.values.map { vs -> vs.maxBy { it.version } }) { r ->
                Column(Modifier.fillMaxWidth().clickable { state.go(Route.RuleDetail(r.code)) }.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.label, Modifier.weight(1f), fontSize = 14.sp)
                        Badge(if (r.status == RuleStatus.VALIDEE) "Validée" else if (r.status == RuleStatus.REJETEE) "Rejetée" else "À valider",
                            when (r.status) { RuleStatus.VALIDEE -> Ok; RuleStatus.REJETEE -> Color.Gray; else -> if (r.hasValue) Warn else Danger })
                    }
                    Text("${r.ref} · ${ruleValue(r)} · depuis ${r.validFrom}${r.validTo?.let { " jusqu'au $it" } ?: ""}", fontSize = 12.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun RuleDetailScreen(state: AppState, code: String) {
    val versions = remember(state.tick) { state.hr.rules.versions(code).sortedByDescending { it.version } }
    var editing by remember { mutableStateOf<Pair<RuleVersion, Boolean>?>(null) } // (règle, nouvelle version ?)
    var reject by remember { mutableStateOf<RuleVersion?>(null) }
    var comment by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize()) {
        items(versions) { r ->
            Section("${r.label} — ${r.ref}", actions = { Badge(r.status.label, if (r.status == RuleStatus.VALIDEE) Ok else Warn) }) {
                KeyValue("Valeur", ruleValue(r), bold = true)
                KeyValue("Application", "du ${r.validFrom}" + (r.validTo?.let { " au $it" } ?: " (sans fin)"))
                Text("Source : ${r.source}", fontSize = 13.sp)
                r.sourceUrl?.let { Text(it, fontSize = 11.sp, color = Navy) }
                if (r.note.isNotBlank()) Hint(r.note, Warn)
                Text("Historique", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                r.history.forEach { h -> Text("${h.at.toLocalDate()} — ${h.userName} : ${h.action}${if (h.comment.isNotBlank()) " (${h.comment})" else ""}", fontSize = 12.sp) }
                Row {
                    if (r.status == RuleStatus.BROUILLON && state.can(Permission.MODIFIER_REGLES)) SmallButton("Modifier") { editing = r to false }
                    if (r.status == RuleStatus.BROUILLON && state.can(Permission.VALIDER_REGLES)) SmallButton("Valider") { state.act("Règle validée") { state.hr.rules.validate(state.me, r.id, "Validation administrateur") } }
                    if (r.status == RuleStatus.BROUILLON && state.can(Permission.VALIDER_REGLES)) SmallButton("Rejeter") { reject = r; comment = "" }
                }
                if (r.status == RuleStatus.VALIDEE && state.can(Permission.MODIFIER_REGLES)) SmallButton("Nouvelle version") { editing = r to true }
            }
        }
    }
    reject?.let { r -> FormDialog("Rejeter ${r.ref}", { reject = null }, { if (state.act("Règle rejetée") { state.hr.rules.reject(state.me, r.id, comment) }) reject = null }, "Rejeter") { Field("Motif", comment, { comment = it }) } }
    editing?.let { (r, isNew) ->
        var value by remember(r) { mutableStateOf(r.value?.toPlainString() ?: "") }
        var cap by remember(r) { mutableStateOf(r.cap?.toPlainString() ?: "") }
        var text by remember(r) { mutableStateOf(r.text ?: "") }
        var brackets by remember(r) { mutableStateOf(r.brackets.joinToString("\n") { "${it.from.toPlainString()};${it.to?.toPlainString() ?: ""};${it.rate.toPlainString()}" }) }
        var from by remember(r) { mutableStateOf(if (isNew) LocalDate.now().withDayOfMonth(1).toString() else r.validFrom.toString()) }
        var to by remember(r) { mutableStateOf(r.validTo?.toString() ?: "") }
        var source by remember(r) { mutableStateOf(if (isNew) "" else r.source) }
        var url by remember(r) { mutableStateOf(r.sourceUrl ?: "") }
        var why by remember(r) { mutableStateOf("") }
        FormDialog(if (isNew) "Nouvelle version de ${r.code}" else "Modifier ${r.ref}", { editing = null }, {
            val f = parseDate(from)
            if (f == null) state.message = "Date de début invalide" else {
            val br = brackets.lines().filter { it.isNotBlank() }.mapNotNull { l -> l.split(';').let { p -> if (p.size < 3) null else Bracket(parseAmount(p[0]) ?: return@mapNotNull null, parseAmount(p[1]), parseAmount(p[2]) ?: return@mapNotNull null) } }
            val upd: (RuleVersion) -> RuleVersion = { it.copy(value = parseAmount(value), cap = parseAmount(cap), text = text.ifBlank { null }, brackets = br, validFrom = f, validTo = parseDate(to), source = source, sourceUrl = url.ifBlank { null }) }
            if (state.act(if (isNew) "Nouvelle version créée (à valider)" else "Brouillon mis à jour") {
                    if (isNew) state.hr.rules.propose(state.me, upd(r), why) else state.hr.rules.editDraft(state.me, r.id, upd, why)
                }) editing = null
            }
        }) {
            when (r.kind) {
                RuleKind.BAREME -> { Hint("Une tranche par ligne : début;fin;taux (fin vide = sans limite)"); Field("Barème", brackets, { brackets = it }, singleLine = false) }
                RuleKind.TEXTE -> Field("Texte", text, { text = it }, singleLine = false)
                else -> { Field(if (r.kind == RuleKind.TAUX) "Taux (%)" else "Valeur", value, { value = it }, number = true); if (r.kind == RuleKind.TAUX) Field("Plafond (facultatif)", cap, { cap = it }, number = true) }
            }
            Field("Date de début (AAAA-MM-JJ)", from, { from = it }); Field("Date de fin (facultatif)", to, { to = it })
            Field("Source réglementaire (obligatoire)", source, { source = it }, singleLine = false); Field("Lien de la source", url, { url = it })
            Field("Commentaire / motif", why, { why = it })
        }
    }
}
