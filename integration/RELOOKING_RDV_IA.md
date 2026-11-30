# RDV, scan et résultat IA — livraison du 29 novembre 2026

Branche : `feature/ia-olives-modele-B`. Aucun push, aucun entraînement. Les cinq fichiers du modèle B (TFLite, contrat, labels, OliveDetector, DetectionCore) sont inchangés, vérifiés par SHA256 avant/après. Les anciennes livraisons restent conservées.

## Parcours livré

RDV → Réserver un créneau → **Échantillonnage de Pesée**, après **Calcul prédictif** et avant **Remarque pour l’huilerie**. Cette position regroupe les informations de l’échantillon avant la remarque et l’envoi. Les champs date/créneau/variété/quantité, leurs règles et leur calcul indicatif sont conservés.

La carte propose une capture externe plein format avec FileProvider, ou la galerie système. Le badge passe de « À prélever » à « Échantillon prélevé » uniquement après chargement réussi. Les copies de travail conservent les pixels décodés au format PNG, sans pertes JPEG répétées.

Le bouton ouvre **OliveAnalysisActivity existante**, adaptée en deux vues : scan CameraX puis bilan. L’aperçu RGB est réel, avec guide décoratif, capture centrale, galerie et éclairage si le matériel le permet. Les statistiques de prévisualisation proviennent de l’inférence sur une image environ toutes les 1,5 secondes, sans promesse de FPS. Le modèle reçoit l’image entière ; le guide n’est pas une segmentation de la zone d’analyse. La capture déclenche l’inférence réelle et un indicateur de chargement.

Les boutons IA d’Onboarding et LotDetail sont retirés. La carte du Dashboard agriculteur reste accessible.

## Valeurs affichées

Nombre de propositions après le regroupement d’affichage existant ; nombre et pourcentage des classes proposées saine/défectueuse ; nombre de propositions incertaines. Les incertaines restent incluses dans leur classe proposée : le texte le précise. Le « score de pureté indicatif » est exactement `100 × propositions saines / total`, jamais une moyenne de confiance ni une qualité d’huile. Aucun score si le total est nul ou si l’image est rejetée.

Exemple réellement exécuté sur `D:\olives\train\Abîmée\fly5.jpg` : 18 propositions, 15 de classe saine et 3 défectueuses, dont 11 incertaines ; ratio sain 83,3 %. Ce résultat illustre aussi les erreurs restantes : des fruits visiblement abîmés sont proposés sains. Ce ratio ne prouve donc aucune fiabilité agronomique. Aucun nouveau score de précision n’a été évalué.

Non affichés dans le scan/bilan : variété, maturité/véraison, taux de mouche, sous-types de taches, acidité, polyphénols, rendement d’extraction précis, NIRS, certification réglementaire et « 60 FPS ». L’estimation métier en litres déjà présente dans le formulaire RDV est conservée comme demandé ; elle ne provient pas de l’IA.

## Retour au RDV et association

« Utiliser cet échantillon » retourne la photo et le bilan au **brouillon local**. Il n’envoie aucun résultat dans Firestore ni dans la réservation. Le texte le précise dans le résultat et dans le formulaire. Un résultat vide/rejeté ne peut pas être associé.

Le lot n’existe qu’à sa réception par le gestionnaire (`EnregistrerLotActivity` → `LotRepository.enregistrer`), après le RDV. Il n’y a donc pas de bouton trompeur « Associer au lot » à ce stade. Pour une future association persistante : faire confirmer les propositions par le gestionnaire à la réception, puis rattacher un document d’analyse au lot créé, avec identifiant du modèle et provenance de la photo, sans modifier automatiquement la qualité métier. Cette évolution de schéma n’est pas réalisée ici.

## Vérification

- Compilation Java 21 par `integration/build_local.ps1` : réussie ; APK et APK de tests construits.
- **20 tests unitaires, 0 échec** ; ratios, cas vide et tests métier existants inclus.
- **7 tests instrumentés réussis** sur l’émulateur de test `emulator-5554`, dont inférence de référence, retour au brouillon RDV, photo rejetée sans score ni association, et photos personnelles.
- Parcours manuel sur **Pixel_7 API 34, emulator-5556** : galerie → carte RDV → scan → résultat → retour au brouillon, réussi sans envoyer de réservation.
- Capture CameraX réelle de la scène virtuelle : aucune détection, « impossible de conclure », aucun score. Il s’agit d’une pièce virtuelle, pas de vraies olives vues par un téléphone.
- Capture externe depuis la carte RDV : JPEG 1440 × 1920, retour et chargement réussis.
- Le gestionnaire de permissions **com.google.android.permissioncontroller** a planté lors du premier dialogue (`permission_controller_error.log`). Pour poursuivre le test, permission caméra accordée par `adb shell pm grant`. Le dialogue interactif n’est donc pas validé sur cet émulateur ; aucune preuve d’un plantage de ZitounaFlow dans cet incident.
- Aucun test sur téléphone réel. Pas de nouvel entraînement ni d’amélioration revendiquée du modèle.

## Fichiers et captures

Liste complète des fichiers applicatifs modifiés/créés : `redesign_files.txt` (chemins absolus). Principaux :

- `app/src/main/java/com/example/zitounaproject/ui/agriculteur/DemandeRdvActivity.java`
- `app/src/main/res/layout/activity_demande_rdv.xml`
- `app/src/main/java/com/example/zitounaproject/ai/OliveAnalysisActivity.kt`
- `app/src/main/res/layout/activity_olive_analysis.xml`
- Nouveaux `OlivePhotoIO.kt`, `DetectionSummary.kt`, `ResultView.kt`, `ScanFrameView.kt`, ressources visuelles et chaînes françaises.
- Suppression des deux anciens boutons dans les activités/layouts Onboarding et LotDetail ; ajout des dépendances CameraX 1.4.2 et de la permission caméra.

APK individuel : `ZitounaFlow-B-rdv-scan-debug.apk`. Empreinte et résultats structurés : `redesign_delivery.json`.

Captures dans `redesign_captures/` :

- `01_rdv_echantillon.png`
- `02_scan_camera.png`
- `03_resultat_photo.png` et `04_resultat_repartition.png`
- `05_retour_brouillon.png`
- `capture_camera_sans_olive.png`

La quatrième maquette annoncée n’était pas jointe ; le bilan reprend la palette crème/olive/or et les cartes des images reçues.

Références techniques : [aperçu CameraX](https://developer.android.com/media/camera/camerax/preview), [capture et cycle de vie](https://developer.android.com/codelabs/camerax-getting-started), [conversion ImageProxy](https://developer.android.com/reference/androidx/camera/core/ImageProxy).
