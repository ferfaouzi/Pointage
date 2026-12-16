package tn.smartrh.core.security

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.AccessDeniedException
import java.time.LocalDateTime

@Serializable
enum class Role(val label: String) {
    ADMIN("Administrateur"),
    RH("Responsable RH"),
    PAIE("Gestionnaire de paie"),
    CHEF_EQUIPE("Chef d'équipe / responsable"),
    AGENT_POINTAGE("Agent de pointage"),
    AUDITEUR("Auditeur (lecture seule)"),
    EMPLOYE("Employé"),
}

@Serializable
enum class Permission(val label: String) {
    GERER_UTILISATEURS("Gérer les utilisateurs et les droits"),
    VALIDER_REGLES("Valider les règles légales et conventionnelles"),
    MODIFIER_REGLES("Proposer / modifier des règles"),
    GERER_GRILLE("Gérer la grille salariale"),
    GERER_EMPLOYES("Gérer les dossiers employés"),
    VOIR_SALAIRES("Voir les salaires"),
    POINTER_SOI("Pointer pour soi-même"),
    POINTAGE_COLLECTIF("Pointage collectif"),
    DEMANDER_CORRECTION("Demander une correction de pointage"),
    VALIDER_CORRECTION("Valider les corrections de pointage"),
    GERER_PLANNING("Gérer le planning des équipes"),
    DEMANDER_CONGE("Demander un congé"),
    VALIDER_CONGE_RESPONSABLE("Valider un congé (responsable)"),
    VALIDER_CONGE_RH("Approuver un congé (RH)"),
    SIMULER_PAIE("Simuler la paie"),
    VALIDER_PAIE("Valider les bulletins"),
    CLOTURER_PERIODE("Clôturer une période de paie"),
    GERER_AVANCES_PRETS("Gérer avances et prêts"),
    EXPORTER("Exporter (PDF, Excel, comptabilité)"),
    VOIR_AUDIT("Consulter le journal d'audit"),
    SAUVEGARDER("Sauvegarder / restaurer"),
    GERER_DOCUMENTS("Gérer les documents des employés"),
    UTILISER_ASSISTANT("Utiliser l'assistant IA"),
    CONFIGURER("Configurer l'application et la synchronisation"),
}

object AccessControl {
    private val matrix: Map<Role, Set<Permission>> = mapOf(
        Role.ADMIN to Permission.entries.toSet(),
        Role.RH to setOf(
            Permission.MODIFIER_REGLES, Permission.GERER_GRILLE, Permission.GERER_EMPLOYES, Permission.VOIR_SALAIRES,
            Permission.POINTER_SOI, Permission.POINTAGE_COLLECTIF, Permission.DEMANDER_CORRECTION, Permission.VALIDER_CORRECTION,
            Permission.GERER_PLANNING, Permission.DEMANDER_CONGE, Permission.VALIDER_CONGE_RESPONSABLE, Permission.VALIDER_CONGE_RH,
            Permission.SIMULER_PAIE, Permission.GERER_AVANCES_PRETS, Permission.EXPORTER, Permission.VOIR_AUDIT,
            Permission.GERER_DOCUMENTS, Permission.UTILISER_ASSISTANT, Permission.SAUVEGARDER,
        ),
        Role.PAIE to setOf(
            Permission.MODIFIER_REGLES, Permission.VOIR_SALAIRES, Permission.POINTER_SOI, Permission.DEMANDER_CONGE,
            Permission.SIMULER_PAIE, Permission.VALIDER_PAIE, Permission.CLOTURER_PERIODE, Permission.GERER_AVANCES_PRETS,
            Permission.EXPORTER, Permission.UTILISER_ASSISTANT, Permission.SAUVEGARDER,
        ),
        Role.CHEF_EQUIPE to setOf(
            Permission.POINTER_SOI, Permission.POINTAGE_COLLECTIF, Permission.DEMANDER_CORRECTION, Permission.VALIDER_CORRECTION,
            Permission.GERER_PLANNING, Permission.DEMANDER_CONGE, Permission.VALIDER_CONGE_RESPONSABLE, Permission.UTILISER_ASSISTANT,
        ),
        Role.AGENT_POINTAGE to setOf(Permission.POINTER_SOI, Permission.POINTAGE_COLLECTIF, Permission.DEMANDER_CORRECTION, Permission.DEMANDER_CONGE),
        Role.AUDITEUR to setOf(Permission.VOIR_AUDIT, Permission.VOIR_SALAIRES, Permission.EXPORTER),
        Role.EMPLOYE to setOf(Permission.POINTER_SOI, Permission.DEMANDER_CORRECTION, Permission.DEMANDER_CONGE),
    )

    fun permissionsOf(role: Role): Set<Permission> = matrix[role].orEmpty()
    fun can(user: AppUser, p: Permission): Boolean = user.active && user.roles.any { p in permissionsOf(it) }
    fun require(user: AppUser, p: Permission) {
        if (!can(user, p)) throw AccessDeniedException("Accès refusé : « ${p.label} » n'est pas autorisé pour ${user.displayName}.")
    }
}

@Serializable
data class AppUser(
    val id: String,
    val login: String,
    val displayName: String,
    val roles: Set<Role>,
    /** Employé lié (pour le rôle EMPLOYE / chef d'équipe). */
    val employeeId: String? = null,
    /** Équipes supervisées par un chef d'équipe. */
    val teamIds: Set<String> = emptySet(),
    /** Hash PBKDF2 du code PIN / mot de passe. Jamais le secret en clair. */
    val passwordHash: String = "",
    val active: Boolean = true,
    @Contextual val createdAt: LocalDateTime = LocalDateTime.now(),
)
