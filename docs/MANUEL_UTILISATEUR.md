# Smart RH & Payroll 2027 — Manuel d'utilisation

**Version 2027.1.0 · Application Android + serveur de synchronisation**

---

## Sommaire

1. Présentation
2. Avertissement réglementaire (à lire avant toute paie)
3. Installation
4. Premier démarrage
5. Utilisateurs, rôles et sécurité
6. Paramétrage de l'entreprise
7. Moteur de règles légales et conventionnelles
8. Grille salariale et carrière
9. Employés et dossier numérique
10. Planning et pointage
11. Congés et absences
12. Paie : simulation, validation, clôture
13. Avances et prêts
14. Documents et exports
15. Tableaux de bord et alertes
16. Assistant RH (IA locale)
17. Journal d'audit
18. Sauvegarde et restauration
19. Mode multi-utilisateur (serveur)
20. Dépannage
21. Annexe A : règles livrées et sources
22. Annexe B : matrice des droits

---

## 1. Présentation

Smart RH & Payroll 2027 gère le personnel, le pointage et la paie d'une entreprise tunisienne. L'application fonctionne de deux façons :

- **Mode 1 — autonome :** tout est sur le téléphone, sans Internet. Les données sont chiffrées sur l'appareil.
- **Mode 2 — multi-utilisateur :** plusieurs téléphones se synchronisent avec un serveur central sécurisé (HTTPS). Les données biométriques ne quittent jamais l'appareil.

Principes de conception :

