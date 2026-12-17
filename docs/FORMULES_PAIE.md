# Analyse des 3 bulletins de référence et formules de paie

Ce document s'appuie sur trois bulletins réels de l'entreprise : août, septembre et octobre 2026, pour un salarié en régime de 40 heures.

**Données masquées.** Ce document ne contient aucun nom, CIN, numéro CNSS, RIB ni adresse. La raison sociale de l'entreprise n'y figure pas non plus.

**Comment lire les statuts.**
- **Démontré :** la formule redonne au millime les montants des 3 bulletins.
- **À confirmer :** la formule n'est pas identifiable sur les bulletins. Rien n'a été deviné.

---

## 1. Structure commune des 3 bulletins

Les trois bulletins présentent les mêmes zones, dans le même ordre :

- **En-tête :**
  - à gauche, la raison sociale et l'adresse ;
  - à droite, « BULLETIN DE PAIE » et « Paie : Mois/Année Trim n/Année » ;
  - au centre, un cadre « N° AFF C.N.S.S » avec le numéro d'affiliation de l'employeur.
- **Identification du salarié :**
  - statut (« Titulaire ») ;
  - ligne de situation familiale (« Marié 3 Enf. 0 Etu. 0 Infir Total 3 Chef.Fam. ») ;
  - matricule, nom et prénom, n° CNSS, qualification, n° CIN.
- **Cadre de classement :**
  - Cat. (M3), Ech/Echl (0/1, puis 0/2 en octobre), Not.Ag ;
  - S.Base/Tx.H (11,538) ;
  - Ouvrable : 22,00 jours et 173,33 heures ;
  - Solde congé (14,72 j, puis 16,64 j, puis 18,47 j).
- **Tableau :**
  - colonnes : Éléments de salaire | quantité ou code | Rémunération | Retenues ;
  - lignes de total en gras avec une flèche : Salaire brut, Salaire imposable, Salaire net.
- **Pied :**
  - Net à payer ;
  - mode de paiement (Virement) et RIB ;
  - période du … au … ;
  - solde des prêts ;
  - Service et Groupe ;
  - Signature.
- **Cumuls :** les originaux n'en impriment pas. Le modèle généré ajoute une ligne de cumuls annuels en petits caractères.

## 2. Rubriques relevées

Unité des montants : DT. « — » signifie que la rubrique est absente ce mois-là.

| Rubrique | Code | Août | Septembre | Octobre |
|---|---|---|---|---|
| Heures normales | — | 133,98 h → 1545,861 | 173,21 h → 1998,497 | 173,33 h → 1999,882 |
| Heures congés | — | 39,35 h → 454,020 | — | — |
| Heures fériées | — | — | 7,87 h → 90,804 | — |
| Heures nuit | — | 70,83 h → 408,618 | 54,89 h → 316,660 | 86,57 h → 499,422 |
| Heure supp 25 % | — | 7,87 h → 113,505 | 22,03 h → 317,728 | 15,87 h → 228,885 |
| Heure supp 50 % | — | — | 12,16 h → 210,453 | 7,74 h → 133,956 |
| Indemn. de transport | 1 | 75,786 | 79,575 | 79,575 |
| Prime de présence | 2 | 14,043 | 14,745 | 14,745 |
| Prime de transport | 22 | 40,000 | 40,000 | 40,000 |
| PRIME PROD/QUALITE | 25 | 108,500 | 113,000 | 111,000 |
| **Salaire brut** | | **2760,333** | **3181,462** | **3107,465** |
| C.N.S.S. COMPLETE (retenue) | | 267,200 | 307,966 | 300,803 |
| PRIME RENTREE SCOLAI | 38 | 150,000 | — | — |
| **Salaire imposable** | | **2643,133** | **2873,496** | **2806,662** |
| IRPP (Formule Annuelle) (retenue) | | 505,655 | 561,751 | 558,657 |
| contri.social.solid. (retenue) | | 12,159 | 13,261 | 12,987 |
| **Salaire net** | | **2125,319** | **2298,484** | **2235,018** |
| Ret Tunisie Télecom (retenue) | 02 | 34,500 | 34,500 | 34,500 |
| Ret Tunisie Télecom (retenue) | 02 | 23,000 | 23,000 | 23,000 |
| **Net à payer** | | **2067,819** | **2240,984** | **2177,518** |
| Solde des prêts | | 575,000 | 517,500 | 460,000 |

**Différences entre les 3 bulletins :**
- **Août :**
  - 5 jours de congé ;
  - indemnité de transport et prime de présence réduites ;
  - prime de rentrée scolaire ;
  - pas d'heures supplémentaires à 50 %.
