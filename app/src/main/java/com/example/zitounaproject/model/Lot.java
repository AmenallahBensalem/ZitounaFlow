package com.example.zitounaproject.model;

import androidx.annotation.Nullable;

import com.google.firebase.firestore.Exclude;

import java.util.Date;

/**
 * Lot d'olives déposé à l'huilerie (diagramme de classes : Lot).
 * Collection Firestore "lots" ; l'historique des statuts est dans la sous-collection "historique".
 *
 * <p>Un lot est créé par le gestionnaire lors de la réception des olives d'un agriculteur.
 * Il suit un cycle de vie séquentiel via {@link StatutLot} :
 * RECEPTIONNE → EN_ATTENTE → EN_TRAITEMENT → PRET_A_RECUPERER.</p>
 *
 * <p>Les champs de file d'attente (positionFile, debutEstime, finEstimee) sont calculés
 * automatiquement par {@link com.example.zitounaproject.data.LotRepository#recalculerFile}
 * après chaque modification et ne doivent pas être modifiés directement.</p>
 */
public class Lot {

    /** Identifiant unique du lot dans Firestore (généré automatiquement). */
    private String id;

    /** Numéro lisible, ex. "LOT-012" (généré par compteur atomique dans Firestore). */
    private String numero;

    // Propriétaire (un lot est rattaché à un seul agriculteur ; null pour un apport sans compte)
    /** UID Firebase de l'agriculteur propriétaire, ou null si apport sans compte. */
    private String agriculteurId;

    /** Nom complet de l'agriculteur (dénormalisé pour affichage sans requête JOIN). */
    private String agriculteurNom;

    /** Nom de l'exploitation agricole (affiché en priorité sur le nom de l'agriculteur). */
    private String nomExploitation;

    /** Numéro de téléphone de l'agriculteur. */
    private String telephone;

    /** ID du rendez-vous associé à ce lot (peut être null pour les apports directs). */
    private String rendezVousId;

    // Pesée et spécifications
    /** Variété d'olives : Chétoui, Chemlali, Picholine, Mixte. */
    private String variete;

    /** Type de contenant : caisse, sac, benne, etc. */
    private String typeContenant;

    /** Poids brut (contenant + olives) en kg. */
    private double poidsBrutKg;

    /** Poids de l'emballage vide (tare) en kg. */
    private double tareKg;

    /** Poids net d'olives (kg) = poidsBrutKg - tareKg. */
    private double poidsKg;

    /** Région d'origine des olives (saisie libre). */
    private String origine;

    /** Remarque libre saisie par le gestionnaire lors de la réception. */
    private String remarque;

    /** Date et heure de réception du lot à l'huilerie. */
    private Date dateReception;

    // File d'attente
    /** Statut courant dans le cycle de vie du lot (RECEPTIONNE par défaut). */
    private StatutLot statut = StatutLot.RECEPTIONNE;

    /** Ordre dans la file : plus petit = passe plus tôt. Initialisé à System.currentTimeMillis(). */
    private double ordreFile;

    /** Vrai si le gestionnaire a marqué ce lot comme prioritaire (passe en tête). */
    private boolean prioritaire;

    /** Position actuelle dans la file : 0 = en traitement, 1 = prochain lot, etc. */
    private int positionFile;

    /** Temps d'attente estimé avant le début du traitement (minutes). */
    private int tempsAttenteEstimeMin;

    /** Date et heure estimées du début du traitement (calculé par FileAttenteCalculator). */
    private Date debutEstime;

    /** Date et heure estimées de la fin du traitement (calculé par FileAttenteCalculator). */
    private Date finEstimee;

    /** Date du dernier recalcul des estimations (permet de détecter les estimations périmées). */
    private Date dateEstimation;

    /** Date et heure réelles du début du traitement (renseignée au passage EN_TRAITEMENT). */
    private Date dateDebutTraitement;

    /** Qualité validée par le gestionnaire après l'analyse IA (sprint 6). */
    private QualiteOlive qualite;

    // Production (sprint 4)
    /** Quantité d'huile produite (litres), renseignée à la fin du traitement. */
    private Double quantiteHuileL;

    /** Rendement en % = quantiteHuileL / poidsKg × 100 (calculé et stocké). */
    private Double rendementPourcent;

    /** Date et heure réelles de la fin du traitement. */
    private Date dateFinTraitement;

    /** Date et heure à laquelle l'agriculteur est venu récupérer son huile. */
    private Date dateRecuperation;

    /**
     * Constructeur vide requis par Firestore pour la désérialisation automatique
     * (Firestore crée l'objet via réflexion, sans arguments).
     */
    public Lot() {
        // Requis par Firestore
    }

    // --- Méthodes du diagramme de classes ---

