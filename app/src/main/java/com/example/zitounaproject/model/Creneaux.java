package com.example.zitounaproject.model;

import java.util.Calendar;
import java.util.Date;

/**
 * Paramètres de l'huilerie : créneaux de pressage, capacités machine et règles métier.
 *
 * <p>Cette classe utilitaire regroupe toutes les constantes de configuration de l'huilerie
 * et les méthodes de calcul liées aux créneaux. Elle est {@code final} et ne peut pas être
 * instanciée (constructeur privé).</p>
 *
 * <p>Les constantes de capacité sont utilisées par {@link FileAttenteCalculator} pour
 * estimer les temps d'attente.</p>
 */
public final class Creneaux {

    /**
     * Libellés des quatre créneaux de pressage de la journée.
     * Affichés dans les sélecteurs de créneau de la vue de demande de rendez-vous.
     */
    public static final String[] LIBELLES = {
            "08:00 - 10:00", "10:30 - 12:30", "14:00 - 16:00", "16:30 - 18:30"
    };

    /**
     * Heures et minutes de début de chaque créneau, dans le même ordre que {@link #LIBELLES}.
     * Ex. DEBUTS[0] = {8, 0} → créneau du matin commence à 08h00.
     */
    private static final int[][] DEBUTS = {{8, 0}, {10, 30}, {14, 0}, {16, 30}};

    /** Nombre maximal de rendez-vous (en attente + confirmés) par créneau. */
    public static final int CAPACITE_PAR_CRENEAU = 4;

    /** Capacité de réception du quai par jour (kg) : au-delà, le gestionnaire ne peut plus accepter. */
    public static final double CAPACITE_JOUR_KG = 22000;

    /**
     * Capacité moyenne de la machine d'extraction (kg/h).
     * Utilisée pour estimer la durée de traitement d'un lot :
     * durée (h) = poidsKg / CAPACITE_MACHINE_KG_H.
     */
    public static final double CAPACITE_MACHINE_KG_H = 1000;

    /** Poids moyen d'une caisse d'olives standard (kg), pour proposer la quantité estimée. */
    public static final double KG_PAR_CAISSE = 50;

    /** Rendement minimum habituel : 18 L d'huile pour 100 kg d'olives. */
    public static final double RENDEMENT_MIN = 18;

    /** Rendement maximum habituel : 22 L d'huile pour 100 kg d'olives. */
    public static final double RENDEMENT_MAX = 22;

    /** Nombre de jours réservables à l'avance (fenêtre de réservation de 14 jours). */
    public static final int JOURS_RESERVABLES = 14;

    /** Variétés d'olives disponibles dans les formulaires de demande et d'enregistrement. */
    public static final String[] VARIETES = {"Chétoui", "Chemlali", "Picholine", "Mixte"};

    /**
     * Constructeur privé : cette classe ne doit pas être instanciée.
     * Toutes ses méthodes et constantes sont statiques.
     */
    private Creneaux() {
    }

    /**
     * Retourne la clé du compteur de réservations pour un créneau dans le document
     * {@code planning/{jour}} de Firestore.
     * <p>Ex. : index 0 → "s0", index 2 → "s2".</p>
     * <p>Ce nommage permet de stocker les compteurs des 4 créneaux dans un seul document Firestore,
     * réduisant le nombre de requêtes nécessaires.</p>
     *
     * @param index l'indice du créneau (0 à {@link #LIBELLES}.length - 1)
     * @return la clé du champ Firestore pour ce créneau
     */
    public static String cle(int index) {
        return "s" + index;
    }

    /**
     * Retourne l'indice d'un créneau d'après son libellé.
     * <p>Utilisé pour retrouver l'indice à partir de la valeur stockée dans le rendez-vous,
     * afin de mettre à jour le compteur du planning Firestore lors d'une réservation ou d'une annulation.</p>
     *
     * @param libelle le libellé du créneau, ex. "08:00 - 10:00"
     * @return l'indice du créneau dans {@link #LIBELLES}, ou -1 si non trouvé
     */
    public static int indexOf(String libelle) {
        // Recherche séquentielle dans le tableau de libellés
        for (int i = 0; i < LIBELLES.length; i++) {
            if (LIBELLES[i].equals(libelle)) return i;
        }
        return -1; // Créneau inconnu
    }

    /**
     * Calcule la date et l'heure exactes du début du créneau {@code index} pour le jour donné.
     * <p>Ex. : pour le jour 2026-11-17 et l'index 2 (14:00), retourne le 17/11/2026 à 14h00.</p>
     * <p>Utilisé lors de la création d'un rendez-vous pour stocker la date exacte du créneau,
     * ce qui permet de trier chronologiquement et d'afficher l'heure précise à l'agriculteur.</p>
     *
     * @param jour  la date du jour (l'heure est ignorée)
     * @param index l'indice du créneau dans {@link #DEBUTS}
     * @return un objet {@link Date} représentant le début exact du créneau
     */
    public static Date debut(Date jour, int index) {
        Calendar c = Calendar.getInstance();
        c.setTime(jour);
        // On écrase l'heure/minute avec les valeurs du créneau
        c.set(Calendar.HOUR_OF_DAY, DEBUTS[index][0]);
        c.set(Calendar.MINUTE, DEBUTS[index][1]);
        // On remet les secondes et millisecondes à zéro pour avoir une date propre
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }
}
