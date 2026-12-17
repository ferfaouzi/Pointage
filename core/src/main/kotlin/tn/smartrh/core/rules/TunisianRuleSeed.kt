package tn.smartrh.core.rules

import tn.smartrh.core.rules.RuleCodes as C
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Règles initiales. TOUTES sont livrées au statut BROUILLON : l'administrateur doit vérifier chaque
 * valeur avec sa source officielle (JORT, CNSS, convention) avant la première validation de paie.
 *
 * Règle de conduite : aucune valeur n'est inventée. Quand aucune source fiable n'a été trouvée,
 * la règle est créée SANS valeur ; la paie signale alors une anomalie bloquante.
 * Recherche documentaire effectuée le 16/12/2026.
 */
object TunisianRuleSeed {
    private fun d(s: String) = LocalDate.parse(s)
    private fun b(s: String) = BigDecimal(s)
    private val Y2025 = d("2025-01-01")
    private const val SRC_CNSS = "Barème CNSS, régime général des salariés non agricoles, en vigueur au 01/01/2025 : " +
        "salarié 9,18 % + 0,5 % fonds de perte d'emploi = 9,68 % ; employeur 16,57 % + 0,5 % = 17,07 % (hors accident du travail)."
    private const val URL_CLEISS = "https://www.cleiss.fr/docs/cotisations/tunisie.html"
    private const val URL_PWC = "https://taxsummaries.pwc.com/Tunisia/Individual/Sample-personal-income-tax-calculation"
    private const val A_SAISIR = "Valeur non fournie : à saisir depuis le texte officiel ou la convention collective applicable."