    /**
     * Change le statut du lot sans vérification ni historique.
     * <p><b>Attention :</b> cette méthode ne persiste rien dans Firestore.
     * Pour changer le statut avec persistance et historique, utiliser
     * {@link com.example.zitounaproject.data.LotRepository#avancerStatut}.</p>
     *
     * @param nouveau le nouveau statut à affecter
     */
    public void changerStatut(StatutLot nouveau) {
        this.statut = nouveau;
    }

    /**
     * Calcule le rendement de pressage : litres d'huile produits pour 100 kg d'olives.
     * <p>Formule : rendement (%) = quantiteHuileL / poidsKg × 100</p>
     * <p>Un bon rendement se situe entre {@link Creneaux#RENDEMENT_MIN} et {@link Creneaux#RENDEMENT_MAX}
     * litres pour 100 kg.</p>
     *
     * @return le rendement en pourcentage, ou 0 si les données sont manquantes
     */
    public double calculerRendement() {
        // On évite la division par zéro si le poids est nul
        if (quantiteHuileL == null || poidsKg <= 0) return 0;
        return quantiteHuileL / poidsKg * 100;
    }

    /**
     * Estime les minutes d'attente restantes avant le début du traitement de ce lot.
     * <p>Si la date de début estimée est disponible, on calcule la différence avec l'heure actuelle.
     * Sinon on renvoie la valeur stockée {@link #tempsAttenteEstimeMin} (issue du dernier recalcul).</p>
     *
     * @return les minutes restantes (au minimum 0, jamais négatif)
     */
    public int estimerAttente() {
        // Préférence : calculer dynamiquement à partir de debutEstime pour être plus précis
        if (debutEstime == null) return tempsAttenteEstimeMin;
        long ms = debutEstime.getTime() - System.currentTimeMillis();
        // Math.max(0, ...) : on ne renvoie jamais un temps négatif
        return (int) Math.max(0, Math.round(ms / 60000.0));
    }

    // --- Calculs utilitaires (non enregistrés en Firestore) ---

    /**
     * Durée estimée du traitement en minutes, selon la capacité de la machine.
     * <p>Formule : durée (min) = poidsKg / capacité (kg/h) × 60</p>
     * <p>La capacité {@link Creneaux#CAPACITE_MACHINE_KG_H} est de 1 000 kg/h, donc un lot
     * de 500 kg prend environ 30 minutes.</p>
     *
     * @return la durée estimée du traitement en minutes (arrondie à l'entier le plus proche)
     */
    public int dureeTraitementMin() {
        return (int) Math.round(poidsKg / Creneaux.CAPACITE_MACHINE_KG_H * 60);
    }

    /**
     * Calcule l'avancement du traitement, entre 0.0 (début) et 0.99 (presque fini).
     * <p>Uniquement significatif quand le statut est EN_TRAITEMENT.
     * Utilisé pour afficher une barre de progression dans l'interface.</p>
     * <p>On plafonne à 0.99 (jamais 1.0) : c'est le gestionnaire qui valide la fin en saisissant
     * la quantité d'huile.</p>
     *
     * @return progression entre 0.0 et 0.99, ou 0.0 si le lot n'est pas en traitement
     */
    public double progressionTraitement() {
        // Pré-condition : le lot doit être EN_TRAITEMENT et la date de début connue
        if (statut != StatutLot.EN_TRAITEMENT || dateDebutTraitement == null) return 0;
        // Temps écoulé depuis le début du traitement, en minutes
        double ecoule = (System.currentTimeMillis() - dateDebutTraitement.getTime()) / 60000.0;
        // On protège contre une durée de 0 (lot de poids nul)
        int duree = Math.max(1, dureeTraitementMin());
        // Clamp entre 0 et 0.99 : la progression ne peut pas dépasser 99%
        return Math.max(0, Math.min(0.99, ecoule / duree));
    }

    /**
     * Minutes restantes avant la fin estimée du traitement.
     * <p>Formule : minutesRestantes = duréeTotale × (1 - progression)</p>
     *
     * @return les minutes restantes (peut être 0 si le traitement est presque terminé)
     */
    public int minutesRestantesTraitement() {
        return (int) Math.round(dureeTraitementMin() * (1 - progressionTraitement()));
    }

    /**
     * Retourne le nom à afficher pour identifier le producteur.
     * <p>Priorité : nomExploitation > agriculteurNom > "Producteur" (valeur par défaut).</p>
     * <p>Annoté {@code @Exclude} car c'est un calcul dérivé, non stocké dans Firestore.</p>
     *
     * @return le nom du producteur à afficher dans l'interface
     */
    @Exclude
    public String getNomProducteur() {
        // On préfère le nom de l'exploitation s'il est renseigné
        if (nomExploitation != null && !nomExploitation.trim().isEmpty()) return nomExploitation;
        // Sinon on revient sur le nom de l'agriculteur
        return agriculteurNom != null ? agriculteurNom : "Producteur";
    }

