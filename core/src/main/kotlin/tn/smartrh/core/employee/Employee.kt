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
) {
    val fullName get() = "$lastName $firstName"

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