    fun rules(): List<RuleVersion> = listOf(
        // ---- CNSS
        RuleVersion(code = C.CNSS_SALARIE, label = "Cotisation CNSS part salariale", domain = RuleDomain.CNSS, kind = RuleKind.TAUX,
            value = b("9.68"), validFrom = Y2025, source = SRC_CNSS, sourceUrl = URL_CLEISS,
            note = "Assiette : salaire brut soumis à cotisation, sans plafond (régime de base)."),
        RuleVersion(code = C.CNSS_PATRONAL, label = "Cotisation CNSS part patronale", domain = RuleDomain.CNSS, kind = RuleKind.TAUX,
            value = b("17.07"), validFrom = Y2025, source = SRC_CNSS, sourceUrl = URL_CLEISS),
        RuleVersion(code = C.ACCIDENT_TRAVAIL, label = "Taux accident du travail (employeur)", domain = RuleDomain.CHARGES_PATRONALES, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Taux notifié par la CNSS selon le secteur d'activité (entre 0,4 % et 4 %).", sourceUrl = URL_CLEISS,
            note = "Saisir le taux figurant sur la notification CNSS de l'entreprise."),
        RuleVersion(code = C.TFP, label = "Taxe de formation professionnelle (TFP)", domain = RuleDomain.CHARGES_PATRONALES, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Code de l'IRPP et de l'IS / loi de finances — taux selon le secteur.", note = A_SAISIR),
        RuleVersion(code = C.FOPROLOS, label = "Contribution FOPROLOS", domain = RuleDomain.CHARGES_PATRONALES, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Texte FOPROLOS en vigueur.", note = A_SAISIR),

        // ---- Fiscalité
        RuleVersion(code = C.IRPP_BAREME, label = "Barème annuel de l'IRPP", domain = RuleDomain.FISCAL, kind = RuleKind.BAREME,
            brackets = listOf(
                Bracket(b("0"), b("5000"), b("0")),
                Bracket(b("5000"), b("10000"), b("15")),
                Bracket(b("10000"), b("20000"), b("25")),
                Bracket(b("20000"), b("30000"), b("30")),
                Bracket(b("30000"), b("40000"), b("33")),
                Bracket(b("40000"), b("50000"), b("36")),
                Bracket(b("50000"), b("70000"), b("38")),
                Bracket(b("70000"), null, b("40")),
            ),
            validFrom = Y2025, source = "Loi de finances 2025 — barème de l'article 44 du Code de l'IRPP et de l'IS, applicable aux revenus à partir du 01/01/2025.",
            sourceUrl = URL_PWC),
        RuleVersion(code = C.FRAIS_PRO, label = "Déduction pour frais professionnels", domain = RuleDomain.FISCAL, kind = RuleKind.TAUX,
            value = b("10"), cap = b("2000"), validFrom = Y2025,
            source = "Code de l'IRPP et de l'IS (art. 25) : 10 % du revenu net, plafonné à 2 000 DT par an.", sourceUrl = URL_PWC),
        RuleVersion(code = C.DED_CHEF_FAMILLE, label = "Déduction chef de famille (annuelle)", domain = RuleDomain.FISCAL, kind = RuleKind.MONTANT,
            value = b("300"), validFrom = Y2025, source = "Code de l'IRPP et de l'IS (art. 40).", sourceUrl = URL_PWC),
        RuleVersion(code = C.DED_ENFANT, label = "Déduction par enfant à charge (annuelle)", domain = RuleDomain.FISCAL, kind = RuleKind.MONTANT,
            value = b("100"), validFrom = Y2025, source = "Code de l'IRPP et de l'IS (art. 40).", sourceUrl = URL_PWC,
            note = "Les déductions majorées (enfant handicapé, étudiant non boursier) se saisissent comme règles distinctes après vérification."),
        RuleVersion(code = C.DED_ENFANT_MAX, label = "Nombre maximal d'enfants ouvrant droit à déduction", domain = RuleDomain.FISCAL, kind = RuleKind.NOMBRE,
            value = b("4"), validFrom = Y2025, source = "Code de l'IRPP et de l'IS (art. 40).", note = "À vérifier sur le texte en vigueur avant validation."),
        RuleVersion(code = C.CSS_TAUX, label = "Contribution sociale de solidarité (salariés)", domain = RuleDomain.FISCAL, kind = RuleKind.TAUX,
            value = b("0.5"), validFrom = Y2025, validTo = d("2026-12-31"),
            source = "Loi de finances 2025 (taux réduit à 0,5 % pour 2025-2026) ; art. 87 de la loi de finances 2026. Assiette : revenu net imposable annuel.",
            sourceUrl = URL_PWC),
        RuleVersion(code = C.CSS_TAUX, label = "Contribution sociale de solidarité (salariés)", domain = RuleDomain.FISCAL, kind = RuleKind.TAUX,
            value = b("1"), validFrom = d("2027-01-01"), version = 2,
            source = "Retour au taux de 1 % à partir du 01/01/2027 selon la presse (La Presse / AllAfrica, 10/12/2026).",
            sourceUrl = "https://fr.allafrica.com/stories/202612100615.html",
            note = "Information de presse : vérifier le texte de la loi de finances 2027 publié au JORT avant validation."),

        // ---- SMIG (décrets publiés au JORT du 30/04/2026, effet 01/01/2026)
        RuleVersion(code = C.SMIG_48H_MENSUEL, label = "SMIG mensuel — régime 48 h", domain = RuleDomain.SALAIRE_MINIMUM, kind = RuleKind.MONTANT,
            value = b("554.736"), validFrom = d("2026-01-01"), source = "Décret fixant le SMIG, JORT du 30/04/2026, effet au 01/01/2026.",
            sourceUrl = "https://businessnews.com.tn/2026/04/30/tunisie-le-smig-revu-a-la-hausse/1399410/"),
        RuleVersion(code = C.SMIG_48H_HORAIRE, label = "SMIG horaire — régime 48 h", domain = RuleDomain.SALAIRE_MINIMUM, kind = RuleKind.MONTANT,
            value = b("2.667"), validFrom = d("2026-01-01"), source = "Décret fixant le SMIG, JORT du 30/04/2026, effet au 01/01/2026.",
            sourceUrl = "https://businessnews.com.tn/2026/04/30/tunisie-le-smig-revu-a-la-hausse/1399410/"),
        RuleVersion(code = C.SMIG_40H_MENSUEL, label = "SMIG mensuel — régime 40 h", domain = RuleDomain.SALAIRE_MINIMUM, kind = RuleKind.MONTANT,
            value = b("470.251"), validFrom = d("2026-01-01"), source = "Décret fixant le SMIG, JORT du 30/04/2026, effet au 01/01/2026.",
            sourceUrl = "https://businessnews.com.tn/2026/04/30/tunisie-le-smig-revu-a-la-hausse/1399410/"),
        RuleVersion(code = C.SMIG_40H_HORAIRE, label = "SMIG horaire — régime 40 h", domain = RuleDomain.SALAIRE_MINIMUM, kind = RuleKind.MONTANT,
            value = b("2.713"), validFrom = d("2026-01-01"), source = "Décret fixant le SMIG, JORT du 30/04/2026, effet au 01/01/2026.",
            sourceUrl = "https://businessnews.com.tn/2026/04/30/tunisie-le-smig-revu-a-la-hausse/1399410/"),

        // ---- Durée du travail
        RuleVersion(code = C.HEURES_MENSUELLES_48H, label = "Heures mensuelles de référence — régime 48 h", domain = RuleDomain.DUREE_TRAVAIL, kind = RuleKind.NOMBRE,
            value = b("208"), validFrom = Y2025, source = "Calcul : 48 h × 52 semaines / 12 mois (durée légale, Code du travail art. 79).",
            note = "Diviseur du salaire horaire. Adapter si la convention prévoit un autre diviseur."),
        RuleVersion(code = C.HEURES_MENSUELLES_40H, label = "Heures mensuelles de référence — régime 40 h", domain = RuleDomain.DUREE_TRAVAIL, kind = RuleKind.NOMBRE,
            value = b("173.333"), validFrom = Y2025, source = "Calcul : 40 h × 52 semaines / 12 mois (Code du travail art. 79)."),
        RuleVersion(code = C.JOURS_PAIE_MOIS, label = "Jours de paie par mois (salaire journalier)", domain = RuleDomain.DUREE_TRAVAIL, kind = RuleKind.NOMBRE,
            value = b("26"), validFrom = Y2025, source = "Usage de paie (semaine de 6 jours). À confirmer selon la convention collective."),
        RuleVersion(code = C.HS_PLAFOND_HEBDO, label = "Plafond hebdomadaire d'heures supplémentaires", domain = RuleDomain.DUREE_TRAVAIL, kind = RuleKind.NOMBRE,
            value = null, validFrom = Y2025, source = "Code du travail et textes d'application.", note = A_SAISIR),

        // ---- Majorations (sources publiques contradictoires : aucune valeur pré-remplie)
        RuleVersion(code = C.MAJ_HS, label = "Majoration des heures supplémentaires (jour ouvrable)", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Code du travail (art. 90) et convention collective applicable.", note = A_SAISIR),
        RuleVersion(code = C.MAJ_HS_NUIT, label = "Majoration des heures supplémentaires de nuit", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Convention collective applicable.", note = A_SAISIR),
        RuleVersion(code = C.MAJ_HS_REPOS, label = "Majoration des heures travaillées le jour de repos hebdomadaire", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Code du travail et convention collective applicable.", note = A_SAISIR),
        RuleVersion(code = C.MAJ_FERIE_TRAVAILLE, label = "Majoration des heures travaillées un jour férié", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Code du travail (jours fériés) et convention collective.", note = A_SAISIR),
        RuleVersion(code = C.MAJ_NUIT, label = "Prime / majoration de travail de nuit (heures normales)", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TAUX,
            value = null, validFrom = Y2025, source = "Convention collective applicable.", note = A_SAISIR),
        RuleVersion(code = C.PLAGE_NUIT, label = "Plage horaire du travail de nuit (HH:mm-HH:mm)", domain = RuleDomain.MAJORATIONS, kind = RuleKind.TEXTE,
            text = null, validFrom = Y2025, source = "Code du travail / convention collective.", note = "Format : 22:00-05:00. $A_SAISIR"),

        // ---- Ancienneté et congés
        RuleVersion(code = C.PRIME_ANCIENNETE, label = "Prime d'ancienneté (barème années → % du salaire de base)", domain = RuleDomain.ANCIENNETE, kind = RuleKind.BAREME,
            validFrom = Y2025, source = "Convention collective applicable.", note = A_SAISIR),
        RuleVersion(code = C.CONGE_JOURS_PAR_MOIS, label = "Congé payé acquis par mois de travail effectif (jours ouvrables)", domain = RuleDomain.CONGES, kind = RuleKind.NOMBRE,
            value = b("1"), validFrom = Y2025, source = "Code du travail art. 112 à 115 (art. 113 modifié par la loi n° 96-62).",
            note = "Régimes particuliers (moins de 18 ans, 18-20 ans) et dispositions conventionnelles plus favorables à paramétrer."),
        RuleVersion(code = C.CONGE_BONUS_5ANS, label = "Jours supplémentaires par période de 5 ans d'ancienneté", domain = RuleDomain.CONGES, kind = RuleKind.NOMBRE,
            value = b("1"), validFrom = Y2025, source = "Code du travail art. 113 (modifié par la loi n° 96-62)."),
        RuleVersion(code = C.CONGE_MAX_OUVRABLES, label = "Plafond annuel de congé (jours ouvrables, ancienneté incluse)", domain = RuleDomain.CONGES, kind = RuleKind.NOMBRE,
            value = b("18"), validFrom = Y2025, source = "Code du travail art. 113 (modifié par la loi n° 96-62)."),

        RuleVersion(code = C.CONVENTION_APPLICABLE, label = "Convention collective applicable à l'entreprise", domain = RuleDomain.CONVENTION, kind = RuleKind.TEXTE,
            text = null, validFrom = Y2025, source = "À déterminer selon l'activité réelle de l'entreprise (ne pas présumer la métallurgie).",
            note = "Indiquer l'intitulé exact, la date de publication au JORT et l'avenant salarial en vigueur."),
    )
}