    /**
     * Vérifie si l'huile est prête mais pas encore récupérée par l'agriculteur.
     * <p>Condition : statut = PRET_A_RECUPERER et dateRecuperation non renseignée.</p>
     * <p>Annoté {@code @Exclude} pour ne pas être persisté dans Firestore.</p>
     *
     * @return true si le lot attend sa récupération
     */
    @Exclude
    public boolean isEnAttenteDeRecuperation() {
        return statut == StatutLot.PRET_A_RECUPERER && dateRecuperation == null;
    }

    /**
     * Vérifie si le lot est encore "en cours" de traitement côté huilerie.
     * <p>Un lot est en cours s'il est dans la file d'attente OU si l'huile est prête mais non récupérée.
     * Utilisé pour filtrer les lots actifs dans la vue de l'agriculteur.</p>
     *
     * @return true si le lot n'a pas encore été entièrement clôturé
     */
    @Exclude
    public boolean isEnCours() {
        // Deux cas : encore dans la file, ou huile prête mais pas encore récupérée
        return (statut != null && statut.estDansLaFile()) || isEnAttenteDeRecuperation();
    }

    /**
     * Vérifie si ce lot a été enregistré sans compte agriculteur (apport anonyme).
     * <p>Un lot sans compte peut être enregistré quand l'agriculteur n'est pas inscrit
     * dans l'application ; ses coordonnées sont saisies manuellement.</p>
     *
     * @return true si agriculteurId est null (lot sans compte lié)
     */
    @Exclude
    public boolean isSansCompte() {
        return agriculteurId == null;
    }

    // --- Getters / setters (générés automatiquement, utilisés par Firestore) ---

    /** @return l'identifiant Firestore du lot */
    public String getId() { return id; }
    /** @param id l'identifiant Firestore à affecter */
    public void setId(String id) { this.id = id; }

    /** @return le numéro lisible du lot (ex. "LOT-012") */
    public String getNumero() { return numero; }
    /** @param numero le numéro séquentiel formaté à affecter */
    public void setNumero(String numero) { this.numero = numero; }

    /** @return l'UID Firebase de l'agriculteur, ou null si apport sans compte */
    public String getAgriculteurId() { return agriculteurId; }
    /** @param agriculteurId l'UID Firebase à affecter */
    public void setAgriculteurId(String agriculteurId) { this.agriculteurId = agriculteurId; }

    /** @return le nom complet de l'agriculteur (dénormalisé) */
    public String getAgriculteurNom() { return agriculteurNom; }
    /** @param agriculteurNom le nom à affecter */
    public void setAgriculteurNom(String agriculteurNom) { this.agriculteurNom = agriculteurNom; }

    /** @return le nom de l'exploitation agricole */
    public String getNomExploitation() { return nomExploitation; }
    /** @param nomExploitation le nom de l'exploitation à affecter */
    public void setNomExploitation(String nomExploitation) { this.nomExploitation = nomExploitation; }

    /** @return le numéro de téléphone de l'agriculteur */
    public String getTelephone() { return telephone; }
    /** @param telephone le numéro à affecter */
    public void setTelephone(String telephone) { this.telephone = telephone; }

    /** @return l'ID du rendez-vous associé, ou null si aucun */
    public String getRendezVousId() { return rendezVousId; }
    /** @param rendezVousId l'ID du rendez-vous à associer */
    public void setRendezVousId(String rendezVousId) { this.rendezVousId = rendezVousId; }

    /** @return la variété d'olives */
    public String getVariete() { return variete; }
    /** @param variete la variété à affecter */
    public void setVariete(String variete) { this.variete = variete; }

    /** @return le type de contenant utilisé */
    public String getTypeContenant() { return typeContenant; }
    /** @param typeContenant le type de contenant à affecter */
    public void setTypeContenant(String typeContenant) { this.typeContenant = typeContenant; }

    /** @return le poids brut (contenant + olives) en kg */
    public double getPoidsBrutKg() { return poidsBrutKg; }
    /** @param poidsBrutKg le poids brut en kg */
    public void setPoidsBrutKg(double poidsBrutKg) { this.poidsBrutKg = poidsBrutKg; }

    /** @return la tare (poids de l'emballage vide) en kg */
    public double getTareKg() { return tareKg; }
    /** @param tareKg la tare en kg */
    public void setTareKg(double tareKg) { this.tareKg = tareKg; }

    /** @return le poids net d'olives en kg */
    public double getPoidsKg() { return poidsKg; }
    /** @param poidsKg le poids net en kg */
    public void setPoidsKg(double poidsKg) { this.poidsKg = poidsKg; }

