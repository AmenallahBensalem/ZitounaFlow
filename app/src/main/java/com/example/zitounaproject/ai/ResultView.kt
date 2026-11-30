package com.example.zitounaproject.ai
import android.graphics.*
import android.view.View
import com.example.zitounaproject.R

/**
 * Vue personnalisée qui affiche une photo d'olives avec les boîtes englobantes des détections.
 *
 * Code couleur des boîtes :
 *   - Vert  (#00A546) : olive saine (cls == 0, certain).
 *   - Rouge (#DC2332) : olive défectueuse (cls == 1, certain).
 *   - Orange (#E68C00) : détection incertaine (chevauchement ou score faible).
 *
 * L'image est centrée et mise à l'échelle proportionnellement (letterbox) dans la vue.
 */
class ResultView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    private var photo: Bitmap? = null
    private var boxes: List<Detection> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Efface l'image et les boîtes englobantes affichées.
     * Appelé quand l'utilisateur revient à l'écran de scan.
     */
    fun clear() {
        photo = null; boxes = emptyList(); contentDescription = null; invalidate()
    }

    /**
     * Affiche une image avec ses détections.
     * Met à jour la description d'accessibilité pour les lecteurs d'écran.
     *
     * @param bitmap     Bitmap original à afficher (coordonnées des boîtes dans le repère de ce bitmap).
     * @param detections Liste des détections à dessiner par-dessus l'image.
     */
    fun show(bitmap: Bitmap, detections: List<Detection>) {
        photo = bitmap; boxes = detections
        contentDescription = context.getString(R.string.ai_photo_description, detections.size)
        invalidate()
    }

    /**
     * Dessine l'image centrée dans la vue puis superpose les boîtes englobantes.
     *
     * Calcul de la mise à l'échelle :
     *   scale = min(largeurVue/largeurImage, hauteurVue/hauteurImage)
     * Les décalages dx/dy centrent l'image dans la vue.
     * Les coordonnées des boîtes (en pixels de l'image) sont multipliées par scale
     * et décalées de dx/dy pour s'aligner sur l'image affichée.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = photo ?: return
        // Mise à l'échelle uniforme (letterbox dans la vue)
        val scale = minOf(width.toFloat() / image.width, height.toFloat() / image.height)
        val dx = (width - image.width * scale) / 2
        val dy = (height - image.height * scale) / 2
        // Dessin de l'image
        paint.style = Paint.Style.FILL
        canvas.drawBitmap(image, null, RectF(dx, dy, dx + image.width * scale, dy + image.height * scale), paint)
        // Dessin des boîtes englobantes
        for(b in boxes) {
            paint.color = when {
                b.uncertain -> Color.rgb(230, 140, 0)   // Orange : ambigu
                b.cls == 0  -> Color.rgb(0, 165, 70)    // Vert : saine
                else        -> Color.rgb(220, 35, 50)   // Rouge : défectueuse
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            canvas.drawRect(dx + b.left * scale, dy + b.top * scale,
                            dx + b.right * scale, dy + b.bottom * scale, paint)
            // Étiquette de classe au-dessus de la boîte
            paint.style = Paint.Style.FILL
            paint.textSize = 28f
            val label = when {
                b.uncertain -> context.getString(R.string.ai_uncertain)
                b.cls == 0  -> context.getString(R.string.ai_healthy)
                else        -> context.getString(R.string.ai_defective)
            }
            canvas.drawText(label, dx + b.left * scale,
                            (dy + b.top * scale - 5).coerceAtLeast(30f), paint)
        }
    }
}
