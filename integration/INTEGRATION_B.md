# Intégration B dans ZitounaFlow — 29 novembre 2026

## Projet et périmètre

Dépôt : https://github.com/zeineb-bahloul/ZitounaFlow, clone dans `D:\ZitounaFlow\zitounaCode`, branche `feature/ia-olives-modele-B`. Aucun push. Les livraisons dans `D:\ZitounaFlow_phase3` sont utilisées en lecture seule ; aucun entraînement.

Application Java, Views XML, viewBinding et Material 3 ; module `app`, package `com.example.zitounaproject`. Configuration initiale : minSdk 24, compile/targetSdk 37, AGP 9.4.1, Gradle 9.6.0. Kotlin intégré à AGP pour les nouvelles classes. Java 21 remplace la sélection locale Java 25 ; aucun changement d'architecture applicative.

## Écran retenu

La recherche dans le manifeste et les sources ne trouve aucun écran de capture ni de résultat IA, aucun FileProvider ni appel caméra/galerie. `OnboardingActivity` présente l'accueil et l'inscription ; `LotDetailActivity` présente les données métier d'un lot ; `MainActivity` reste le routeur Firebase. Le README annonce une future analyse MobileNetV2, sans implémentation active à remplacer.

Création de `ai/OliveAnalysisActivity`, avec deux accès : accueil et détail du lot. Caméra externe avec URI FileProvider plein format, galerie `ACTION_OPEN_DOCUMENT`, correction EXIF, travail sur un seul exécuteur, chargement visible et fermeture de l'interpréteur après chaque analyse. Les résultats restent locaux : aucune écriture automatique de qualité dans Firestore.

Les classes métier, dépôts de données, authentification, navigation par rôle, calculs de lots et statistiques sont conservés. Aucune ancienne analyse supprimée. Les seules modifications des deux activités existantes sont leurs nouveaux écouteurs de bouton.

## Modèle et affichage

Assets copiés ensemble : `olive_model.tflite`, `model_contract.json`, `labels.txt`. SHA256 du modèle : `95e9be80dc400fbdf7118319d5cd416a07e7162182e61c99fe370a169b45d07b`.

Entrée `[1,3,960,960]`, sortie `[1,6,18900]`, float32, classes 0=saine / 1=defectueuse. Dimensions, seuils 0,05/0,10, NMS par classe 0,70, classes et hash lus depuis le contrat. Géométrie bilinéaire, letterbox, décodage et règle d'incertitude conservés. Runtime unique LiteRT 2.1.0 ; asset non compressé. Pas de permission réseau ajoutée : INTERNET existait pour Firebase.

Boîtes vertes/rouges et orange pour les propositions incertaines, avec libellés. Mention expérimentale permanente, confirmation humaine requise. Photo rejetée : demander une nouvelle photo. Aucune détection : impossible de conclure, jamais « lot sain ». Un score n'est pas une preuve de fiabilité. B n'a qu'une validation de développement d'une source, aucun test indépendant.

## Compilation et reproduction

Java : `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.9-hotspot`.
Le lecteur C disposait de moins de 10 Go : caches Gradle dans `D:\gradle_home`, copie de l'AVD dans `D:\android_avd`. Aucun fichier supprimé sur C. `local.properties` reste local et ignoré par Git.

Depuis ce dossier :

```powershell
pwsh -File integration/build_local.ps1
pwsh -File integration/build_local.ps1 -Tasks connectedDebugAndroidTest
```

Le fichier Firebase fourni par l'utilisateur a été vérifié : package `com.example.zitounaproject`. Il reste local et ignoré par Git. La compilation utilise le plugin Google Services normalement ; aucune désactivation de Firebase ni modification du routeur d'authentification. L'échec initial pour fichier absent est conservé dans `build_tls12.log`.

## Vérifications

Contrôles statiques effectués : XML lisibles, SHA256 conforme, contrat et labels cohérents, répertoires métier `model`, `data`, `util` inchangés. Tests unitaires IA et tests instrumentés ajoutés ; leurs résultats d'exécution seront consignés ci-dessous, sans les confondre avec ceux de l'ancienne démonstration.

