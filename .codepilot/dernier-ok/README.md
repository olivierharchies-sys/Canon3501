# Canon G3000 (G3501) – application Android

Application Kotlin / Jetpack Compose pour piloter une multifonction Canon PIXMA série G3000 (réservoirs d'encre) en Wi-Fi.

## Compiler
- CI GitHub (`.github/workflows/build.yml`) : APK debug à chaque envoi, puis tests unitaires (informatifs).
- Local : Android Studio → *Open* → racine du dépôt ; téléphone Android 10+ (minSdk 29, arm64) sur le même Wi-Fi.
- Pilote Gutenprint : prébuilt dans `app/src/main/jniLibs` (workflow `native.yml`), sinon compilé par la CI.
- Premier lancement : **Réglages** → adresse IP de l'imprimante → **Tester**.

## Organisation (v3.3)
Navigation basse : **Accueil · Imprimer · Copier · Numériser · Documents**.

| Écran | Contenu |
|---|---|
| Accueil | État, actions rapides, outils, créations, activité → Statistiques |
| Imprimer | Pilote intégré, service Android, Canon PRINT ; papier, mise en page (livret, affiche, planche contact), filigrane, en-tête, pied de page, numéros, miroir, économie d'encre, recto-verso manuel |
| Copier | Originaux A4/A5/photo/carte ID, détection auto, lot ; pilote intégré |
| Numériser | Multipage, multi-documents, livre ouvert (double page), retouche, OCR, PDF/TIFF/JPEG/PNG/WEBP |
| Entretien | Nettoyage, buses (contrôle auto au scanner), étalonnage |
| Créations | Calendrier photo, atelier (cartes, affiches…), papeterie, enveloppes et étiquettes, remplir un PDF |
| Statistiques | Pages par mois, couleur/N&B, papier |

### Automatismes (Réglages)
- Entretien préventif : petite page de couleurs après N jours sans impression.
- Notifications : fin d'impression, bourrage, plus de papier, imprimante injoignable.
- Scan 1 clic : profil mémorisé, via la tuile des réglages rapides ou le raccourci de l'icône.

## Constat sur la G3501
- Ouverts : 80, 443, LPD 515, BJNP UDP 8611 (impression/état) et 8612 (scanner).
- Absents : IPP (631), eSCL, RAW 9100.
- Conséquences : impression par Gutenprint + BJNP ; scan par BJNP 8612 (protocole SANE pixma) ; pas de niveaux d'encre réseau.

## Fichiers principaux
| Fichier | Rôle |
|---|---|
| `Pixma.kt` | Scan BJNP 8612 |
| `Gutenprint.kt` | Pilote intégré, envoi BJNP |
| `Maintenance.kt` | Outils d'entretien (BJL, BJNP, état) |
| `ScanScreen.kt`, `CopyScreen.kt`, `PrintScreen.kt` | Écrans principaux |
| `CalModel.kt`, `CalEngine.kt`, `CalDraw.kt` | Calendrier photo |
| `Auto.kt`, `AutoUi.kt` | Scan 1 clic, suivi d'impression, entretien préventif |
| `Book.kt` | Scan de livre |
| `Paper.kt`, `Mail.kt`, `PdfFill.kt`, `Stats.kt` | Papeterie, courrier, PDF, statistiques |

## Limites connues
- Protocoles Canon non documentés (scan, entretien, état) : comportements déduits par rétro-ingénierie.
- États d'erreur BJNP (bourrage, papier) reconnus par mots-clés : à confirmer sur l'imprimante.
- Remplir un PDF : pages rendues en image 200 dpi (texte d'origine non sélectionnable).
- Scan depuis le chargeur : non géré (vitre uniquement).