    /** @return la région d'origine des olives */
    public String getOrigine() { return origine; }
    /** @param origine la région d'origine */
    public void setOrigine(String origine) { this.origine = origine; }

    /** @return la remarque libre saisie par le gestionnaire */
    public String getRemarque() { return remarque; }
    /** @param remarque la remarque à sauvegarder */
    public void setRemarque(String remarque) { this.remarque = remarque; }

    /** @return la date et heure de réception à l'huilerie */
    public Date getDateReception() { return dateReception; }
    /** @param dateReception la date de réception à affecter */
    public void setDateReception(Date dateReception) { this.dateReception = dateReception; }

    /** @return le statut courant dans le cycle de vie */
    public StatutLot getStatut() { return statut; }
    /** @param statut le nouveau statut */
    public void setStatut(StatutLot statut) { this.statut = statut; }

    /** @return l'ordre de passage dans la file (valeur numérique, plus petit = prioritaire) */
    public double getOrdreFile() { return ordreFile; }
    /** @param ordreFile la valeur d'ordre à affecter */
    public void setOrdreFile(double ordreFile) { this.ordreFile = ordreFile; }

    /** @return true si le lot a été marqué prioritaire par le gestionnaire */
    public boolean isPrioritaire() { return prioritaire; }
    /** @param prioritaire true pour marquer le lot prioritaire */
    public void setPrioritaire(boolean prioritaire) { this.prioritaire = prioritaire; }

    /** @return la position dans la file (0 = en cours de traitement) */
    public int getPositionFile() { return positionFile; }
    /** @param positionFile la position à affecter */
    public void setPositionFile(int positionFile) { this.positionFile = positionFile; }

    /** @return le temps d'attente estimé en minutes (calculé par FileAttenteCalculator) */
    public int getTempsAttenteEstimeMin() { return tempsAttenteEstimeMin; }
    /** @param tempsAttenteEstimeMin le temps d'attente en minutes */
    public void setTempsAttenteEstimeMin(int tempsAttenteEstimeMin) { this.tempsAttenteEstimeMin = tempsAttenteEstimeMin; }

    /** @return la date estimée du début du traitement, ou null si non encore calculée */
    @Nullable
    public Date getDebutEstime() { return debutEstime; }
    /** @param debutEstime la date estimée de début */
    public void setDebutEstime(Date debutEstime) { this.debutEstime = debutEstime; }

    /** @return la date estimée de fin du traitement, ou null si non encore calculée */
    @Nullable
    public Date getFinEstimee() { return finEstimee; }
    /** @param finEstimee la date estimée de fin */
    public void setFinEstimee(Date finEstimee) { this.finEstimee = finEstimee; }

    /** @return la date du dernier recalcul des estimations */
    public Date getDateEstimation() { return dateEstimation; }
    /** @param dateEstimation la date du recalcul à affecter */
    public void setDateEstimation(Date dateEstimation) { this.dateEstimation = dateEstimation; }

    /** @return la date réelle du début du traitement */
    public Date getDateDebutTraitement() { return dateDebutTraitement; }
    /** @param dateDebutTraitement la date réelle de début */
    public void setDateDebutTraitement(Date dateDebutTraitement) { this.dateDebutTraitement = dateDebutTraitement; }

    /** @return la qualité des olives validée par analyse IA, ou null si non analysé */
    @Nullable
    public QualiteOlive getQualite() { return qualite; }
    /** @param qualite la qualité à affecter */
    public void setQualite(QualiteOlive qualite) { this.qualite = qualite; }

    /** @return la quantité d'huile produite en litres, ou null si non encore traitée */
    @Nullable
    public Double getQuantiteHuileL() { return quantiteHuileL; }
    /** @param quantiteHuileL la quantité d'huile en litres */
    public void setQuantiteHuileL(Double quantiteHuileL) { this.quantiteHuileL = quantiteHuileL; }

    /** @return le rendement en pourcentage (stocké, calculé via calculerRendement()), ou null */
    @Nullable
    public Double getRendementPourcent() { return rendementPourcent; }
    /** @param rendementPourcent le rendement à stocker */
    public void setRendementPourcent(Double rendementPourcent) { this.rendementPourcent = rendementPourcent; }

    /** @return la date réelle de fin du traitement */
    public Date getDateFinTraitement() { return dateFinTraitement; }
    /** @param dateFinTraitement la date réelle de fin */
    public void setDateFinTraitement(Date dateFinTraitement) { this.dateFinTraitement = dateFinTraitement; }

    /** @return la date à laquelle l'agriculteur a récupéré son huile */
    public Date getDateRecuperation() { return dateRecuperation; }
    /** @param dateRecuperation la date de récupération à enregistrer */
    public void setDateRecuperation(Date dateRecuperation) { this.dateRecuperation = dateRecuperation; }
}
