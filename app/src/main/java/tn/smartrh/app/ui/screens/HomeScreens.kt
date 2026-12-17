package tn.smartrh.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import tn.smartrh.app.ui.MainActivity
import tn.smartrh.app.ui.Route
import tn.smartrh.app.ui.components.*
import tn.smartrh.app.work.BackupWorker
import tn.smartrh.core.security.Permission
import tn.smartrh.core.time.Severity

@Composable
fun SetupScreen(state: AppState) {
    var login by remember { mutableStateOf("admin") }
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Smart RH & Payroll 2027", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("Première installation — création du compte administrateur", color = Color.DarkGray)
        Spacer(Modifier.height(12.dp))
        Hint("Les règles légales (CNSS, IRPP, CSS, SMIG…) sont installées au statut « Brouillon » avec leur source. " +
            "L'administrateur doit les vérifier et les valider avant la première paie. Les valeurs non trouvées dans une source officielle " +
            "(majorations, ancienneté, convention collective) sont laissées vides et doivent être saisies.")
        Field("Identifiant administrateur", login, { login = it })
        Field("Nom affiché", name, { name = it })
        Field("Mot de passe (6 caractères minimum)", pin, { pin = it }, password = true)
        Field("Confirmer le mot de passe", pin2, { pin2 = it }, password = true)
        Button(onClick = {
            if (pin != pin2) state.message = "Les mots de passe ne correspondent pas."
            else state.act("Application initialisée") {
                state.user = state.hr.initialize(login, name.ifBlank { "Administrateur" }, pin)
                BackupWorker.schedule(state.app, 1)
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Créer et démarrer") }
    }
}

@Composable
fun LoginScreen(state: AppState, activity: MainActivity) {
    var login by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val bioUsers = state.app.device().biometricUnlockUserIds
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Smart RH & Payroll 2027", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Navy)
        Text("Gestion RH, pointage et paie — Tunisie", color = Color.DarkGray)
        Spacer(Modifier.height(20.dp))
        Field("Identifiant", login, { login = it })
        Field("Mot de passe", pin, { pin = it }, password = true)
        Button(onClick = {
            val u = state.hr.login(login, pin)
            if (u == null) state.message = "Identifiant ou mot de passe incorrect." else { state.user = u; pin = "" }
        }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Se connecter") }
        if (bioUsers.isNotEmpty() && activity.biometricAvailable()) {
            val candidates = state.hr.store.list(tn.smartrh.core.store.Cols.USERS).filter { it.id in bioUsers && it.active }
            candidates.forEach { u ->
                OutlinedButton(onClick = {
                    activity.authenticate("Déverrouiller : ${u.displayName}", {
                        state.hr.loginByDeviceBiometric(u.id)?.let { state.user = it } ?: run { state.message = "Déverrouillage biométrique non autorisé." }
                    }, { state.message = it })
                }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Empreinte / visage : ${u.displayName}") }
            }
        }
        Spacer(Modifier.height(16.dp))
        Hint("Mode autonome : toutes les données restent chiffrées sur ce téléphone et l'application fonctionne sans Internet.")
    }
}

@Composable
fun HomeScreen(state: AppState) {
    val u = state.me
    val alerts = remember(state.tick) { runCatching { state.hr.alerts() }.getOrDefault(emptyList()) }
    val tiles = buildList {
        add(Triple("Pointage", "Entrée, sortie, collectif, corrections", Route.Pointage))
        if (state.can(Permission.GERER_PLANNING)) add(Triple("Planning", "Rotation 3 postes + poste central", Route.Planning))
        if (state.can(Permission.GERER_EMPLOYES) || state.can(Permission.VOIR_SALAIRES)) add(Triple("Employés", "Dossiers, carrière, documents", Route.Employees))
        add(Triple("Congés", "Demandes, validations, soldes", Route.Leaves))
        if (state.can(Permission.SIMULER_PAIE)) add(Triple("Paie", "Simulation, validation, clôture", Route.Payroll))
        if (state.can(Permission.SIMULER_PAIE)) add(Triple("Conformité", "Bulletins originaux vs générés", Route.Conformity))
        if (state.can(Permission.GERER_GRILLE)) add(Triple("Grille salariale", "Catégories, échelons, augmentations", Route.Grid))
        if (state.can(Permission.MODIFIER_REGLES) || state.can(Permission.VALIDER_REGLES)) add(Triple("Règles légales", "CNSS, IRPP, CSS, SMIG, convention", Route.Rules))
        if (state.can(Permission.GERER_AVANCES_PRETS)) add(Triple("Avances et prêts", "Demandes et échéanciers", Route.Finance))
        if (state.can(Permission.EXPORTER)) add(Triple("États et exports", "Livre de paie, Excel, comptabilité", Route.Reports))
        if (state.can(Permission.VOIR_SALAIRES)) add(Triple("Tableaux de bord", "Masse salariale, HS, absentéisme", Route.Dashboard))
        if (state.can(Permission.UTILISER_ASSISTANT)) add(Triple("Assistant IA", "Explications, anomalies, prévisions", Route.Assistant))
        if (state.can(Permission.VOIR_AUDIT)) add(Triple("Journal d'audit", "Traçabilité infalsifiable", Route.Audit))
        if (state.can(Permission.GERER_UTILISATEURS)) add(Triple("Utilisateurs", "Comptes et droits", Route.Users))
        if (state.can(Permission.CONFIGURER) || state.can(Permission.SAUVEGARDER)) add(Triple("Paramètres", "Entreprise, horaires, sauvegarde, synchro", Route.Settings))
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("Bonjour ${u.displayName}", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
            Text(u.roles.joinToString { it.label }, color = Color.Gray, modifier = Modifier.padding(horizontal = 12.dp))
        }
        items(tiles.chunked(2)) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                row.forEach { (t, s, r) -> Tile(t, s, modifier = Modifier.weight(1f)) { state.go(r) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (alerts.isNotEmpty() && (state.can(Permission.GERER_EMPLOYES) || state.can(Permission.SIMULER_PAIE) || state.can(Permission.VALIDER_CORRECTION))) item {
            Section("Alertes (${alerts.size})") {
                alerts.take(25).forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Dot(when (a.severity) { Severity.BLOQUANT -> Danger; Severity.ALERTE -> Warn; Severity.INFO -> Navy })
                        Text("  ${a.type.label} — ${a.message}", fontSize = 13.sp)
                    }
                }
                if (alerts.size > 25) Hint("… ${alerts.size - 25} autre(s)")
            }
        }
    }
}
