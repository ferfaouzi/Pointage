# Smart RH & Payroll 2027

Logiciel RH, pointage et paie pour entreprises tunisiennes : application Android (mode autonome hors ligne) et serveur de synchronisation (mode multi-utilisateur).

> **Important.** Les règles légales sont livrées **en brouillon** et doivent être vérifiées puis validées par l'administrateur. Les valeurs sans source fiable sont laissées **vides** (aucune valeur n'est inventée). La convention collective n'est **pas** présumée : elle doit correspondre à l'activité réelle de l'entreprise.

## Contenu

| Dossier | Description |
|---|---|
| `core/` | Moteur métier Kotlin : règles versionnées, grille salariale et carrière, paie (CNSS, IRPP, CSS, HS, nuit), pointage et anomalies, planning 3×8 + poste central, congés, avances et prêts, sécurité et audit chaîné, PDF et Excel, sauvegarde chiffrée, synchronisation. |
| `app/` | Application Android (Jetpack Compose) : base chiffrée (Keystore), biométrie, scan de documents avec OCR et classement automatique, tableaux de bord, assistant RH local. |
| `server/` | Serveur de synchronisation HTTPS (SQLite). |
| `docs/MANUEL_UTILISATEUR.md` | Manuel professionnel en français. |
| `.github/workflows/android.yml` | Tests, APK, serveur et publication des livrables. |

## Construire

```bash
./gradlew :core:test :server:test     # tests du moteur
./gradlew :app:assembleRelease        # APK (nécessite le SDK Android)
./gradlew :server:fatJar              # server/build/libs/smart-rh-server.jar
```

Android Studio : ouvrir le dossier racine (JDK 17). Le module `app` est inclus dès qu'un SDK Android est détecté.

Chaque push lance la CI, qui publie dans **Releases** :

- `SmartRH-Payroll-2027.apk`
- `smart-rh-server.jar`
- `exemple-sauvegarde.srhb`, une base d'exemple chiffrée avec des données de test.

## Garanties

- Une paie validée ou clôturée n'est jamais modifiée automatiquement ; l'assistant IA a un accès en lecture seule.
- Les périodes clôturées sont scellées par empreinte SHA-256 ; le serveur refuse toute modification.
- Les données biométriques brutes ne sont jamais stockées ni synchronisées.
- Le journal d'audit est chaîné et ne peut pas être modifié par les utilisateurs.
