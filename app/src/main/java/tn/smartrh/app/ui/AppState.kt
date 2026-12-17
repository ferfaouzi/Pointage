package tn.smartrh.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tn.smartrh.app.SmartRhApp
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Permission
import java.time.YearMonth

sealed class Route(val title: String) {
    data object Home : Route("Accueil")
    data object Pointage : Route("Pointage")
    data object Planning : Route("Planning des équipes")
    data object Employees : Route("Employés")
    data class EmployeeDetail(val id: String) : Route("Dossier employé")
    data object Grid : Route("Grille salariale")
    data object Rules : Route("Bibliothèque de règles")
    data class RuleDetail(val code: String) : Route("Règle")
    data object Leaves : Route("Congés et absences")
    data object Payroll : Route("Paie")
    data class PayslipDetail(val id: String) : Route("Bulletin")
    data class Compare(val a: String, val b: String) : Route("Comparaison de bulletins")
    data object Finance : Route("Avances et prêts")
    data object Reports : Route("États et exports")
    data object Assistant : Route("Assistant IA RH")
    data object Dashboard : Route("Tableaux de bord")
    data object Audit : Route("Journal d'audit")
    data object Settings : Route("Paramètres")
    data object Users : Route("Utilisateurs et droits")
    data object Conformity : Route("Conformité des bulletins")
    data class ConformityResult(val refId: String) : Route("Original vs généré")
}

class AppState(val app: SmartRhApp) {
    val hr get() = app.hr
    var user by mutableStateOf<AppUser?>(null)
    var tick by mutableIntStateOf(0)
        private set
    var message by mutableStateOf<String?>(null)
    var month by mutableStateOf(YearMonth.now())
    val stack = mutableStateListOf<Route>(Route.Home)

    val route: Route get() = stack.last()
    val me: AppUser get() = user!!

    fun can(p: Permission) = user?.let { AccessControl.can(it, p) } ?: false
    fun go(r: Route) { stack.add(r) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.size - 1); true } else false
    fun home() { stack.clear(); stack.add(Route.Home) }
    fun refresh() { tick++ }
    fun logout() { user = null; home() }

    /** Exécute une action métier : rafraîchit l'écran, affiche le succès ou l'erreur en français. */
    fun act(success: String? = null, block: () -> Unit): Boolean = try {
        block(); refresh(); if (success != null) message = success; true
    } catch (e: Exception) {
        message = e.message ?: e.javaClass.simpleName; false
    }
}
