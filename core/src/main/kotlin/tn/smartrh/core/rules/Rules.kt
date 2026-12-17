package tn.smartrh.core.rules

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.security.AccessControl
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Permission
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Ids
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

@Serializable
enum class RuleStatus(val label: String) {
    BROUILLON("Brouillon — à valider"),
    VALIDEE("Validée par l'administrateur"),
    REJETEE("Rejetée"),
}

@Serializable
enum class RuleKind { TAUX, MONTANT, BAREME, NOMBRE, TEXTE }

@Serializable
enum class RuleDomain(val label: String) {
    CNSS("Sécurité sociale (CNSS)"),
    FISCAL("Fiscalité (IRPP, CSS)"),
    SALAIRE_MINIMUM("Salaire minimum (SMIG/SMAG)"),
    DUREE_TRAVAIL("Durée du travail"),
    MAJORATIONS("Heures supplémentaires, nuit, jours fériés"),
    CONGES("Congés payés"),
    ANCIENNETE("Ancienneté"),
    CONVENTION("Convention collective"),
    CHARGES_PATRONALES("Charges patronales"),
}

/** Tranche d'un barème : [from, to[ (to = null : sans limite). Pour l'ancienneté, from/to sont des années. */
@Serializable
data class Bracket(
    @Contextual val from: BigDecimal,
    @Contextual val to: BigDecimal? = null,
    @Contextual val rate: BigDecimal,
)

@Serializable
data class RuleChange(
    @Contextual val at: LocalDateTime,
    val userId: String,
    val userName: String,
    val action: String,
    val comment: String = "",
)

/**
 * Une version d'une règle légale ou conventionnelle. Une règle (code) a plusieurs versions
 * datées ; une version validée n'est jamais modifiée : on crée une nouvelle version.
 */
@Serializable
data class RuleVersion(
    val id: String = Ids.new(),
    val code: String,
    val label: String,
    val domain: RuleDomain,
    val kind: RuleKind,
    @Contextual val value: BigDecimal? = null,
    /** Plafond éventuel (ex. frais professionnels : 2 000 DT/an). */
    @Contextual val cap: BigDecimal? = null,
    val brackets: List<Bracket> = emptyList(),
    val text: String? = null,
    @Contextual val validFrom: LocalDate,
    @Contextual val validTo: LocalDate? = null,
    val source: String,
    val sourceUrl: String? = null,
    val note: String = "",
    val status: RuleStatus = RuleStatus.BROUILLON,
    val version: Int = 1,
    val history: List<RuleChange> = emptyList(),
) {
    val hasValue: Boolean get() = when (kind) {
        RuleKind.BAREME -> brackets.isNotEmpty()
        RuleKind.TEXTE -> !text.isNullOrBlank()
        else -> value != null
    }

    fun appliesOn(d: LocalDate) = !d.isBefore(validFrom) && (validTo == null || !d.isAfter(validTo))
    val ref: String get() = "$code v$version"
}

enum class ResolveMode {
    /** Simulation : une règle en brouillon peut être utilisée (avec avertissement). */
    SIMULATION,
    /** Validation / clôture : seules les règles validées sont admises. */
    VALIDATION,
}

data class RuleResolution(val rule: RuleVersion?, val warning: String?, val blocking: Boolean)

interface RuleRepository {
    fun all(): List<RuleVersion>
    fun save(r: RuleVersion)
}

class InMemoryRuleRepository(initial: List<RuleVersion> = emptyList()) : RuleRepository {
    private val map = LinkedHashMap<String, RuleVersion>().apply { initial.forEach { put(it.id, it) } }
    override fun all() = map.values.toList()
    override fun save(r: RuleVersion) { map[r.id] = r }
}

class RuleLibrary(private val repo: RuleRepository) {

    fun all(): List<RuleVersion> = repo.all().sortedWith(compareBy({ it.domain }, { it.code }, { it.validFrom }, { it.version }))
    fun versions(code: String) = repo.all().filter { it.code == code }.sortedWith(compareBy({ it.validFrom }, { it.version }))
    fun pendingValidation() = repo.all().filter { it.status == RuleStatus.BROUILLON }
    fun byId(id: String) = repo.all().firstOrNull { it.id == id }

