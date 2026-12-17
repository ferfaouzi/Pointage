# Rapport des tests de conformité

Généré automatiquement par `ReferenceConformityTest` (`./gradlew :core:test`). Données personnelles masquées.

## Scénario A — calcul entièrement automatique

Calcul 100 % automatique : profil de rubriques reconstitué, IRPP par la méthode annuelle cumulée (non confirmée) sans les cumuls janvier–juillet.

| Comparaison | Rubriques identiques | Écarts | Écart sur le net à payer |
|---|---|---|---|
| Fiche originale 1 (août 2026) — original vs généré | 14 / 18 | 4 | 6,909 |
| Fiche originale 2 (septembre 2026) — original vs généré | 14 / 18 | 4 | -8,654 |
| Fiche originale 3 (octobre 2026) — original vs généré | 13 / 17 | 4 | 8,162 |

### Fiche originale 1 (août 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 133,98 | 133,98 | 1545,861 | 1545,861 | 0,000 | Identique |
| HCONG | Heures conges | 39,35 | 39,35 | 454,020 | 454,020 | 0,000 | Identique |
| HNUIT | heures nuit | 70,83 | 70,83 | 408,618 | 408,618 | 0,000 | Identique |
| HS25 | heure supp 25 % | 7,87 | 7,87 | 113,505 | 113,505 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 75,786 | 75,786 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,043 | 14,043 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 108,500 | 108,500 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 2760,333 | 2760,333 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 267,200 | 267,200 | 0,000 | Identique |
| PRIME_RENTREE | PRIME RENTREE SCOLAI |  |  | 150,000 | 150,000 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2643,133 | 2643,133 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 505,655 | 498,773 | -6,882 | Écart |
| CSS | contri.social.solid. |  |  | 12,159 | 12,132 | -0,027 | Écart |
| NET | Salaire net |  |  | 2125,319 | 2132,228 | 6,909 | Écart |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2067,819 | 2074,728 | 6,909 | Écart |

**Explication des écarts**

- **IRPP (Formule Annuelle)** : Écart -6,882 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Cumul imposable 1 mois 2 643,133 × 12 / 1 = 31 717,596 → impôt annuel 5 985,279 × 1/12 = 498,773 − déjà retenu 0,000 = 498,773
- **contri.social.solid.** : Écart -0,027 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Taux 0,5 % sur la base nette annuelle, ramené au mois
- **Salaire net** : Écart +6,909 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.
- **Net à payer** : Écart +6,909 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.

### Fiche originale 2 (septembre 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 173,21 | 173,21 | 1998,497 | 1998,497 | 0,000 | Identique |
| HFER | HEURS FERIEES | 7,87 | 7,87 | 90,804 | 90,804 | 0,000 | Identique |
| HNUIT | heures nuit | 54,89 | 54,89 | 316,660 | 316,660 | 0,000 | Identique |
| HS25 | heure supp 25 % | 22,03 | 22,03 | 317,728 | 317,728 | 0,000 | Identique |
| HS50 | heure supp 50% | 12,16 | 12,16 | 210,453 | 210,453 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 79,575 | 79,575 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,745 | 14,745 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 113,000 | 113,000 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 3181,462 | 3181,462 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 307,966 | 307,966 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2873,496 | 2873,496 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 561,751 | 570,381 | 8,630 | Écart |
| CSS | contri.social.solid. |  |  | 13,261 | 13,285 | 0,024 | Écart |
| NET | Salaire net |  |  | 2298,484 | 2289,830 | -8,654 | Écart |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2240,984 | 2232,330 | -8,654 | Écart |

**Explication des écarts**

- **IRPP (Formule Annuelle)** : Écart +8,630 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Cumul imposable 2 mois 5 516,629 × 12 / 2 = 33 099,774 → impôt annuel 6 414,925 × 2/12 = 1 069,154 − déjà retenu 498,773 = 570,381
- **contri.social.solid.** : Écart +0,024 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Taux 0,5 % sur la base nette annuelle, ramené au mois
- **Salaire net** : Écart -8,654 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.
- **Net à payer** : Écart -8,654 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.

### Fiche originale 3 (octobre 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 173,33 | 173,33 | 1999,882 | 1999,882 | 0,000 | Identique |
| HNUIT | heures nuit | 86,57 | 86,57 | 499,422 | 499,422 | 0,000 | Identique |
| HS25 | heure supp 25 % | 15,87 | 15,87 | 228,885 | 228,885 | 0,000 | Identique |
| HS50 | heure supp 50% | 7,74 | 7,74 | 133,956 | 133,956 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 79,575 | 79,575 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,745 | 14,745 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 111,000 | 111,000 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 3107,465 | 3107,465 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 300,803 | 300,803 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2806,662 | 2806,662 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 558,657 | 550,532 | -8,125 | Écart |
| CSS | contri.social.solid. |  |  | 12,987 | 12,950 | -0,037 | Écart |
| NET | Salaire net |  |  | 2235,018 | 2243,180 | 8,162 | Écart |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2177,518 | 2185,680 | 8,162 | Écart |

**Explication des écarts**

