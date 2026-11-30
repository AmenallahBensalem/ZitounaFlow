package com.example.zitounaproject.ai
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

/**
 * Vue décorative qui dessine un cadre de visée pour guider l'utilisateur
 * à positionner les olives au centre de l'écran.
 *
 * Important : ce cadre est purement visuel. Le détecteur d'olives reçoit
 * la photo complète (non rognée), quelle que soit la position des olives.
 * Le cadre ne déclenche aucun rognage ni aucun filtre.
 */
/** Decorative framing guide only; the detector still receives the entire captured photo. */
class ScanFrameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Dessine le cadre de visée composé de :
     *   - 4 coins dorés (lignes horizontale + verticale de 28 dp chacune).
     *   - 1 ligne de visée horizontale semi-transparente au milieu du cadre.
     *
     * Les dimensions du cadre sont calculées en proportions de la vue :
     *   - Largeur : de 7 % à 93 % de la largeur totale.
     *   - Hauteur : de 29 % à 64 % de la hauteur totale.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = width * .07f; val right = width * .93f
        val top = height * .29f; val bottom = height * .64f
        val length = 28 * resources.displayMetrics.density

        // Dessin des 4 coins dorés
        paint.color = Color.rgb(225, 193, 99)
        paint.strokeWidth = 2 * resources.displayMetrics.density
        paint.style = Paint.Style.STROKE
        for(x in listOf(left, right)) for(y in listOf(top, bottom)) {
            // Branche horizontale du coin
            canvas.drawLine(x, y, x + (if(x == left) length else -length), y, paint)
            // Branche verticale du coin
            canvas.drawLine(x, y, x, y + (if(y == top) length else -length), paint)
        }

        // Ligne de visée centrale (semi-transparente blanche)
        paint.color = Color.argb(90, 255, 255, 255)
        paint.strokeWidth = resources.displayMetrics.density
        canvas.drawLine(left, (top + bottom) / 2, right, (top + bottom) / 2, paint)
    }
}
