package tn.smartrh.core.payroll.profile

import java.math.BigDecimal

/**
 * Profil reconstitué à partir des 3 bulletins de référence de l'entreprise (août, septembre et octobre 2026).
 * Chaque règle indique si elle est démontrée par les bulletins (formule vérifiée au millime sur les 3 mois)
 * ou si elle reste à confirmer. Aucune valeur n'est inventée : les montants fixes sont ceux imprimés sur les bulletins.
 */
object ObservedProfile {
    private const val SRC = "Observé sur les 3 bulletins de référence (08, 09 et 10/2026), formule vérifiée au millime"
    private fun b(s: String) = BigDecimal(s)

    val rubriques = listOf(
        RubriqueDef("HN", "Heures normales", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.NORMALES,
            percent = b("100"), order = 10, source = "$SRC : heures × taux horaire.", confirmed = true),
        RubriqueDef("HCONG", "Heures congés", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.CONGES,
            percent = b("100"), order = 20, source = "$SRC (08/2026 : 39,35 h = 5 j × 7,87 h).", confirmed = true,
            note = "Heures par jour = 173,33 / 22 tronqué au centième (7,87) : à confirmer."),
        RubriqueDef("HFER", "HEURS FERIEES", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.FERIES_TRAVAILLES,
            percent = b("100"), order = 30, source = "$SRC (09/2026 : 7,87 h × taux × 100 %).", confirmed = false,
            note = "Interprétation : supplément de 100 % pour un jour férié travaillé. Les fériés chômés sont compris dans les heures normales " +
                "(08/2026 : 133,98 + 39,35 = 173,33 malgré le 13/08 ; 10/2026 : 173,33 malgré le 15/10)."),
        RubriqueDef("HNUIT", "Heures nuit", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.NUIT,
            percent = b("50"), order = 40, source = "$SRC : majoration de 50 % du taux horaire, les heures étant déjà payées en heures normales.", confirmed = true,
            note = "Plage horaire de nuit non imprimée sur le bulletin : à confirmer (règle PLAGE_NUIT)."),
        RubriqueDef("HS25", "Heure supp 25 %", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.HS_TAUX1,
            percent = b("125"), order = 50, source = "$SRC : heures × taux × 125 %.", confirmed = true),
        RubriqueDef("HS50", "Heure supp 50 %", nature = RubriqueNature.GAIN, calc = CalcMode.HEURES_X_TAUX, hourSource = HourSource.HS_TAUX2,
            percent = b("150"), order = 60, source = "$SRC : heures × taux × 150 %.", confirmed = true,
            note = "Seuil de passage de 25 % à 50 % non identifiable sur les bulletins : à confirmer."),
        RubriqueDef("IND_TRANSPORT", "Indemn. de transport", printCode = "1", calc = CalcMode.MONTANT_FIXE_PRORATA, fixedAmount = b("79.575"),
            order = 70, source = "$SRC : 79,575 en 09 et 10/2026 ; 75,786 = 79,575 × 20/21 en 08/2026.", confirmed = false,
            note = "Règle du prorata (20/21 en août, mois avec 5 jours de congé) non identifiable : à confirmer."),
        RubriqueDef("PRIME_PRESENCE", "Prime de présence", printCode = "2", calc = CalcMode.MONTANT_FIXE_PRORATA, fixedAmount = b("14.745"),
            order = 80, source = "$SRC : 14,745 en 09 et 10/2026 ; 14,043 = 14,745 × 20/21 en 08/2026.", confirmed = false,
            note = "Même prorata que l'indemnité de transport : à confirmer."),
        RubriqueDef("PRIME_TRANSPORT", "Prime de transport", printCode = "22", calc = CalcMode.MONTANT_FIXE, fixedAmount = b("40.000"),
            order = 90, source = "$SRC : 40,000 chaque mois, même en 08/2026.", confirmed = true),
        RubriqueDef("PRIME_PROD", "PRIME PROD/QUALITE", printCode = "25", calc = CalcMode.MONTANT_SAISI,
            order = 100, source = "Observé : 108,500 / 113,000 / 111,000 — montant variable.", confirmed = false,
            note = "Mode de calcul non identifiable sur les bulletins (barème production/qualité ?) : saisie mensuelle en attendant."),
        RubriqueDef("PRIME_RENTREE", "PRIME RENTREE SCOLAI", printCode = "38", nature = RubriqueNature.GAIN_HORS_BRUT, calc = CalcMode.MONTANT_SAISI,
            cotisable = false, imposable = true, order = 200,
            source = "Observé en 08/2026 : 150,000 ajouté après la CNSS et compris dans le salaire imposable (2760,333 − 267,200 + 150,000 = 2643,133).",
            confirmed = true, note = "Montant (150,000) et conditions d'attribution à confirmer (par enfant ?)."),
    )

    fun profile() = PayrollProfile(
        label = "Profil reconstitué des bulletins de référence",
        rubriques = rubriques,
        irppMethod = IrppMethod.ANNUELLE_CUMULEE,
        irppMethodConfirmed = false,
        monthlyHours = b("173.33"),
        workingDays = b("22.00"),
        hoursPerDay = null,
        overtimeTier1WeeklyHours = null,
        bulletinModel = BulletinModel.INDUSTRIEL,
        source = "Bulletins d'août, septembre et octobre 2026. Les retenues « Ret Tunisie Télécom » (code 02) sont gérées comme des prêts " +
            "(menu Avances et prêts, code d'impression 02) : le solde des prêts baisse de 57,500 par mois (34,500 + 23,000).",
    )
}
