package com.example.zitounaproject.model;

import com.google.firebase.firestore.Exclude;

import java.util.Date;

/**
 * Rendez-vous de pressage demandé par un agriculteur (diagramme de classes : RendezVous).
 * Collection Firestore "rendezVous".
 *
 * <p>Un rendez-vous permet à l'agriculteur de réserver un créneau de pressage à l'avance.
 * Le gestionnaire peut ensuite le confirmer ou le refuser. L'agriculteur peut l'annuler
 * tant qu'il est actif et que la date n'est pas passée.</p>
 *
 * <p>Cycle de vie : EN_ATTENTE_CONFIRMATION → CONFIRME ou REFUSE ; à tout moment → ANNULE.</p>
 */
public class RendezVous {

    /** Identifiant unique du rendez-vous dans Firestore (généré automatiquement). */
    private String id;

    /** UID Firebase de l'agriculteur demandeur. */
    private String agriculteurId;

    /** Nom complet de l'agriculteur (dénormalisé pour affichage). */
    private String agriculteurNom;

    /** Nom de l'exploitation agricole (affiché en priorité). */
    private String nomExploitation;

    /** Numéro de téléphone de contact. */
    private String telephone;

    /** Date et heure de début du créneau choisi. */
    private Date date;

    /** Jour au format yyyy-MM-dd (utilisé pour les requêtes Firestore par jour). */
    private String jour;

    /** Libellé du créneau choisi, ex. "08:00 - 10:00". */
    private String creneau;

    /** Variété d'olives apportée. */
    private String variete;

    /** Quantité estimée en kg (renseignée par l'agriculteur lors de la demande). */
    private double quantiteEstimeeKg;

    /** Remarque libre de l'agriculteur. */
    private String remarque;

    /** Statut courant du rendez-vous (EN_ATTENTE_CONFIRMATION par défaut). */
    private StatutRendezVous statut = StatutRendezVous.EN_ATTENTE_CONFIRMATION;

    /** Motif de refus saisi par le gestionnaire (uniquement quand statut = REFUSE). */
    private String motifRefus;

    /** Date et heure de la demande initiale. */
    private Date dateDemande;

    /** Date et heure à laquelle le gestionnaire a traité la demande (confirmation/refus). */
    private Date dateTraitement;

    /** Identifiant du lot créé à l'arrivée de l'agriculteur (sprint 3, peut être null). */
    private String lotId;

    /**
     * Constructeur vide requis par Firestore pour la désérialisation via réflexion.
     */
    public RendezVous() {
        // Requis par Firestore
    }

    // --- Méthodes du diagramme de classes ---

    /**
     * Confirme le rendez-vous et enregistre la date de traitement.
     * <p>Cette méthode modifie uniquement l'objet en mémoire.
     * Pour persister la confirmation dans Firestore avec notification à l'agriculteur,
     * utiliser {@link com.example.zitounaproject.data.RendezVousRepository#confirmer}.</p>
     */
    public void confirmer() {
        statut = StatutRendezVous.CONFIRME;
        // On horodate le moment de la décision du gestionnaire
        dateTraitement = new Date();
    }

    /**
     * Refuse le rendez-vous avec un motif et enregistre la date de traitement.
     * <p>Cette méthode modifie uniquement l'objet en mémoire.
     * Pour persister le refus dans Firestore avec notification à l'agriculteur,
     * utiliser {@link com.example.zitounaproject.data.RendezVousRepository#refuser}.</p>
     *
     * @param motif le motif du refus à communiquer à l'agriculteur (ne doit pas être vide)
     */
    public void refuser(String motif) {
        statut = StatutRendezVous.REFUSE;
        motifRefus = motif;
        dateTraitement = new Date();
    }

    /**
     * Annule le rendez-vous et enregistre la date.
     * <p>L'annulation peut être initiée par l'agriculteur (via l'appli) ou par le gestionnaire.
     * Vérifier d'abord {@link #isAnnulable()} avant d'appeler cette méthode.</p>
     */
    public void annuler() {
        statut = StatutRendezVous.ANNULE;
        dateTraitement = new Date();
    }

    /**
     * Vérifie si ce rendez-vous peut encore être annulé.
     * <p>Un rendez-vous est annulable si :
     * <ul>
     *   <li>son statut est EN_ATTENTE_CONFIRMATION ou CONFIRME (pas déjà refusé/annulé)</li>
     *   <li>ET sa date est dans le futur (on ne peut pas annuler un créneau passé)</li>
     * </ul></p>
     * <p>Annoté {@code @Exclude} pour ne pas être persisté dans Firestore.</p>
     *
     * @return true si le rendez-vous peut être annulé par l'agriculteur
     */
    @Exclude
    public boolean isAnnulable() {
        // Le statut doit être actif (en attente ou confirmé)
        boolean actif = statut == StatutRendezVous.EN_ATTENTE_CONFIRMATION
                || statut == StatutRendezVous.CONFIRME;
        // ET la date doit être dans le futur
        return actif && date != null && date.after(new Date());
    }

