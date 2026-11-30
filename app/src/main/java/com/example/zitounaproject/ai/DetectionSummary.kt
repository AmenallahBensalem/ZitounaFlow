package com.example.zitounaproject.ai

/**
 * Résumé statistique d'une liste de détections affichées.
 *
 * Attention : ces compteurs décrivent les propositions visuelles du modèle,
 * ils ne constituent pas un score de qualité certifié de l'huile.
 *
 * @param healthy    Nombre de détections classées "saine" (cls == 0).
 * @param defective  Nombre de détections classées "défectueuse" (cls == 1).
 * @param uncertain  Nombre de détections marquées ambiguës (chevauchement inter-classe ou score faible).
 */
/** Counts displayed proposals, including uncertain ones; never a certified quality score. */
data class DetectionSummary(val healthy: Int, val defective: Int, val uncertain: Int) {

    /** Nombre total de détections (saines + défectueuses ; les incertaines sont déjà comptées dans l'une des deux). */
    val total: Int get() = healthy + defective

    /**
     * Pourcentage d'olives saines parmi le total (null si aucune détection).
     * Exemple : 7 saines sur 10 → 70.0.
     */
    val healthyPercent: Double? get() = if(total == 0) null else 100.0 * healthy / total

    /**
     * Pourcentage d'olives défectueuses parmi le total (null si aucune détection).
     * Exemple : 3 défectueuses sur 10 → 30.0.
     */
    val defectivePercent: Double? get() = if(total == 0) null else 100.0 * defective / total

    companion object {
        /**
         * Crée un [DetectionSummary] à partir d'une liste de [Detection].
         * Compte séparément les saines (cls==0), les défectueuses (cls==1) et les incertaines.
         */
        fun from(detections: List<Detection>) = DetectionSummary(
            detections.count { it.cls == 0 },
            detections.count { it.cls == 1 },
            detections.count { it.uncertain })
    }
}
