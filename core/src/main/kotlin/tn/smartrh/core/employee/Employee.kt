package tn.smartrh.core.employee

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.Period

@Serializable
enum class ContractType(val label: String) { CDI("CDI"), CDD("CDD"), SIVP("SIVP"), KARAMA("Contrat Karama"), STAGE("Stage"), INTERIM("Intérim"), AUTRE("Autre") }

@Serializable
enum class WorkRegime(val weeklyHours: Int, val label: String) { H48(48, "Régime 48 heures"), H40(40, "Régime 40 heures") }

@Serializable
enum class MaritalStatus(val label: String) {
    NON_RENSEIGNE(""), CELIBATAIRE("Célibataire"), MARIE("Marié"), DIVORCE("Divorcé"), VEUF("Veuf");
}

@Serializable
data class Department(val id: String, val code: String, val label: String)

@Serializable
data class Team(
    val id: String,
    val code: String,
    val label: String,
    /** Équipe en rotation 3×8 (true) ou au poste central fixe (false). */
    val rotating: Boolean = true,
    /** Décalage dans le cycle de rotation (0, 1, 2). */
    val rotationOffset: Int = 0,
    /** Poste fixe si l'équipe ne tourne pas (ex. CENTRAL). */
    val fixedShiftCode: String? = null,
    val leaderUserId: String? = null,
)

@Serializable
data class Employee(
    val id: String,
    val matricule: String,
    val lastName: String,
    val firstName: String,
    /** Numéro CIN — donnée personnelle, chiffrée au repos par la base. */
    val cin: String = "",
    @Contextual val birthDate: LocalDate? = null,
    @Contextual val hireDate: LocalDate,
    val contractType: ContractType = ContractType.CDI,
    @Contextual val contractEnd: LocalDate? = null,
    @Contextual val trialEnd: LocalDate? = null,
    val departmentId: String? = null,
    val teamId: String? = null,
    val regime: WorkRegime = WorkRegime.H48,
    val headOfFamily: Boolean = false,
    val dependentChildren: Int = 0,
    val cnssNumber: String = "",
    val rib: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val active: Boolean = true,
    @Contextual val exitDate: LocalDate? = null,
    val exitReason: String = "",
    // --- Champs du bulletin « industriel » (tous optionnels : les données existantes restent valides)
    /** Qualification imprimée sur le bulletin (ex. MAINTENANCIER). */
    val qualificationLabel: String = "",
    /** Statut imprimé (ex. Titulaire, Contractuel). */
    val statusLabel: String = "",
    val maritalStatus: MaritalStatus = MaritalStatus.NON_RENSEIGNE,
    /** Enfants poursuivant des études supérieures (déduction spécifique, à paramétrer). */
    val studentChildren: Int = 0,
    /** Enfants infirmes (déduction spécifique, à paramétrer). */
    val infirmChildren: Int = 0,
    val service: String = "",
    val group: String = "",
    val paymentMode: String = "Virement",
    /** Taux horaire contractuel : prioritaire sur la grille s'il est renseigné. */
    @Contextual val hourlyRate: java.math.BigDecimal? = null,
    /** Notation agent (colonne « Not.Ag » du bulletin). */
    val rating: String = "",
) {
    val fullName get() = "$lastName $firstName"

    /** Ligne de situation familiale au format du bulletin : « Marié 3 Enf. 0 Etu. 0 Infir Total 3 Chef.Fam. ». */
    fun familyLine(): String = buildString {
        if (maritalStatus != MaritalStatus.NON_RENSEIGNE) append(maritalStatus.label).append(' ')
        append("$dependentChildren Enf. $studentChildren Etu. $infirmChildren Infir Total $dependentChildren")
        if (headOfFamily) append(" Chef.Fam.")
    }

    fun seniorityYears(at: LocalDate): Int = if (at.isBefore(hireDate)) 0 else Period.between(hireDate, at).years
    fun seniority(at: LocalDate): Period = if (at.isBefore(hireDate)) Period.ZERO else Period.between(hireDate, at)
    fun isEmployedOn(d: LocalDate) = !d.isBefore(hireDate) && (exitDate == null || !d.isAfter(exitDate))
}

/** Informations de l'entreprise pour les documents. Aucune valeur par défaut n'est inventée. */
@Serializable
data class CompanyProfile(
    val name: String = "",
    val legalForm: String = "",
    val taxId: String = "",
    val cnssEmployerNumber: String = "",
    val address: String = "",
    val city: String = "",
    val phone: String = "",
    val activity: String = "",
    val signatoryName: String = "",
    val signatoryTitle: String = "",
) {
    fun missingFields(): List<String> = buildList {
        if (name.isBlank()) add("Raison sociale")
        if (taxId.isBlank()) add("Matricule fiscal")
        if (cnssEmployerNumber.isBlank()) add("N° employeur CNSS")
        if (address.isBlank()) add("Adresse")
        if (activity.isBlank()) add("Activité réelle")
    }
}