    /**
     * Vérifie si le rendez-vous est encore "actif" (en attente ou confirmé).
     * <p>Utilisé pour filtrer les rendez-vous à afficher dans l'onglet actif de l'agriculteur.
     * Annoté {@code @Exclude} pour ne pas être persisté dans Firestore.</p>
     *
     * @return true si le statut est EN_ATTENTE_CONFIRMATION ou CONFIRME
     */
    @Exclude
    public boolean isActif() {
        return statut == StatutRendezVous.EN_ATTENTE_CONFIRMATION || statut == StatutRendezVous.CONFIRME;
    }

    /**
     * Retourne le nom à afficher pour identifier l'agriculteur dans les listes du gestionnaire.
     * <p>Priorité : nomExploitation > agriculteurNom > "" (chaîne vide).</p>
     * <p>Annoté {@code @Exclude} car c'est un calcul dérivé, non stocké dans Firestore.</p>
     *
     * @return le nom d'affichage de l'agriculteur
     */
    @Exclude
    public String getNomAffichage() {
        // On préfère le nom de l'exploitation s'il est renseigné et non vide
        if (nomExploitation != null && !nomExploitation.trim().isEmpty()) return nomExploitation;
        return agriculteurNom != null ? agriculteurNom : "";
    }

    // --- Getters / setters ---

    /** @return l'identifiant Firestore du rendez-vous */
    public String getId() { return id; }
    /** @param id l'identifiant Firestore à affecter */
    public void setId(String id) { this.id = id; }

    /** @return l'UID Firebase de l'agriculteur demandeur */
    public String getAgriculteurId() { return agriculteurId; }
    /** @param agriculteurId l'UID Firebase à affecter */
    public void setAgriculteurId(String agriculteurId) { this.agriculteurId = agriculteurId; }

    /** @return le nom complet de l'agriculteur */
    public String getAgriculteurNom() { return agriculteurNom; }
    /** @param agriculteurNom le nom à affecter */
    public void setAgriculteurNom(String agriculteurNom) { this.agriculteurNom = agriculteurNom; }

    /** @return le nom de l'exploitation agricole */
    public String getNomExploitation() { return nomExploitation; }
    /** @param nomExploitation le nom de l'exploitation */
    public void setNomExploitation(String nomExploitation) { this.nomExploitation = nomExploitation; }

    /** @return le numéro de téléphone de l'agriculteur */
    public String getTelephone() { return telephone; }
    /** @param telephone le numéro à affecter */
    public void setTelephone(String telephone) { this.telephone = telephone; }

    /** @return la date et heure de début du créneau */
    public Date getDate() { return date; }
    /** @param date la date du créneau à affecter */
    public void setDate(Date date) { this.date = date; }

    /** @return le jour au format "yyyy-MM-dd" */
    public String getJour() { return jour; }
    /** @param jour la clé du jour à affecter */
    public void setJour(String jour) { this.jour = jour; }

    /** @return le libellé du créneau, ex. "08:00 - 10:00" */
    public String getCreneau() { return creneau; }
    /** @param creneau le libellé du créneau à affecter */
    public void setCreneau(String creneau) { this.creneau = creneau; }

    /** @return la variété d'olives */
    public String getVariete() { return variete; }
    /** @param variete la variété à affecter */
    public void setVariete(String variete) { this.variete = variete; }

    /** @return la quantité estimée en kg */
    public double getQuantiteEstimeeKg() { return quantiteEstimeeKg; }
    /** @param quantiteEstimeeKg la quantité estimée à affecter */
    public void setQuantiteEstimeeKg(double quantiteEstimeeKg) { this.quantiteEstimeeKg = quantiteEstimeeKg; }

    /** @return la remarque libre de l'agriculteur */
    public String getRemarque() { return remarque; }
    /** @param remarque la remarque à affecter */
    public void setRemarque(String remarque) { this.remarque = remarque; }

    /** @return le statut courant du rendez-vous */
    public StatutRendezVous getStatut() { return statut; }
    /** @param statut le statut à affecter */
    public void setStatut(StatutRendezVous statut) { this.statut = statut; }

    /** @return le motif de refus, ou null si non refusé */
    public String getMotifRefus() { return motifRefus; }
    /** @param motifRefus le motif de refus à enregistrer */
    public void setMotifRefus(String motifRefus) { this.motifRefus = motifRefus; }

    /** @return la date et heure de la demande initiale */
    public Date getDateDemande() { return dateDemande; }
    /** @param dateDemande la date de demande à affecter */
    public void setDateDemande(Date dateDemande) { this.dateDemande = dateDemande; }

    /** @return la date à laquelle le gestionnaire a traité ce rendez-vous */
    public Date getDateTraitement() { return dateTraitement; }
    /** @param dateTraitement la date de traitement à affecter */
    public void setDateTraitement(Date dateTraitement) { this.dateTraitement = dateTraitement; }

    /** @return l'ID du lot créé lors de l'arrivée de l'agriculteur, ou null si aucun */
    public String getLotId() { return lotId; }
    /** @param lotId l'ID du lot à associer */
    public void setLotId(String lotId) { this.lotId = lotId; }
}