- **IRPP (Formule Annuelle)** : Écart -8,125 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Cumul imposable 3 mois 8 323,291 × 12 / 3 = 33 293,164 → impôt annuel 6 478,744 × 3/12 = 1 619,686 − déjà retenu 1 069,154 = 550,532
- **contri.social.solid.** : Écart -0,037 DT ; méthode de calcul de l'IRPP/CSS de l'entreprise (« formule annuelle ») non confirmée : le résultat dépend des cumuls de l'année (mois précédents) qui ne figurent pas sur le bulletin. Calcul appliqué : Taux 0,5 % sur la base nette annuelle, ramené au mois
- **Salaire net** : Écart +8,162 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.
- **Net à payer** : Écart +8,162 DT ; conséquence des écarts sur : IRPP (Formule Annuelle), contri.social.solid.

## Scénario B — IRPP et CSS repris des originaux

IRPP et CSS repris des originaux (méthode de l'entreprise à confirmer) : toutes les autres rubriques sont calculées.

| Comparaison | Rubriques identiques | Écarts | Écart sur le net à payer |
|---|---|---|---|
| Fiche originale 1 (août 2026) — original vs généré | 18 / 18 | 0 | 0,000 |
| Fiche originale 2 (septembre 2026) — original vs généré | 18 / 18 | 0 | 0,000 |
| Fiche originale 3 (octobre 2026) — original vs généré | 17 / 17 | 0 | 0,000 |

### Fiche originale 1 (août 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 133,98 | 133,98 | 1545,861 | 1545,861 | 0,000 | Identique |
| HCONG | Heures conges | 39,35 | 39,35 | 454,020 | 454,020 | 0,000 | Identique |
| HNUIT | heures nuit | 70,83 | 70,83 | 408,618 | 408,618 | 0,000 | Identique |
| HS25 | heure supp 25 % | 7,87 | 7,87 | 113,505 | 113,505 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 75,786 | 75,786 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,043 | 14,043 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 108,500 | 108,500 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 2760,333 | 2760,333 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 267,200 | 267,200 | 0,000 | Identique |
| PRIME_RENTREE | PRIME RENTREE SCOLAI |  |  | 150,000 | 150,000 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2643,133 | 2643,133 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 505,655 | 505,655 | 0,000 | Identique |
| CSS | contri.social.solid. |  |  | 12,159 | 12,159 | 0,000 | Identique |
| NET | Salaire net |  |  | 2125,319 | 2125,319 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2067,819 | 2067,819 | 0,000 | Identique |

### Fiche originale 2 (septembre 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 173,21 | 173,21 | 1998,497 | 1998,497 | 0,000 | Identique |
| HFER | HEURS FERIEES | 7,87 | 7,87 | 90,804 | 90,804 | 0,000 | Identique |
| HNUIT | heures nuit | 54,89 | 54,89 | 316,660 | 316,660 | 0,000 | Identique |
| HS25 | heure supp 25 % | 22,03 | 22,03 | 317,728 | 317,728 | 0,000 | Identique |
| HS50 | heure supp 50% | 12,16 | 12,16 | 210,453 | 210,453 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 79,575 | 79,575 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,745 | 14,745 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 113,000 | 113,000 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 3181,462 | 3181,462 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 307,966 | 307,966 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2873,496 | 2873,496 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 561,751 | 561,751 | 0,000 | Identique |
| CSS | contri.social.solid. |  |  | 13,261 | 13,261 | 0,000 | Identique |
| NET | Salaire net |  |  | 2298,484 | 2298,484 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2240,984 | 2240,984 | 0,000 | Identique |

### Fiche originale 3 (octobre 2026) — original vs généré

| Code | Rubrique | Qté originale | Qté générée | Montant original | Montant généré | Écart | Statut |
|---|---|---|---|---|---|---|---|
| HN | Heures normales | 173,33 | 173,33 | 1999,882 | 1999,882 | 0,000 | Identique |
| HNUIT | heures nuit | 86,57 | 86,57 | 499,422 | 499,422 | 0,000 | Identique |
| HS25 | heure supp 25 % | 15,87 | 15,87 | 228,885 | 228,885 | 0,000 | Identique |
| HS50 | heure supp 50% | 7,74 | 7,74 | 133,956 | 133,956 | 0,000 | Identique |
| IND_TRANSPORT | Indemn. de transport |  |  | 79,575 | 79,575 | 0,000 | Identique |
| PRIME_PRESENCE | Prime de présence |  |  | 14,745 | 14,745 | 0,000 | Identique |
| PRIME_TRANSPORT | Prime de transport |  |  | 40,000 | 40,000 | 0,000 | Identique |
| PRIME_PROD | PRIME PROD/QUALITE |  |  | 111,000 | 111,000 | 0,000 | Identique |
| BRUT | Salaire brut |  |  | 3107,465 | 3107,465 | 0,000 | Identique |
| CNSS | C.N.S.S. COMPLETE |  |  | 300,803 | 300,803 | 0,000 | Identique |
| IMPOSABLE | Salaire imposable |  |  | 2806,662 | 2806,662 | 0,000 | Identique |
| IRPP | IRPP (Formule Annuelle) |  |  | 558,657 | 558,657 | 0,000 | Identique |
| CSS | contri.social.solid. |  |  | 12,987 | 12,987 | 0,000 | Identique |
| NET | Salaire net |  |  | 2235,018 | 2235,018 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 34,500 | 34,500 | 0,000 | Identique |
| PRET | Ret Tunisie Télecom |  |  | 23,000 | 23,000 | 0,000 | Identique |
| NET_A_PAYER | Net à payer |  |  | 2177,518 | 2177,518 | 0,000 | Identique |