Pixel_7 démarre sous API 34 x86_64 depuis sa copie sur D. Une photo de `D:\olives` a été poussée dans `/sdcard/Download/ZitounaFlow`. Trois photos personnelles servent au contrôle qualitatif, provenance dans `qualitative_sources.txt`. Elles ne constituent pas une évaluation annotée. Aucun test sur téléphone réel.

## Résultats mesurés

- `testDebugUnitTest` : **18 tests, 0 échec**, dont 7 IA et 11 tests existants.
- `assembleDebug` : **réussi**, Java 21, Firebase actif. APK livré : `integration/ZitounaFlow-B-integrated-debug.apk` (44 569 488 octets). Son modèle embarqué a le hash attendu et est non compressé. SHA256 APK dans `delivery.json`.
- `connectedDebugAndroidTest` : **6 tests, 0 échec** sur Pixel_7 API 34 x86_64. Un premier passage avait également réussi ; le second corrige uniquement la collecte des captures, car AGP désinstalle l'application après les tests. Les fichiers sont désormais récupérés par le collecteur de sorties de tests.
- Prétraitement et inférence réelle : concordance avec la fixture de référence, 5 détections, mêmes classes, tolérances du test 0,003 sur le score et 1 pixel sur les boîtes. Contrôles d'image trop petite, sombre, claire et uniforme vérifiés. Ce contrôle porte sur une fixture, pas sur une nouvelle évaluation complète des 133 images.
- Lancement normal via `MainActivity` vers l'accueil réussi avec la configuration Firebase fournie. Navigation par le bouton IA vérifiée. Parcours réel du sélecteur système : Downloads → ZitounaFlow → photo → analyse → boîtes, réussi. Aucun compte connecté ni écriture métier effectuée ; connexion à un compte Firebase et règles serveur non testées.
- Caméra externe : déclenchement, validation et retour dans l'application réussis ; fichier JPEG **1440 × 1920**, 64 405 octets via FileProvider. Il s'agit de la scène virtuelle de l'émulateur, pas d'une photo réelle d'olives. Orientation EXIF prise en charge par le code ; pas de validation exhaustive des 8 orientations sur appareils physiques.
- Profil sur une fixture 960 × 720, 2 échauffements puis 5 mesures : médiane **276,15 ms d'inférence**, **444,61 ms pour analyze()**, **272,45 MiB PSS du processus**. analyze() exclut construction/chargement de l'interpréteur et affichage. Ces chiffres concernent cet émulateur logiciel, aucun téléphone réel.

## Captures et limites observées

Dans `integration/captures/` : `launcher_welcome.png` (accueil avec bouton), `analysis.png` (écran IA), `gallery_result.png` (sélection système et résultat), `personal_0.png` à `personal_2.png`, `camera_loaded.png`. Mesures dans `profile_B.json`, contrôle de référence dans `device_smoke.json`, résultats qualitatifs dans `qualitative.json`, journal dans `inference_logcat.txt`.

Les trois photos donnent respectivement 2, 18 et 7 propositions affichées. Sur `fly5.jpg`, certaines olives visiblement abîmées sont proposées « Saine ? », d'autres « Incertain ». Des boîtes partielles et des omissions restent visibles. **La réussite technique des tests ne valide pas la qualité agronomique du modèle.** Aucun pourcentage de précision n'est calculé sur ces photos non annotées.

Une alerte **System UI isn't responding** est apparue après le premier démarrage de l'émulateur (`system_ui_alert.png`). Le bouton Wait l'a fermée ; l'application et les tests ont ensuite répondu. Aucune preuve ne permet d'attribuer cette alerte système à ZitounaFlow. Les animations de cette copie d'AVD ont été désactivées pour les tests. Aucun original d'AVD supprimé.

## Ce qu'il reste à faire côté utilisateur

Ouvrir le projet dans Android Studio ou installer l'APK individuel livré. L'application est déjà installée sur le Pixel_7 de test. Pour tester : accueil → Analyse IA des olives → Choisir une image → Analyser la photo. Ne pas utiliser ces propositions pour accepter automatiquement un lot : validation humaine et validation sur téléphone réel restent nécessaires.

Les nouvelles sources, ressources, assets et tests sont détaillés dans `diff-stat.txt`. Aucun push, aucune modification des checkpoints, datasets ni livraisons précédentes.