    /** Ajoute une nouvelle version (toujours en brouillon). */
    fun propose(user: AppUser, rule: RuleVersion, comment: String = ""): RuleVersion {
        AccessControl.require(user, Permission.MODIFIER_REGLES)
        if (rule.source.isBlank()) throw BusinessException("La source réglementaire est obligatoire (texte de loi, décret, convention, article).")
        if (rule.validTo != null && rule.validTo.isBefore(rule.validFrom)) throw BusinessException("La date de fin précède la date de début.")
        val next = (versions(rule.code).maxOfOrNull { it.version } ?: 0) + 1
        val r = rule.copy(
            id = Ids.new(), version = next, status = RuleStatus.BROUILLON,
            history = listOf(RuleChange(LocalDateTime.now(), user.id, user.displayName, "Création v$next", comment)),
        )
        repo.save(r)
        return r
    }

    /** Modification d'une version encore en brouillon (une version validée est immuable). */
    fun editDraft(user: AppUser, id: String, change: (RuleVersion) -> RuleVersion, comment: String): RuleVersion {
        AccessControl.require(user, Permission.MODIFIER_REGLES)
        val cur = byId(id) ?: throw BusinessException("Règle introuvable")
        if (cur.status == RuleStatus.VALIDEE) throw BusinessException("Une règle validée ne peut pas être modifiée : créez une nouvelle version.")
        val upd = change(cur).copy(id = cur.id, code = cur.code, version = cur.version, status = RuleStatus.BROUILLON,
            history = cur.history + RuleChange(LocalDateTime.now(), user.id, user.displayName, "Modification", comment))
        if (upd.source.isBlank()) throw BusinessException("La source réglementaire est obligatoire.")
        repo.save(upd)
        return upd
    }

    fun validate(admin: AppUser, id: String, comment: String = ""): RuleVersion {
        AccessControl.require(admin, Permission.VALIDER_REGLES)
        val cur = byId(id) ?: throw BusinessException("Règle introuvable")
        if (!cur.hasValue) throw BusinessException("Impossible de valider « ${cur.label} » : aucune valeur n'est renseignée.")
        val overlap = versions(cur.code).filter { it.id != id && it.status == RuleStatus.VALIDEE }.firstOrNull { overlaps(it, cur) }
        if (overlap != null) throw BusinessException(
            "La période chevauche la version validée ${overlap.ref} (${overlap.validFrom} → ${overlap.validTo ?: "…"}). " +
                "Fixez d'abord une date de fin sur l'ancienne version (nouvelle version) ou ajustez les dates.")
        val upd = cur.copy(status = RuleStatus.VALIDEE, history = cur.history + RuleChange(LocalDateTime.now(), admin.id, admin.displayName, "Validation", comment))
        repo.save(upd)
        return upd
    }

    fun reject(admin: AppUser, id: String, comment: String): RuleVersion {
        AccessControl.require(admin, Permission.VALIDER_REGLES)
        val cur = byId(id) ?: throw BusinessException("Règle introuvable")
        if (cur.status == RuleStatus.VALIDEE) throw BusinessException("Une règle validée ne peut pas être rejetée ; créez une version de remplacement.")
        val upd = cur.copy(status = RuleStatus.REJETEE, history = cur.history + RuleChange(LocalDateTime.now(), admin.id, admin.displayName, "Rejet", comment))
        repo.save(upd)
        return upd
    }

    /**
     * Clôture une version validée à une date (crée une nouvelle version validée identique avec date de fin,
     * l'ancienne étant conservée dans l'historique sous statut REJETEE n'est pas souhaitable : on garde la trace
     * via l'historique de la version).
     */
    fun endValidity(admin: AppUser, id: String, endDate: LocalDate, comment: String): RuleVersion {
        AccessControl.require(admin, Permission.VALIDER_REGLES)
        val cur = byId(id) ?: throw BusinessException("Règle introuvable")
        if (endDate.isBefore(cur.validFrom)) throw BusinessException("Date de fin invalide")
        val upd = cur.copy(validTo = endDate, history = cur.history + RuleChange(LocalDateTime.now(), admin.id, admin.displayName, "Fin de validité au $endDate", comment))
        repo.save(upd)
        return upd
    }

    private fun overlaps(a: RuleVersion, b: RuleVersion): Boolean {
        val aEnd = a.validTo ?: LocalDate.MAX
        val bEnd = b.validTo ?: LocalDate.MAX
        return !a.validFrom.isAfter(bEnd) && !b.validFrom.isAfter(aEnd)
    }

