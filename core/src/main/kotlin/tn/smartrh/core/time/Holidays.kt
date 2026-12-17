package tn.smartrh.core.time

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * Jour férié saisi par l'administrateur pour une année donnée. Les fêtes religieuses dépendant
 * du calendrier lunaire, leurs dates sont saisies chaque année d'après l'annonce officielle.
 */
@Serializable
data class Holiday(
    @Contextual val date: LocalDate,
    val label: String,
    /** Férié chômé et payé (selon Code du travail / convention). */
    val paid: Boolean = true,
    val confirmed: Boolean = false,
    val source: String = "",
)

class HolidayCalendar(val holidays: List<Holiday>) {
    fun isHoliday(d: LocalDate) = holidays.any { it.date == d }
    fun get(d: LocalDate) = holidays.firstOrNull { it.date == d }
    fun unconfirmedIn(year: Int) = holidays.filter { it.date.year == year && !it.confirmed }

    companion object {
        /**
         * Proposition de fêtes nationales à date fixe, À CONFIRMER par l'administrateur
         * (liste officielle et caractère chômé/payé à vérifier dans le Code du travail et la convention).
         */
        fun proposedFixed(year: Int): List<Holiday> = listOf(
            "01-01" to "Jour de l'An",
            "03-20" to "Fête de l'Indépendance",
            "04-09" to "Journée des Martyrs",
            "05-01" to "Fête du Travail",
            "07-25" to "Fête de la République",
            "08-13" to "Fête de la Femme",
            "10-15" to "Fête de l'Évacuation",
            "12-17" to "Fête de la Révolution",
        ).map { (md, l) -> Holiday(LocalDate.parse("$year-$md"), l, paid = true, confirmed = false, source = "Proposition à confirmer") }
    }
}
