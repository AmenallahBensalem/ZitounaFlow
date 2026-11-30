package com.example.zitounaproject.ai

import kotlin.math.*

/**
 * Résultat d'une détection individuelle renvoyé par le modèle YOLOv8.
 *
 * @param cls        Classe prédite : 0 = saine, 1 = défectueuse.
 * @param score      Confiance maximale entre les deux classes (valeur entre 0 et 1).
 * @param left       Coordonnée gauche de la boîte englobante (en pixels de l'image originale).
 * @param top        Coordonnée haute de la boîte englobante.
 * @param right      Coordonnée droite de la boîte englobante.
 * @param bottom     Coordonnée basse de la boîte englobante.
 * @param margin     Écart absolu entre les scores des deux classes (mesure de la certitude du choix).
 * @param uncertain  Vrai si la détection est ambiguë (score faible ou deux classes proches).
 */
data class Detection(val cls: Int, val score: Float, val left: Float, val top: Float,
    val right: Float, val bottom: Float, val margin: Float, val uncertain: Boolean = false)

/**
 * Paramètres du redimensionnement letterbox appliqué avant l'inférence.
 * Le letterbox maintient le rapport d'aspect en ajoutant des marges grises (valeur 114/255).
 *
 * @param width         Largeur originale de l'image source (pixels).
 * @param height        Hauteur originale de l'image source (pixels).
 * @param resizedWidth  Largeur après mise à l'échelle proportionnelle dans la grille.
 * @param resizedHeight Hauteur après mise à l'échelle proportionnelle dans la grille.
 * @param padX          Marge horizontale (pixels) ajoutée de chaque côté.
 * @param padY          Marge verticale (pixels) ajoutée de chaque côté.
 * @param size          Taille de la grille carrée d'entrée du modèle (par défaut 640×640).
 */
data class Letterbox(val width: Int, val height: Int, val resizedWidth: Int, val resizedHeight: Int,
    val padX: Int, val padY: Int, val size: Int = 640) {
    companion object {
        /**
         * Calcule les paramètres letterbox pour une image de taille [w]×[h].
         * L'échelle est choisie pour que la plus grande dimension tienne dans [size] pixels,
         * puis des marges symétriques complètent la grille carrée.
         */
        fun of(w: Int, h: Int, size: Int = 640): Letterbox {
            require(w > 0 && h > 0)
            val scale = min(size.toDouble()/w, size.toDouble()/h)
            val rw = floor(w*scale+0.5).toInt(); val rh = floor(h*scale+0.5).toInt()
            return Letterbox(w,h,rw,rh,(size-rw)/2,(size-rh)/2,size)
        }
    }
}

/**
 * Noyau de post-traitement du modèle YOLOv8 olive (sans couche d'objectness).
 * Toutes les fonctions sont pures (sans état) et testables hors Android.
 */
object DetectionCore {

    /**
     * Calcule l'IoU (Intersection over Union) entre deux boîtes englobantes [a] et [b].
     * L'IoU mesure le chevauchement : 0 = aucun chevauchement, 1 = boîtes identiques.
     * Utilisée par la NMS pour supprimer les doublons.
     */
    fun iou(a: Detection, b: Detection): Float {
        val intersection = max(0f, min(a.right, b.right) - max(a.left, b.left)) *
                           max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        val union = (a.right-a.left)*(a.bottom-a.top) + (b.right-b.left)*(b.bottom-b.top) - intersection
        return if(union > 0f) intersection/union else 0f
    }

