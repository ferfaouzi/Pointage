package tn.smartrh.core.payroll.profile

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.BusinessException
import java.math.BigDecimal
import java.time.LocalDate

/** Place de la rubrique dans le bulletin. */
@Serializable
enum class RubriqueNature(val label: String) {
    /** Gain compris dans le salaire brut. */
    GAIN("Gain (dans le brut)"),
    /** Gain versé après la CNSS, hors brut (ex. prime de rentrée scolaire). */
    GAIN_HORS_BRUT("Gain hors brut (après CNSS)"),
    /** Retenue après le salaire net (ex. retenue pour un organisme). */
    RETENUE("Retenue après net"),
}

@Serializable
enum class CalcMode(val label: String) {
    /** Quantité d'heures × taux horaire × pourcentage. */
    HEURES_X_TAUX("Heures × taux horaire × %"),
    /** Montant fixe mensuel. */
    MONTANT_FIXE("Montant fixe"),
    /** Montant fixe × prorata du mois (numérateur / dénominateur saisis). */
    MONTANT_FIXE_PRORATA("Montant fixe au prorata"),
    /** Montant saisi chaque mois. */
    MONTANT_SAISI("Montant saisi"),
}

/** D'où vient la quantité d'heures si elle n'est pas saisie. */
@Serializable
enum class HourSource(val label: String) {
    SAISIE("Saisie uniquement"),
    NORMALES("Heures normales (pointage)"),
    CONGES("Congés payés du mois × heures/jour"),
    FERIES("Jours fériés chômés payés × heures/jour"),
    FERIES_TRAVAILLES("Heures travaillées un jour férié (pointage)"),
    NUIT("Heures de nuit (pointage)"),
    HS_TAUX1("Heures supplémentaires 1er taux (pointage)"),
    HS_TAUX2("Heures supplémentaires 2e taux (pointage)"),
}

/** Définition paramétrable d'une rubrique de paie : modifiable dans l'application, sans toucher au code. */
@Serializable
data class RubriqueDef(
    val code: String,
    val label: String,
    /** Code imprimé dans la colonne quantité (ex. « 22 »). Vide pour les rubriques en heures. */
    val printCode: String = "",
    val nature: RubriqueNature = RubriqueNature.GAIN,
    val calc: CalcMode = CalcMode.MONTANT_SAISI,
    val hourSource: HourSource = HourSource.SAISIE,
    /** Pourcentage du taux horaire (100 = heure normale, 50 = majoration seule, 125, 150…). */
    @Contextual val percent: BigDecimal? = null,
    @Contextual val fixedAmount: BigDecimal? = null,
    val cotisable: Boolean = true,
    val imposable: Boolean = true,
    val order: Int = 0,
    val active: Boolean = true,
    /** D'où vient la règle (bulletins de référence, convention, note interne…). */
    val source: String = "",
    /** false tant que la règle n'est pas confirmée par l'entreprise : avertissement sur le bulletin. */
    val confirmed: Boolean = false,
    val note: String = "",
)

/** Méthode de calcul de l'IRPP et de la CSS. */
@Serializable
enum class IrppMethod(val label: String) {
    MENSUELLE_ANNUALISEE("Mensuelle annualisée : (imposable du mois × 12) puis / 12"),
    ANNUELLE_CUMULEE("Annuelle cumulée avec régularisation : cumul de l'année projeté sur 12 mois"),
}

/** Modèle d'impression du bulletin. */
@Serializable
enum class BulletinModel(val label: String) {
    STANDARD("Standard détaillé (bases, taux, charges patronales)"),
    INDUSTRIEL("Industriel (disposition des bulletins de référence de l'entreprise)"),
}

@Serializable
data class ProfileChange(@Contextual val at: LocalDate, val by: String, val version: Int, val comment: String)

/**
 * Profil de paie de l'entreprise : liste ordonnée de rubriques et paramètres de calcul.
 * Toute modification crée une nouvelle version (historique conservé) ; les bulletins gardent la référence de la version utilisée.
 */