- **Septembre :** heures fériées, et un volume d'heures supplémentaires plus élevé.
- **Octobre :**
  - passage à l'échelon 0/2, sans changement du taux horaire ;
  - pas de congé ni de férié.

## 3. Formules reconstituées

Dans ce chapitre, T désigne le taux horaire : T = 11,538 DT, imprimé « S.Base/Tx.H ».

**Arrondi.** Chaque montant est arrondi au millime, au plus proche (demi vers le haut).

**Démontrées :**

| Rubrique | Formule | Statut |
|---|---|---|
| Heures normales | heures × T | Démontré |
| Heures congés | heures × T | Démontré |
| Heures nuit | heures de nuit × T × 50 % | Démontré. C'est une majoration seule : les heures de nuit sont déjà comptées dans les heures normales. |
| Heure supp 25 % | heures × T × 125 % | Démontré |
| Heure supp 50 % | heures × T × 150 % | Démontré |
| Prime de transport (22) | 40,000 fixe | Démontré, y compris en août malgré le congé |
| Salaire brut | somme des gains ci-dessus | Démontré |
| CNSS | brut × 9,68 % | Démontré (ex. 3181,462 × 9,68 % = 307,966) |
| Prime de rentrée scolaire (38) | ajoutée **après** la CNSS, **imposable** | Démontré : 2760,333 − 267,200 + 150,000 = 2643,133 |
| Salaire imposable | brut − CNSS + gains hors brut imposables | Démontré |
| Salaire net | imposable − IRPP − CSS | Démontré |
| Ret Tunisie Télecom (02) | échéances de deux prêts (34,500 et 23,000) | Démontré : le solde des prêts baisse de 57,500 par mois |
| Net à payer | net − retenues après net | Démontré |

**Démontrées, avec un point à confirmer :**

| Rubrique | Formule | Ce qui reste à confirmer |
|---|---|---|
| Heures congés | jours de congé × 7,87 h | L'heure par jour vaut 173,33 / 22 = 7,8786, tronqué à 7,87 (08/2026 : 5 j = 39,35 h). La règle de troncature est à confirmer. |
| Heures fériées | heures × T × 100 % | Les fériés chômés sont **compris dans les heures normales** : en 08/2026, 133,98 + 39,35 = 173,33 malgré le 13/08 ; en 10/2026, 173,33 malgré le 15/10. La ligne « Heures fériées » serait donc un **supplément pour un férié travaillé**, mais les bulletins ne permettent pas de le prouver. |
| Indemn. de transport (1) | 79,575 × prorata | En 08/2026 : 79,575 × 20/21 = 75,786. Le prorata (20/21) ne correspond pas simplement aux 5 jours de congé. |
| Prime de présence (2) | 14,745 × prorata | Même prorata 20/21 en août : 14,043. |

**Non identifiables sur les bulletins :**

| Rubrique | Observation | Ce qu'il faut |
|---|---|---|
| PRIME PROD/QUALITE (25) | 108,500, puis 113,000, puis 111,000 | Le barème (production, qualité) est inconnu. La prime est saisie chaque mois en attendant. |
| IRPP « Formule Annuelle » et CSS | voir le chapitre 4 | Les cumuls de janvier à juillet. |

**Classement.** Aucune rubrique ne dépend visiblement de la catégorie ni de l'échelon. Le passage de 0/1 à 0/2 en octobre ne change pas le taux horaire. Le lien entre la catégorie M3, l'échelon et le taux reste à fournir par l'entreprise : grille ou convention.

**Dans l'application,** chaque rubrique est paramétrable sans modifier le code (**Paramètres › Paie**) :
- libellé et code imprimé ;
- mode de calcul, origine des heures et pourcentage ;
- montant fixe ;
- soumission à la CNSS et à l'impôt ;
- ordre d'affichage ;
- source, et statut « confirmée ».

Chaque modification crée une nouvelle version du profil. Les bulletins conservent la version qui a servi à leur calcul.

## 4. IRPP « Formule Annuelle » et CSS

Valeurs utilisées dans les calculs ci-dessous :
- **Barème IRPP :** celui de la loi de finances 2025 ;
- **Frais professionnels :** 10 %, plafonnés à 2 000 DT par an ;
- **Déductions familiales :** chef de famille 300 DT, plus 3 enfants × 100 DT ;
- **CSS :** 0,5 % en 2026.

| Méthode | Août | Septembre | Octobre |
|---|---|---|---|
| Bulletin original | 505,655 | 561,751 | 558,657 |
| Mois annualisé : imposable × 12, puis / 12 | 498,773 | 572,587 | 550,532 |
| Annuelle cumulée sans les cumuls de janvier à juillet | 498,773 | 570,381 | 550,532 |