    /**
     * Décode la sortie brute du modèle LiteRT et applique la NMS (Non-Maximum Suppression).
     *
     * Le tenseur de sortie a la forme [1, 6, anchors] où les 6 lignes sont :
     *   cx, cy, w, h (coordonnées normalisées dans la grille letterbox),
     *   p(saine), p(défectueuse) (scores de classe, déjà après sigmoid dans le modèle).
     *
     * @param raw              Tableau plat du tenseur de sortie (taille 6 × anchors).
     * @param lb               Paramètres letterbox pour convertir les coordonnées vers l'image originale.
     * @param confidence       Seuil de confiance minimal par défaut (ignoré si confidenceByClass est fourni).
     * @param nmsIou           Seuil IoU de la NMS : deux boîtes de même classe avec IoU > nmsIou → la moins bonne est supprimée.
     * @param confidenceByClass Seuils de confiance individuels par classe [seuil_saine, seuil_défectueuse].
     * @return Liste des détections filtrées, converties en coordonnées de l'image originale.
     */
    /** Raw LiteRT output: [1,6,anchors], normalized cx,cy,w,h,p(saine),p(defectueuse).
     * No objectness channel and no extra sigmoid. Class-aware NMS matches predict(). */
    fun decode(raw: FloatArray, lb: Letterbox, confidence: Float=.25f, nmsIou: Float=.7f,
        confidenceByClass: FloatArray=floatArrayOf(confidence,confidence)): List<Detection> {
        val anchors=(lb.size/8)*(lb.size/8)+(lb.size/16)*(lb.size/16)+(lb.size/32)*(lb.size/32)
        require(raw.size==6*anchors)
        require(confidenceByClass.size==2 && confidenceByClass.all { it.isFinite() && it in 0f..1f })
        val candidates=ArrayList<Detection>()
        for(i in 0 until anchors) {
            val a=raw[4*anchors+i]; val b=raw[5*anchors+i]; val score=max(a,b)
            val cls=if(b>a) 1 else 0
            if(!score.isFinite() || score<confidenceByClass[cls]) continue
            val x=raw[i]*lb.size; val y=raw[anchors+i]*lb.size
            val w=raw[2*anchors+i]*lb.size; val h=raw[3*anchors+i]*lb.size
            if(!x.isFinite()||!y.isFinite()||!w.isFinite()||!h.isFinite()||w<=0||h<=0) continue
            // NMS réalisée en coordonnées de la grille (avant rétroprojection), pour cohérence avec le Python.
            candidates.add(Detection(cls,score,x-w/2,y-h/2,x+w/2,y+h/2,abs(a-b)))
        }
        // Tri par score décroissant puis suppression des doublons par classe (class-aware NMS).
        val kept=ArrayList<Detection>()
        for(d in candidates.sortedByDescending { it.score }) {
            if(kept.none { it.cls==d.cls && iou(it,d)>nmsIou }) kept.add(d)
            if(kept.size==300) break
        }
        // Rétroprojection : conversion des coordonnées de la grille vers l'image originale.
        val gain=min(lb.size.toFloat()/lb.width,lb.size.toFloat()/lb.height)
        return kept.map { d -> d.copy(
            left=((d.left-lb.padX)/gain).coerceIn(0f,lb.width.toFloat()),
            right=((d.right-lb.padX)/gain).coerceIn(0f,lb.width.toFloat()),
            top=((d.top-lb.padY)/gain).coerceIn(0f,lb.height.toFloat()),
            bottom=((d.bottom-lb.padY)/gain).coerceIn(0f,lb.height.toFloat()))
        }.filter { it.right>it.left && it.bottom>it.top }
    }

    /**
     * Prépare la liste de détections pour l'affichage en gérant les cas ambigus.
     *
     * Politique d'affichage (non apprise par le modèle) :
     * - Si deux boîtes de classes différentes se chevauchent fortement (IoU > 0,7),
     *   la boîte la mieux scorée est gardée mais marquée "uncertain" (couleur orange).
     * - Une boîte est également marquée "uncertain" si son score < 0,5 ou sa marge < 0,15.
     *
     * @param raw Détections issues de [decode], triées par score décroissant.
     * @return Liste filtrée prête pour [ResultView.show].
     */
    /** UI policy, not a calibrated third learned class. Merge conflicting overlaps. */
    fun forDisplay(raw: List<Detection>): List<Detection> {
        val kept=ArrayList<Detection>()
        for(d in raw.sortedByDescending { it.score }) {
            val overlap=kept.indexOfFirst { it.cls!=d.cls && iou(it,d)>.7f }
            if(overlap>=0) kept[overlap]=kept[overlap].copy(uncertain=true)
            else kept.add(d.copy(uncertain=d.score<.5f || d.margin<.15f))
        }
        return kept
    }
}