@Serializable
data class PayrollProfile(
    val id: String = "profil-entreprise",
    val label: String,
    val version: Int = 1,
    val rubriques: List<RubriqueDef>,
    val irppMethod: IrppMethod = IrppMethod.MENSUELLE_ANNUALISEE,
    val irppMethodConfirmed: Boolean = false,
    /** Heures mensuelles imprimées et utilisées pour le taux horaire (null = règle légale du régime). */
    @Contextual val monthlyHours: BigDecimal? = null,
    /** Jours ouvrables du mois (colonne « Ouvrable — Jours »). */
    @Contextual val workingDays: BigDecimal? = null,
    /** Heures d'une journée de congé ou de férié. null = heures mensuelles / jours ouvrables, tronqué au centième. */
    @Contextual val hoursPerDay: BigDecimal? = null,
    /** Nombre d'heures supplémentaires hebdomadaires payées au 1er taux avant le 2e taux (null = à confirmer). */
    @Contextual val overtimeTier1WeeklyHours: BigDecimal? = null,
    val bulletinModel: BulletinModel = BulletinModel.INDUSTRIEL,
    val source: String = "",
    val history: List<ProfileChange> = emptyList(),
) {
    val ref get() = "$id v$version"
    fun active() = rubriques.filter { it.active }.sortedBy { it.order }

    fun validateStructure() {
        val dup = rubriques.groupBy { it.code }.filter { it.value.size > 1 }.keys
        if (dup.isNotEmpty()) throw BusinessException("Codes de rubrique en double : ${dup.joinToString()}")
        rubriques.forEach { r ->
            if (r.code.isBlank() || r.label.isBlank()) throw BusinessException("Chaque rubrique doit avoir un code et un libellé.")
            if (r.calc == CalcMode.HEURES_X_TAUX && r.percent == null) throw BusinessException("Rubrique ${r.code} : pourcentage du taux horaire manquant.")
            if ((r.calc == CalcMode.MONTANT_FIXE || r.calc == CalcMode.MONTANT_FIXE_PRORATA) && r.fixedAmount == null)
                throw BusinessException("Rubrique ${r.code} : montant fixe manquant.")
        }
    }

    /** Nouvelle version avec historique. */
    fun revise(updated: PayrollProfile, by: String, at: LocalDate, comment: String): PayrollProfile {
        updated.validateStructure()
        val v = version + 1
        return updated.copy(id = id, version = v, history = history + ProfileChange(at, by, v, comment.ifBlank { "Modification" }))
    }
}

/** Variables mensuelles d'un salarié pour le profil de rubriques. */
@Serializable
data class MonthlyVariables(
    val id: String,
    val employeeId: String,
    val month: String,
    /** Quantités saisies par code de rubrique (heures) : prioritaires sur le pointage. */
    val quantities: Map<String, @Contextual BigDecimal> = emptyMap(),
    /** Montants saisis par code de rubrique (rubriques « montant saisi » ou remplacement d'un montant fixe). */
    val amounts: Map<String, @Contextual BigDecimal> = emptyMap(),
    /** Prorata des rubriques « montant fixe au prorata » : numérateur / dénominateur (ex. 20 / 21). */
    @Contextual val prorataNumerator: BigDecimal? = null,
    @Contextual val prorataDenominator: BigDecimal? = null,
    /** Reprise d'IRPP / CSS (bulletins historiques) : montant imposé, avec justification obligatoire. */
    @Contextual val irppOverride: BigDecimal? = null,
    @Contextual val cssOverride: BigDecimal? = null,
    val overrideReason: String = "",
    @Contextual val leaveBalanceOverride: BigDecimal? = null,
)

/** Reprise des cumuls de début d'année (mise en service en cours d'année). */
@Serializable
data class CumulReprise(
    val id: String,
    val employeeId: String,
    val year: Int,
    /** Dernier mois inclus dans la reprise (1 à 12). */
    val throughMonth: Int,
    val cumuls: tn.smartrh.core.payroll.YearCumuls,
    val source: String,
)

/** Classification professionnelle proposée (structure seulement : aucun salaire ni coefficient n'est inventé). */
object DefaultClassification {
    data class Family(val code: String, val label: String, val titles: List<String>)

    val families = listOf(
        Family("EXE", "Personnel d'exécution", listOf("Opérateur", "Opérateur spécialisé", "Conducteur de machine", "Contrôleur qualité", "Maintenancier")),
        Family("TAM", "Techniciens et agents de maîtrise", listOf("Technicien", "Chef d'équipe", "Chef de ligne", "Agent de maîtrise")),
        Family("CAD", "Cadres", listOf("Responsable", "Ingénieur", "Cadre", "Cadre supérieur")),
    )
    val titles get() = families.flatMap { it.titles }
}