    /**
     * Trouve la règle applicable à une date. En mode VALIDATION seules les versions validées comptent.
     * En mode SIMULATION, à défaut de version validée, la version brouillon la plus récente est utilisée.
     */
    fun resolve(code: String, date: LocalDate, mode: ResolveMode, pinned: Map<String, String> = emptyMap()): RuleResolution {
        pinned[code]?.let { pid ->
            val p = byId(pid)
            if (p != null) return RuleResolution(p, if (p.status != RuleStatus.VALIDEE) "Règle ${p.ref} non validée" else null, p.status != RuleStatus.VALIDEE && mode == ResolveMode.VALIDATION)
        }
        val candidates = versions(code).filter { it.appliesOn(date) && it.status != RuleStatus.REJETEE }
        val validated = candidates.filter { it.status == RuleStatus.VALIDEE }.maxByOrNull { it.version }
        if (validated != null) {
            return if (!validated.hasValue) RuleResolution(validated, "« ${validated.label} » (${validated.ref}) : aucune valeur renseignée.", true) else RuleResolution(validated, null, false)
        }
        val draft = candidates.filter { it.status == RuleStatus.BROUILLON }.maxByOrNull { it.version }
        return when {
            draft == null -> RuleResolution(null, "Règle « $code » absente pour le $date : à renseigner dans la bibliothèque de règles.", true)
            !draft.hasValue -> RuleResolution(draft, "« ${draft.label} » : valeur non renseignée (source à consulter : ${draft.source}).", true)
            mode == ResolveMode.VALIDATION -> RuleResolution(draft, "« ${draft.label} » (${draft.ref}) n'est pas validée par l'administrateur.", true)
            else -> RuleResolution(draft, "Simulation avec la règle non validée « ${draft.label} » (${draft.ref}).", false)
        }
    }
}

object RuleCodes {
    const val CNSS_SALARIE = "CNSS_SALARIE"
    const val CNSS_PATRONAL = "CNSS_PATRONAL"
    const val ACCIDENT_TRAVAIL = "ACCIDENT_TRAVAIL"
    const val TFP = "TFP"
    const val FOPROLOS = "FOPROLOS"
    const val IRPP_BAREME = "IRPP_BAREME"
    const val FRAIS_PRO = "FRAIS_PRO"
    const val DED_CHEF_FAMILLE = "DED_CHEF_FAMILLE"
    const val DED_ENFANT = "DED_ENFANT"
    const val DED_ENFANT_MAX = "DED_ENFANT_MAX"
    const val CSS_TAUX = "CSS_TAUX"
    const val SMIG_48H_MENSUEL = "SMIG_48H_MENSUEL"
    const val SMIG_40H_MENSUEL = "SMIG_40H_MENSUEL"
    const val SMIG_48H_HORAIRE = "SMIG_48H_HORAIRE"
    const val SMIG_40H_HORAIRE = "SMIG_40H_HORAIRE"
    const val HEURES_MENSUELLES_48H = "HEURES_MENSUELLES_48H"
    const val HEURES_MENSUELLES_40H = "HEURES_MENSUELLES_40H"
    const val JOURS_PAIE_MOIS = "JOURS_PAIE_MOIS"
    const val MAJ_HS = "MAJ_HS"
    const val MAJ_HS_NUIT = "MAJ_HS_NUIT"
    const val MAJ_HS_REPOS = "MAJ_HS_REPOS"
    const val MAJ_FERIE_TRAVAILLE = "MAJ_FERIE_TRAVAILLE"
    const val MAJ_NUIT = "MAJ_NUIT"
    const val PLAGE_NUIT = "PLAGE_NUIT"
    const val HS_PLAFOND_HEBDO = "HS_PLAFOND_HEBDO"
    const val PRIME_ANCIENNETE = "PRIME_ANCIENNETE"
    const val CONGE_JOURS_PAR_MOIS = "CONGE_JOURS_PAR_MOIS"
    const val CONGE_BONUS_5ANS = "CONGE_BONUS_5ANS"
    const val CONGE_MAX_OUVRABLES = "CONGE_MAX_OUVRABLES"
    const val CONVENTION_APPLICABLE = "CONVENTION_APPLICABLE"
}