**Ce que montrent ces chiffres :**
- L'écart change de sens d'un mois à l'autre (+6,9 DT, puis −10,8 DT, puis +8,1 DT).
- C'est la marque d'une **régularisation annuelle à partir des cumuls** de l'année, qui n'apparaissent pas sur ces bulletins.
- Les bases de CSS qu'on peut en déduire (CSS × 12 / 0,5 %) suivent la même logique.

**Vérification avec les déclarations annuelles de l'employé (2024 et 2025) :**

La formule **annuelle** est confirmée par les déclarations de fin d'année :

| Année | Imposable annuel | IRPP déclaré | IRPP recalculé | CSS déclarée | CSS recalculée (0,5 %) |
|---|---|---|---|---|---|
| 2025 (barème LF 2025) | 34 997,238 | 7 041,010 | 7 041,089 | 161,985 | 161,986 |
| 2024 (ancien barème) | 33 533,192 | 6 998,880 | 6 998,621 | 154,670 | 154,666 |

Calcul : base = imposable annuel − frais professionnels (10 %, plafond 2 000 DT) − 600 DT (chef de famille 300 + 3 enfants × 100), puis barème progressif. La CSS est de 0,5 % de la même base. Les écarts restants (moins de 0,3 DT sur l'année) viennent des arrondis mensuels.

**Répartition mensuelle : toujours inconnue.** Trois méthodes classiques de répartition ont été testées sur août, septembre et octobre 2026, en laissant libres les cumuls de fin juillet :
- V1 : (impôt annuel projeté − impôt déjà retenu) / mois restants ;
- V2 : impôt annuel projeté / 12 ;
- V3 : impôt sur la moyenne annualisée × n/12 − impôt déjà retenu.

Aucune ne reproduit les trois mois à la fois : V1 et V3 tombent juste en août et septembre mais s'écartent de 8 à 14 DT en octobre, et V2 s'écarte dès septembre. La méthode exacte du logiciel de paie reste donc **à confirmer**.

**Ce qu'il faut pour conclure :**
- les bulletins de janvier à juillet 2026, ou les cumuls de fin juillet (imposable, IRPP, CSS) ;
- la confirmation de la méthode par le service paie.

**En attendant, l'application propose :**
- les deux méthodes, la méthode annuelle cumulée étant marquée « à confirmer » ;
- la **reprise des cumuls** de début d'année ;
- la **reprise de l'IRPP et de la CSS** d'un bulletin historique, avec une justification obligatoire et tracée dans le journal d'audit.

## 5. Points à confirmer par l'entreprise

1. **Convention collective et grille :** catégorie M3, échelons 0/1 et 0/2, taux horaire par échelon.
2. **IRPP « Formule Annuelle » et CSS :** la formule annuelle est confirmée (déclarations 2024 et 2025). Reste la répartition mensuelle, à vérifier avec les cumuls de janvier à juillet 2026.
3. **Prorata de l'indemnité de transport et de la prime de présence :** 20/21 en août 2026.
4. **Mode de calcul de la PRIME PROD/QUALITE.**
5. **Heures fériées :** s'agit-il d'un supplément pour un férié travaillé ? Comment sont traités les fériés chômés ?
6. **Seuil des heures supplémentaires :** à partir de combien d'heures passe-t-on de 25 % à 50 % ?
7. **Plage horaire de nuit :** elle n'est pas imprimée sur les bulletins.
8. **Prime de rentrée scolaire :** montant (150 DT) et conditions, par exemple par enfant scolarisé.
9. **Acquisition des congés :** le solde augmente de 1,92 j en septembre puis de 1,83 j en octobre.
10. **Heures par jour de congé :** 7,87, par troncature de 173,33 / 22.

## 6. Tests de conformité

Le détail figure dans [RAPPORT_CONFORMITE.md](RAPPORT_CONFORMITE.md).

**Scénario A — calcul entièrement automatique :**
- toutes les rubriques sont **identiques au millime** jusqu'au salaire imposable ;
- l'IRPP et la CSS diffèrent, et les écarts sont expliqués ;
- l'écart sur le net à payer est de +6,909 DT en août, −8,654 DT en septembre et +8,162 DT en octobre.

**Scénario B — IRPP et CSS repris des originaux :** les 3 fiches sont **identiques, rubrique par rubrique, jusqu'au net à payer**.

**Conclusion.** Conformément à la consigne, le moteur n'est **pas validé définitivement**. Les points 2 à 4 du chapitre 5 doivent d'abord être confirmés.
