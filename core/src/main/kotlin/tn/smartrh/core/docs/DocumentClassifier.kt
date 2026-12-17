package tn.smartrh.core.docs

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.Ids
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime

@Serializable
enum class DocType(val label: String) {
    CONTRAT("Contrat de travail"), CIN("Carte d'identité (CIN)"), ATTESTATION("Attestation"), CERTIFICAT("Certificat"),
    CERTIFICAT_MEDICAL("Certificat médical"), BULLETIN("Bulletin de paie"), PROMOTION("Décision de promotion / avancement"),
    ADMINISTRATIF("Document administratif"), AVERTISSEMENT("Avertissement"), OBSERVATION("Observation"), DIPLOME("Diplôme"), AUTRE("Autre"),
}

/** Métadonnées d'un document du dossier numérique ; le fichier est stocké chiffré sur l'appareil. */
@Serializable
data class EmployeeDocument(
    val id: String = Ids.new(),
    val employeeId: String,
    val type: DocType,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    @Contextual val addedAt: LocalDateTime = LocalDateTime.now(),
    val addedBy: String = "",
    val ocrText: String = "",
    val autoClassified: Boolean = false,
    val confidence: Double = 0.0,
    @Contextual val documentDate: LocalDate? = null,
    @Contextual val expiresAt: LocalDate? = null,
    val confidential: Boolean = false,
)

data class Classification(val type: DocType, val confidence: Double, val matched: List<String>)

/** Classement automatique d'un document scanné à partir du texte reconnu (OCR), en français et en arabe. */
object DocumentClassifier {
    private val keywords: Map<DocType, List<Pair<String, Double>>> = mapOf(
        DocType.CONTRAT to listOf("contrat de travail" to 3.0, "contrat a duree" to 3.0, "periode d'essai" to 1.5, "l'employeur" to 1.0, "le salarie" to 1.0, "عقد شغل" to 3.0, "عقد عمل" to 3.0),
        DocType.CIN to listOf("carte d'identite nationale" to 3.0, "بطاقة التعريف الوطنية" to 3.0, "الجمهورية التونسية" to 1.0, "date de naissance" to 0.8, "تاريخ الولادة" to 1.0, "cin" to 0.8),
        DocType.CERTIFICAT_MEDICAL to listOf("certificat medical" to 3.0, "arret de travail" to 2.0, "repos de" to 1.0, "docteur" to 1.0, "شهادة طبية" to 3.0),
        DocType.ATTESTATION to listOf("attestation" to 2.0, "atteste" to 1.5, "pour servir et valoir" to 1.5, "شهادة" to 1.0),
        DocType.CERTIFICAT to listOf("certificat" to 2.0, "certifie" to 1.5),
        DocType.BULLETIN to listOf("bulletin de paie" to 3.0, "net a payer" to 2.0, "salaire brut" to 1.5, "cnss" to 0.8, "irpp" to 1.0),
        DocType.PROMOTION to listOf("promotion" to 2.5, "avancement" to 2.0, "echelon" to 1.5, "nomination" to 2.0, "decision" to 1.0, "reclassement" to 2.0),
        DocType.AVERTISSEMENT to listOf("avertissement" to 3.0, "blame" to 2.5, "mise a pied" to 2.5, "sanction" to 2.0, "انذار" to 3.0, "إنذار" to 3.0),
        DocType.OBSERVATION to listOf("observation" to 2.5, "rappel a l'ordre" to 2.0, "remarque" to 1.0),
        DocType.DIPLOME to listOf("diplome" to 3.0, "baccalaureat" to 2.0, "licence" to 1.5, "master" to 1.5, "شهادة ختم" to 2.0),
        DocType.ADMINISTRATIF to listOf("extrait de naissance" to 2.5, "fiche familiale" to 2.0, "casier judiciaire" to 2.5, "bulletin n°3" to 2.5, "rib" to 1.5, "releve d'identite bancaire" to 2.5),
    )

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "").replace('’', '\'')

    fun classify(ocrText: String): Classification {
        val t = norm(ocrText)
        if (t.isBlank()) return Classification(DocType.AUTRE, 0.0, emptyList())
        val scores = keywords.map { (type, kws) ->
            val m = kws.filter { (k, _) -> t.contains(norm(k)) }
            Triple(type, m.sumOf { it.second }, m.map { it.first })
        }.sortedByDescending { it.second }
        val best = scores.first()
        if (best.second < 1.5) return Classification(DocType.AUTRE, 0.2, best.third)
        val second = scores.getOrNull(1)?.second ?: 0.0
        val conf = (best.second / (best.second + second + 1.0)).coerceIn(0.0, 0.99)
        return Classification(best.first, conf, best.third)
    }
}
