package com.example.zitounaproject.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File

/**
 * Lecture et sauvegarde locale d'une photo d'olive.
 * Toutes les opérations sont bloquantes et doivent être appelées hors du thread UI
 * (p. ex. depuis un ExecutorService dédié).
 */
/** Local image decoding shared by the RDV card and scan. Run outside the UI thread. */
object OlivePhotoIO {

    /**
     * Lit une image depuis un URI (galerie, appareil photo, fichier) et la retourne
     * comme Bitmap ARGB_8888 orienté correctement.
     *
     * Étapes :
     * 1. Lit les dimensions de l'image sans la charger en mémoire (inJustDecodeBounds).
     * 2. Calcule un facteur d'échantillonnage (inSampleSize) pour limiter la résolution
     *    à 4 096 pixels sur le plus grand côté (évite les OutOfMemoryError).
     * 3. Décode le bitmap avec ce facteur d'échantillonnage.
     * 4. Lit les métadonnées EXIF pour corriger l'orientation de la photo
     *    (rotation 90°, 180°, 270° ou miroir selon le tag TAG_ORIENTATION).
     *
     * @param context Contexte Android (pour le ContentResolver).
     * @param uri     URI de l'image à lire.
     * @return Bitmap décodé, orienté et prêt pour l'analyse ou l'affichage.
     */
    @JvmStatic fun read(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        // Étape 1 : lecture des dimensions sans charger les pixels
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        // Étape 2 : calcul du sous-échantillonnage pour rester sous 4 096 px
        var sample = 1
        while(maxOf(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
        // Étape 3 : décodage avec sous-échantillonnage
        val bitmap = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } ?: error("Invalid photo")
        // Étape 4 : correction d'orientation EXIF
        val orientation = resolver.openInputStream(uri).use {
            ExifInterface(it!!).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        val matrix = Matrix()
        when(orientation) {
            2 -> matrix.setScale(-1f, 1f)              // Miroir horizontal
            3 -> matrix.setRotate(180f)                // Rotation 180°
            4 -> matrix.setScale(1f, -1f)              // Miroir vertical
            5 -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            6 -> matrix.setRotate(90f)                 // Rotation 90° horaire
            7 -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            8 -> matrix.setRotate(-90f)                // Rotation 90° anti-horaire
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            .also { if(it !== bitmap) bitmap.recycle() }
    }

    /**
     * Sauvegarde un bitmap dans le répertoire de cache "captures" au format PNG lossless.
     *
     * Le format PNG est choisi pour préserver les pixels décodés entre les écrans
     * (RDV → scan → retour RDV) sans perte supplémentaire liée à la recompression JPEG.
     *
     * @param context Contexte Android (pour accéder au répertoire de cache).
     * @param bitmap  Image à sauvegarder.
     * @return Fichier temporaire créé dans cache/captures/.
     */
    @JvmStatic fun save(context: Context, bitmap: Bitmap): File {
        val folder = File(context.cacheDir, "captures").apply { mkdirs() }
        // Preserve decoded pixels across RDV -> scan -> RDV; avoid repeated JPEG loss.
        return File.createTempFile("sample_", ".png", folder).also { f ->
            f.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }
}