- Aucune valeur légale ou salariale n'est inventée. Une règle sans source fiable est livrée **vide** et bloque la validation de la paie tant qu'elle n'est pas renseignée.
- Chaque règle est **versionnée** (date de début, date de fin, source, historique, validation par l'administrateur).
- Une paie **validée** ou **clôturée** ne peut être modifiée ni par l'assistant IA ni par la synchronisation.
- Toute opération sensible est tracée dans un **journal d'audit chaîné** non modifiable.

## 2. Avertissement réglementaire

Les valeurs livrées sont des **brouillons** issus de recherches publiques (voir annexe A). Avant la première paie réelle, l'administrateur doit :

1. **Identifier la convention collective** correspondant à l'activité réelle de l'entreprise. L'application ne présume **pas** la convention de la métallurgie ni aucune autre.
2. Vérifier chaque règle sur le texte officiel (JORT, Code du travail, Code de l'IRPP et de l'IS, CNSS, convention).
3. Renseigner les règles vides : majorations d'heures supplémentaires, de nuit, de repos et de jours fériés, plage de nuit, prime d'ancienneté, taux accident du travail, TFP, FOPROLOS, plafond d'heures supplémentaires.
4. Valider chaque règle (menu **Règles**).
5. Faire valider le plan comptable par l'expert-comptable.

Tant qu'une règle nécessaire n'est pas validée, le bulletin reste en **simulation** et affiche un avertissement bloquant.

## 3. Installation

### 3.1 Téléphone

- Android 8.0 (API 26) ou plus récent.
- Télécharger `SmartRH-Payroll-2027.apk` depuis la page **Releases** du dépôt GitHub.
- Autoriser l'installation depuis cette source, puis ouvrir le fichier.
- Pour la production, signer l'APK avec la clé de l'entreprise (voir 3.3).

### 3.2 Projet Android Studio

1. Ouvrir le dossier racine du dépôt dans Android Studio (Ladybug ou plus récent, JDK 17).
2. Android Studio crée `local.properties` ; le module `app` est alors inclus automatiquement.
3. Lancer `app` sur un appareil, ou **Build › Generate APK**.

Ligne de commande :

```
./gradlew :core:test :server:test          # tests du moteur
./gradlew :app:assembleRelease             # APK
./gradlew :server:fatJar                   # serveur (server/build/libs/smart-rh-server.jar)
```

Structure :

| Module | Rôle |
|---|---|
| `core` | Moteur métier en Kotlin pur : règles, grille, paie, pointage, congés, sécurité, exports PDF/Excel, sauvegarde, synchronisation. Testé (41 tests). |
| `app` | Application Android (Jetpack Compose), base chiffrée, biométrie, appareil photo, OCR. |
| `server` | Serveur de synchronisation (mode 2), base SQLite. |

### 3.3 Signature de production

Définir les variables d'environnement (ou secrets GitHub) `SMART_RH_KEYSTORE`, `SMART_RH_KEYSTORE_PASSWORD`, `SMART_RH_KEY_ALIAS`, `SMART_RH_KEY_PASSWORD`. Sans elles, l'APK est signé avec la clé de débogage, ce qui convient aux essais seulement.

## 4. Premier démarrage

1. Ouvrir l'application : l'écran **Première installation** s'affiche.
2. Saisir l'identifiant administrateur, le nom affiché et un mot de passe solide (6 caractères minimum, 10 ou plus recommandé), puis le confirmer. Les informations de l'entreprise se saisissent ensuite dans **Paramètres › Entreprise**.
3. Appuyer sur **Créer et démarrer**.
4. L'application génère une clé de chiffrement protégée par le Keystore Android et charge les règles tunisiennes en **brouillon**.
5. Dans **Paramètres › Sécurité**, activer si souhaité le déverrouillage par empreinte ou visage. Seul l'identifiant de l'utilisateur est mémorisé ; l'empreinte reste gérée par Android.
6. Dans **Paramètres › Sauvegarde › Sauvegarde automatique**, saisir un mot de passe de sauvegarde puis **Activer**.

## 5. Utilisateurs, rôles et sécurité

Menu **Utilisateurs** (administrateur) : **Nouvel utilisateur** ou **Modifier** ; identifiant, nom affiché, mot de passe (laisser vide pour le conserver), fiche employé liée, rôles, équipes supervisées et case **Compte actif** pour désactiver un compte. La **Matrice des droits** est consultable sur le même écran.

Rôles : Administrateur, RH, Paie, Chef d'équipe, Agent de pointage, Auditeur, Employé. La matrice complète est en annexe B.

Mesures de sécurité :

- **Chiffrement :** base AES-256-GCM ; clé protégée par le Keystore matériel ; documents scannés chiffrés.
- **Mots de passe :** hachés avec PBKDF2 (120 000 itérations).
- **Audit :** journal chaîné par empreintes SHA-256 ; toute altération est détectée (menu Audit › Vérifier).
- **Paie :** une période clôturée est scellée (empreinte de chaque bulletin) ; toute modification ultérieure est détectée.
- **Biométrie :** aucune donnée biométrique n'est stockée ni synchronisée.

## 6. Paramétrage de l'entreprise

Menu **Paramètres** :

- **Entreprise :** raison sociale, matricule fiscal, n° CNSS employeur, adresse, activité réelle, convention collective. Les champs manquants sont signalés sur les documents officiels.
- **Horaires :** les quatre horaires livrés — Matin 06:00–14:00, Après-midi 14:00–22:00, Nuit 22:00–06:00, Central 08:00–16:30 avec 30 min de pause non payée. Ils sont modifiables.
- **Équipes :** équipes de rotation (décalage dans le cycle) et équipe centrale à horaire fixe.
- **Fériés :** liste proposée des fêtes fixes. Les fêtes religieuses (dates lunaires) doivent être confirmées chaque année.
- **Sauvegarde / Synchronisation / Sécurité :** voir chapitres 18, 19 et 5.

## 7. Moteur de règles

Menu **Règles**. Chaque règle comporte : code, libellé, domaine, type (taux, montant, barème, nombre, texte), valeur, date de début, date de fin, source réglementaire, lien, note, statut et historique.

**Cycle de vie :**

- **Brouillon :** modifiable. Utilisable en simulation avec un avertissement.
- **Validée :** figée et utilisée par la paie validée. Elle ne peut plus être modifiée ; pour un changement de taux, créer une **nouvelle version** à partir d'une date.
- **Rejetée :** conservée dans l'historique.
- **Fin de validité :** une date de fin se pose sur l'ancienne version.

**Résolution :** pour un mois donné, la paie prend la version valide à cette date. Les bulletins validés conservent la liste exacte des règles utilisées (code et version). Une nouvelle simulation peut être relancée avec d'autres règles sans toucher aux bulletins clôturés.

**Exemple : CSS 2027.** Deux versions sont livrées : 0,5 % jusqu'au 31/12/2026, puis 1 % à partir du 01/01/2027. Vérifier le texte de la loi de finances 2027 avant de valider la seconde.

## 8. Grille salariale et carrière

Menu **Grille** :

- **Structure :** Catégorie → Titre → Qualification → Échelon → Coefficient → Salaire de base.
- **Versions :** chaque grille a une date d'effet et un statut (brouillon / validée). La source (convention, accord, avenant) est obligatoire.
- **Augmentations programmées :** pourcentage ou montant, à une date, appliqué à une nouvelle version de grille.
- **Comparaison :** écart entre deux versions, par échelon.

Fiche employé › **Carrière** : embauche, avancement d'échelon, promotion, changement de fonction, changement de salaire. L'historique est conservé ; le système contrôle la cohérence des dates. Les employés éligibles à un changement d'échelon apparaissent dans les alertes de l'écran d'accueil.

## 9. Employés et dossier numérique

Menu **Employés** : matricule, identité, CIN, CNSS, situation familiale, enfants à charge, contrat (CDI, CDD, SIVP, etc.), date de fin, régime 48 h ou 40 h, équipe, département, position dans la grille, RIB.

**Dossier numérique :**

1. Ouvrir la fiche employé, section Documents.
2. Appuyer sur **Scanner (caméra)** et photographier le document (ou **Importer un fichier**).
3. Le texte est reconnu sur l'appareil (OCR, français et arabe) et le document est classé automatiquement : contrat, CIN, attestation, certificat médical, bulletin, avertissement, etc.
4. Corriger la catégorie si nécessaire.
5. Le fichier est stocké chiffré.

## 10. Planning et pointage

### 10.1 Planning

Menu **Pointage › Planning** :

- Génération mensuelle automatique de la rotation des 3 postes : une semaine par poste, décalage par équipe, repos le dimanche.
- L'équipe centrale reste en 08:00–16:30.
- Modifications ponctuelles (échange de poste, repos) ; l'application signale les repos insuffisants entre deux postes.

### 10.2 Pointage

- **Individuel :** l'employé pointe entrée, sortie, début et fin de pause (déverrouillage biométrique possible).
- **Collectif :** un chef d'équipe ou agent autorisé pointe pour plusieurs employés. L'opération est tracée.
- **Corrections :** demande avec justification obligatoire → validation hiérarchique → application. Le pointage d'origine est conservé.

### 10.3 Anomalies détectées

- Double pointage (moins de 3 minutes d'écart).
- Oubli de sortie, sortie sans entrée.
- Pauses incohérentes.
- Retard, départ anticipé.
- Travail hors planning, changement de poste, travail un jour de repos.
- Durée anormale.

Les postes de nuit qui traversent minuit sont rattachés au jour de début du poste.

### 10.4 Calcul des heures

- **Heures normales.**
- **Heures supplémentaires :** calcul hebdomadaire, du lundi au dimanche, au-delà de la durée du régime.
- **Heures de nuit :** selon la règle PLAGE_NUIT.
- **Heures de repos et de jours fériés :** isolées.

## 11. Congés et absences

Types : congé annuel, maladie, exceptionnel, absence autorisée, absence injustifiée, récupération, autorisation de sortie.

Circuit :

1. Demande par l'employé.
2. Avis du responsable.
3. Validation RH.

Le solde est calculé automatiquement : jours acquis par mois, jours supplémentaires par tranche de 5 ans d'ancienneté, plafond annuel, moins les jours pris. Les absences non payées sont reportées sur la paie.

## 12. Paie

Menu **Paie**, puis choisir le mois.

1. **Éléments variables :** primes, indemnités, retenues, heures saisies ou reprises du pointage.
2. **Simuler** (ou **Simuler tous**) : le bulletin détaille salaire de base, taux horaire et journalier, heures normales, de nuit et supplémentaires, majorations, primes, indemnités, brut, CNSS, imposable, IRPP, CSS, avances et prêts, net et net à payer, ainsi que les charges patronales. Chaque ligne affiche son explication et la règle utilisée.
3. **Comparer M-1 :** comparaison avec le bulletin du mois précédent, avec explication automatique des écarts.
4. **Valider :** le bulletin est figé ; il faut le droit « Valider la paie » et toutes les règles nécessaires validées.
5. **Clôturer la période :** tous les bulletins sont scellés et la période est verrouillée.

**Méthode IRPP :**

- Imposable mensuel × 12.
- Moins frais professionnels (10 %, plafond annuel).
- Moins déductions familiales.
- Application du barème annuel, puis division par 12.
- La CSS est calculée sur le revenu imposable annuel, puis divisée par 12.

**Exemple vérifié (simulation, régime 2025-2026) :** brut 2 000 DT, chef de famille, 2 enfants → CNSS 193,600 ; IRPP 253,683 ; CSS 7,990 ; net 1 544,727 DT.

## 13. Avances et prêts

Menu **Finances** :

- **Avance :** retenue sur le mois choisi.
- **Prêt :** montant, nombre d'échéances, premier mois. L'échéancier est retenu automatiquement sur les bulletins ; le solde restant est suivi.

## 14. Documents et exports

Menu **Rapports** :

- Bulletin de paie (PDF).
- Attestation de travail, attestation de salaire, certificat de présence (PDF).
- État mensuel (PDF et Excel).
- Livre de paie annuel (Excel).
- Export comptable : écritures équilibrées en CSV et Excel. Comptes par défaut 640, 647, 421, 425, 453, 436, 2752, à valider par l'expert-comptable.

Les fichiers sont partagés par le menu Android (e-mail, Drive, etc.).

## 15. Tableaux de bord et alertes

**Tableaux de bord :**

- Masse salariale par catégorie et par département.
- Coût des heures supplémentaires et de nuit.
- Absentéisme.
- Retards par équipe.
- Évolution des salaires.
- Effectif par catégorie.
- Comparaison avec le mois précédent et avec l'année précédente.

**Alertes (écran d'accueil) :**

- Fin de contrat proche, fin de période d'essai.
- Ancienneté (5, 10, 15 ans…).
- Avancement d'échelon dû.
- Augmentation programmée.
- Anomalies de pointage.
- Règles non validées.
- Champs entreprise manquants.

## 16. Assistant RH

L'assistant fonctionne **sur l'appareil**, sans envoi de données.

Il sait :

- Expliquer un bulletin.
- Trouver les erreurs de pointage et les anomalies de salaire (écart au SMIG, variation brutale, net négatif).
- Analyser les heures supplémentaires.
- Rédiger le rapport mensuel.
- Comparer les coûts.
- Répondre aux questions RH courantes.
- Prévoir la masse salariale.

Il a un **accès en lecture seule** : il ne peut ni modifier ni valider une paie.

## 17. Journal d'audit

Menu **Audit** : connexions, créations, modifications, validations, clôtures, exports, sauvegardes, pointages collectifs, corrections. Pour chaque opération : date, utilisateur et détail.

Le bouton **Vérifier l'intégrité** contrôle la chaîne d'empreintes. Aucun rôle ne peut modifier ni supprimer une entrée.

## 18. Sauvegarde et restauration

- **Automatique :** une sauvegarde par jour dans `Android/data/tn.smartrh.payroll2027/files/backups` (14 dernières conservées), chiffrée par le mot de passe de sauvegarde, au format `.srhb` (JSON compressé puis AES-256-GCM, manifeste authentifié).
- **Manuelle :** Paramètres › Sauvegarde, saisir un mot de passe puis **Créer et partager** ; conserver le fichier hors du téléphone (PC, clé USB).
- **Restauration (administrateur) :** Paramètres › Sauvegarde › **Choisir un fichier .srhb**, saisir le mot de passe, puis **Restaurer**. Un fichier altéré ou un mauvais mot de passe est refusé.

Les données propres à l'appareil (biométrie, secrets, réglages locaux) ne sont jamais incluses.

**Fichier d'exemple :** `exemple-sauvegarde.srhb` (données fictives de test).

## 19. Mode multi-utilisateur (serveur)

### 19.1 Déploiement

```
export SMART_RH_SECRET="<secret long et aléatoire>"
export SMART_RH_PAIRING_CODE="<code d'appairage>"
java -jar smart-rh-server.jar          # port 8443 par défaut, base smart-rh.db
```

Placer le serveur derrière un proxy HTTPS (nginx, Caddy) avec un certificat valide. L'application refuse les adresses en `http://`.

### 19.2 Appairage

Sur le premier téléphone :

1. Paramètres › Synchronisation : saisir l'URL `https://…` et le code d'appairage.
2. Appuyer sur **Synchroniser maintenant** : l'appareil est appairé et les données locales sont envoyées.

Sur les autres téléphones : saisir l'URL, laisser le code vide, saisir le mot de passe du compte puis **Synchroniser maintenant**.

### 19.3 Règles de synchronisation

- Envoi et réception incrémentaux.
- En cas de conflit de version, la version du serveur s'applique.
- Le serveur refuse toute modification d'un bulletin validé ou d'une période clôturée.
- Les données biométriques brutes ne sont **jamais** synchronisées.
- Sauvegarder régulièrement le fichier `smart-rh.db` du serveur.

## 20. Dépannage

| Symptôme | Solution |
|---|---|
| « aucune valeur renseignée » sur un bulletin | Renseigner puis valider la règle citée (menu Règles). |
| Validation de paie refusée | Une règle utilisée est en brouillon, ou vous n'avez pas le droit « Valider la paie ». |
| « Période clôturée » | La période est verrouillée ; les corrections se font sur le mois suivant (rappel). |
| Biométrie indisponible | Vérifier qu'une empreinte est enregistrée dans Android ; la connexion par mot de passe reste possible. |
| Restauration refusée | Mot de passe de sauvegarde incorrect ou fichier altéré. |
| Synchronisation refusée | L'URL doit être en HTTPS ; vérifier le code d'appairage ou le compte. |

## 21. Annexe A : règles livrées et sources

Toutes les règles sont livrées en **brouillon**, à valider par l'administrateur.

| Règle | Valeur livrée | Source |
|---|---|---|
| CNSS salarié | 9,68 % | Régime CNSS depuis le 01/01/2025 (9,18 % + 0,5 % perte d'emploi) |
| CNSS employeur | 17,07 % | Régime CNSS depuis le 01/01/2025 |
| Accident du travail | **vide** | Taux sectoriel notifié par la CNSS (0,4 à 4 %) |
| TFP, FOPROLOS | **vide** | À saisir selon le secteur |
| Barème IRPP | 0 % jusqu'à 5 000 ; 15 % ; 25 % ; 30 % ; 33 % ; 36 % ; 38 % ; 40 % au-delà de 70 000 DT | Loi de finances 2025 |
| Frais professionnels | 10 %, plafond 2 000 DT/an | Code IRPP-IS |
| Chef de famille / enfant | 300 DT / 100 DT par an (max. 4 enfants, à vérifier) | Code IRPP-IS art. 40 |
| CSS | 0,5 % (2025-2026) ; 1 % à partir du 01/01/2027 | LF 2025-2026 ; presse pour 2027, texte à vérifier |
| SMIG 48 h | 554,736 DT/mois ; 2,667 DT/h | Décret, JORT du 30/04/2026, effet 01/01/2026 |
| SMIG 40 h | 470,251 DT/mois ; 2,713 DT/h | Idem |
| Heures mensuelles | 208 (48 h) ; 173,333 (40 h) | Calcul sur la durée légale |
| Jours de paie / mois | 26 | Usage, à confirmer selon la convention |
| Majorations HS, nuit, repos, férié | **vide** | Code du travail et convention applicable |
| Plage de nuit, plafond HS | **vide** | Code du travail et convention |
| Prime d'ancienneté | **vide** | Convention applicable |
| Congé annuel | 1 jour par mois ; +1 jour par 5 ans ; plafond 18 jours ouvrables | Code du travail art. 112 à 115 |
| Convention collective | **vide** | À déterminer selon l'activité réelle |

## 22. Annexe B : matrice des droits

| Droit | Admin | RH | Paie | Chef d'équipe | Agent | Auditeur | Employé |
|---|---|---|---|---|---|---|---|
| Modifier les règles | ✓ | ✓ | ✓ | | | | |
| Valider les règles, gérer les utilisateurs | ✓ | | | | | | |
| Grille, employés, documents | ✓ | ✓ | | | | | |
| Voir les salaires | ✓ | ✓ | ✓ | | | ✓ | |
| Pointer pour soi | ✓ | ✓ | ✓ | ✓ | ✓ | | ✓ |
| Pointage collectif, planning | ✓ | ✓ | | ✓ | ✓ (collectif) | | |
| Valider les corrections | ✓ | ✓ | | ✓ | | | |
| Valider les congés | ✓ | ✓ (RH) | | ✓ (responsable) | | | |
| Simuler la paie | ✓ | ✓ | ✓ | | | | |
| Valider la paie, clôturer | ✓ | | ✓ | | | | |
| Avances et prêts | ✓ | ✓ | ✓ | | | | |
| Exporter | ✓ | ✓ | ✓ | | | ✓ | |
| Voir l'audit | ✓ | ✓ | | | | ✓ | |
| Assistant IA | ✓ | ✓ | ✓ | ✓ | | | |
| Sauvegarder | ✓ | ✓ | ✓ | | | | |

---

*Smart RH & Payroll 2027. Les valeurs réglementaires restent sous la responsabilité de l'entreprise, qui les vérifie et les valide.*

---

## 23. Profil de paie de l'entreprise (version 2027.2)

Le profil de paie reproduit les rubriques des bulletins de l'entreprise.

**Activer le profil.** Allez dans **Paramètres › Paie** et touchez **Activer le profil reconstitué des bulletins de référence**.

**Les rubriques livrées :**
- heures normales ;
- heures congés ;
- heures fériées ;
- heures nuit (+50 %) ;
- heures supplémentaires à 25 % et à 50 % ;
- indemnité de transport (1) ;
- prime de présence (2) ;
- prime de transport (22) ;
- prime production/qualité (25) ;
- prime de rentrée scolaire (38).

**Modifier une rubrique** (bouton **Modifier**), sans toucher au code :
- libellé et code imprimé ;
- mode de calcul ;
- origine des heures et pourcentage du taux horaire ;
- montant fixe ;
- soumission à la CNSS et à l'impôt ;
- ordre d'affichage ;
- source, et statut « confirmée ».

Chaque modification crée une nouvelle version du profil, avec un historique.

**Paramètres du profil :**
- méthode de calcul de l'IRPP ;
- heures mensuelles (173,33) et jours ouvrables (22) ;
- seuil des heures supplémentaires à 50 % ;
- modèle de bulletin, **Industriel** ou **Standard**.

**Revenir au moteur standard.** Un bouton le permet à tout moment. Aucune donnée n'est perdue.

### Variables du mois

Allez dans **Paie**, puis touchez **Variables** sur la ligne du salarié.

**Les quantités d'heures :**
- Si vous laissez le champ vide, l'application prend les heures du pointage ou des congés.
- Si vous saisissez une valeur, elle remplace le calcul.

**Les autres variables :**
- les montants saisis, comme la prime production/qualité ;
- le prorata des primes fixes, par exemple 20 / 21 ;
- le solde de congé à imprimer.

**Reprendre l'IRPP et la CSS d'un bulletin historique.** C'est possible, avec une justification obligatoire. L'opération est tracée dans le journal d'audit.

**Reprise des cumuls.** Si l'application est mise en service en cours d'année, saisissez les cumuls de janvier jusqu'au mois de démarrage : **Paramètres › Paie › Reprise des cumuls**. L'IRPP annuel cumulé en a besoin.

### Bulletin « industriel »

Ce modèle reprend la disposition des bulletins de l'entreprise :
- en-tête et cadre N° AFF C.N.S.S ;
- identification, Cat. et Ech/Echl ;
- S.Base/Tx.H, Ouvrable et Solde congé ;
- tableau Éléments de salaire | quantité ou code | Rémunération | Retenues ;
- Net à payer ;
- mode de paiement, période, solde des prêts, Service et Groupe ;
- une ligne de cumuls annuels.

Depuis un bulletin, le bouton **PDF** utilise le modèle du profil. Le second bouton produit l'autre modèle.

**Pour que le bulletin soit complet, renseignez :**
- **Fiche salarié :** qualification imprimée, statut, situation familiale, service, groupe, mode de paiement, et le taux horaire si le salarié est payé à l'heure ;
- **Grille :** le libellé imprimé de chaque échelon (ex. 0/1) et, si besoin, son taux horaire ;
- **Prêts :** le libellé (ex. Ret Tunisie Télecom) et le code imprimé (ex. 02).

### Classification professionnelle

Allez dans **Grille salariale › Ajouter la classification proposée**. Cela crée trois familles et 13 titres :
- Opérateur, Opérateur spécialisé, Conducteur de machine, Contrôleur qualité, Maintenancier ;
- Technicien, Chef d'équipe, Chef de ligne, Agent de maîtrise ;
- Responsable, Ingénieur, Cadre, Cadre supérieur.

Aucun salaire ni coefficient n'est créé. Rattachez ces titres à vos catégories réelles, puis complétez les qualifications, les échelons, les coefficients et les salaires de votre convention.

### Conformité : fiche originale contre fiche générée

1. Ouvrez la tuile **Conformité** et touchez **Nouveau bulletin original**.
2. Saisissez les rubriques du bulletin papier (quantités et montants) et associez-le au salarié.
3. Touchez **Comparer**. L'application recalcule le même mois en simulation, sans rien enregistrer, et compare chaque rubrique et chaque montant.
4. Chaque écart est expliqué :
   - quantité différente ;
   - taux implicite ;
   - rubrique manquante ;
   - conséquence d'un écart en amont ;
   - méthode IRPP.
5. Les boutons **Rapport PDF** et **Excel** exportent la comparaison de tous les bulletins originaux.

L'analyse des 3 bulletins de référence se trouve dans `docs/FORMULES_PAIE.md`, et les résultats des tests dans `docs/RAPPORT_CONFORMITE.md`.
