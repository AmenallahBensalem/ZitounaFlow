package com.example.zitounaproject.ai

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.DataType
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.json.JSONObject
import com.example.zitounaproject.R
import java.security.MessageDigest

/**
 * Résultat complet d'une analyse d'image par [OliveDetector].
 *
 * @param detections     Détections filtrées et prêtes pour l'affichage (via [DetectionCore.forDisplay]).
 * @param rawDetections  Toutes les détections avant la politique d'affichage (pour le log).
 * @param message        Message textuel à montrer à l'utilisateur (motif de blocage ou résumé).
 * @param blocked        Vrai si l'image a été rejetée avant l'inférence (trop sombre, floue, etc.).
 * @param inferenceMs    Durée de l'inférence en millisecondes (0 si blocage).
 * @param meanBrightness Luminosité moyenne de l'image (canal Y, échelle 0-255).
 * @param sharpness      Variance du Laplacien (mesure de la netteté ; < 15 → flou détecté).
 */
data class Analysis(val detections: List<Detection>, val rawDetections: List<Detection>, val message: String,
    val blocked: Boolean, val inferenceMs: Double, val meanBrightness: Double, val sharpness: Double)

/**
 * Détecteur d'olives embarqué (modèle B – YOLOv8 nano converti en TFLite).
 *
 * L'instance doit être créée et utilisée sur un seul thread worker (pas de synchronisation interne).
 * Elle implémente [Closeable] : fermer l'instance libère l'interpréteur TFLite.
 * Aucune connexion Internet ni téléchargement Google Play n'est requis.
 *
 * À la construction, le contrat JSON (model_contract.json) est lu depuis les assets pour :
 *   - valider la forme des tenseurs d'entrée/sortie,
 *   - vérifier l'intégrité du modèle (hash SHA-256),
 *   - récupérer les seuils de confiance et l'IoU NMS.
 */
/** Own one instance on a single worker thread. No Internet, no Google Play download. */
class OliveDetector(private val context: Context): Closeable {
    // Lecture et validation du contrat du modèle (model_contract.json)
    private val contract=JSONObject(context.assets.open("model_contract.json").bufferedReader().use { it.readText() })
    private val inputShape=contract.getJSONObject("input").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val outputShape=contract.getJSONObject("output").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val size=inputShape[2]      // Taille de la grille carrée (ex. 640)
    private val anchors=outputShape[2]  // Nombre total d'ancres (8^2 + 16^2 + 32^2 pour size=640 → 8400)
    private val nmsIou=contract.getJSONObject("nms").getDouble("iou").toFloat()
    private val labels=(0..1).map { contract.getJSONObject("classes").getString(it.toString()) }
    init {
        // Vérifie que le modèle est bien NCHW float32 avec les dimensions attendues
        require(inputShape.contentEquals(intArrayOf(1,3,size,size)) && size>0 && size%32==0)
        require(outputShape.contentEquals(intArrayOf(1,6,anchors)))
        require(contract.getJSONObject("input").getString("layout")=="NCHW")
        require(contract.getJSONObject("input").getString("dtype")=="float32")
        require(contract.getJSONObject("output").getString("dtype")=="float32")
        require(contract.getJSONObject("nms").getBoolean("class_aware"))
        require(labels==listOf("saine","defectueuse"))
        require(anchors==(size/8)*(size/8)+(size/16)*(size/16)+(size/32)*(size/32))
        require(context.assets.open("labels.txt").bufferedReader().use { it.readLines().filter(String::isNotBlank) }==labels)
        require(nmsIou.isFinite() && nmsIou in 0f..1f)
    }
    // Seuils de confiance par classe lus depuis le contrat
    private val confidenceByClass=contract.getJSONArray("confidence_by_class").let { values ->
        require(values.length()==2)
        FloatArray(2) { values.getDouble(it).toFloat() }.also { limits ->
            require(limits.all { it.isFinite() && it in 0f..1f })
        }
    }
    // Chargement du modèle TFLite depuis les assets avec vérification SHA-256
    private val modelBytes=context.assets.open("olive_model.tflite").use { it.readBytes() }
    private val verifiedModelHash=MessageDigest.getInstance("SHA-256").digest(modelBytes).joinToString("") { "%02x".format(it) }.also {
        require(it==contract.getString("sha256")) { context.getString(R.string.ai_contract_error) }
    }
    // Alloue un ByteBuffer direct (natif) pour l'interpréteur TFLite
    private val modelBuffer=ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder()).apply { put(modelBytes); rewind() }
    private val interpreter=Interpreter(modelBuffer,Interpreter.Options().apply { setNumThreads(4) })
    init {
        // Double vérification des formes de tenseurs après chargement de l'interpréteur
        require(interpreter.getInputTensor(0).shape().contentEquals(intArrayOf(1,3,size,size))) { "Unexpected model input" }
        require(interpreter.getOutputTensor(0).shape().contentEquals(intArrayOf(1,6,anchors))) { "Unexpected model output" }
        require(interpreter.getInputTensor(0).dataType()==DataType.FLOAT32)
        require(interpreter.getOutputTensor(0).dataType()==DataType.FLOAT32)
    }

    /**
     * Analyse un bitmap et retourne les détections d'olives.
     *
     * Étapes :
     * 1. Vérifie la qualité de l'image (luminosité, netteté, taille minimale).
     * 2. Applique le prétraitement letterbox ([preprocess]).
     * 3. Lance l'inférence TFLite (synchrone sur le thread appelant).
     * 4. Décode les sorties brutes avec [DetectionCore.decode] et [DetectionCore.forDisplay].
     *
     * @param bitmap Image à analyser (toute taille, tout rapport d'aspect).
     * @return [Analysis] avec les détections et les métadonnées de qualité.
     */
    fun analyze(bitmap: Bitmap): Analysis {
        // Étape 1 : contrôle qualité avant inférence
        val quality=quality(bitmap)
        val reason=when {
            min(bitmap.width,bitmap.height)<160 -> context.getString(R.string.ai_small)
            quality.first<20 -> context.getString(R.string.ai_dark)
            quality.first>240 -> context.getString(R.string.ai_bright)
            quality.second<15 -> context.getString(R.string.ai_blur)
            else -> null
        }
        if(reason!=null) return Analysis(emptyList(),emptyList(),reason,true,0.0,quality.first,quality.second)
        // Étape 2 : prétraitement
        val lb=Letterbox.of(bitmap.width,bitmap.height,size)
        val input=preprocess(bitmap,lb)
        // Étape 3 : inférence
        val output=ByteBuffer.allocateDirect(6*anchors*4).order(ByteOrder.nativeOrder())
        val start=System.nanoTime(); interpreter.run(input,output); val ms=(System.nanoTime()-start)/1e6
        output.rewind(); val raw=FloatArray(6*anchors); output.asFloatBuffer().get(raw)
        require(raw.all { it.isFinite() }) { context.getString(R.string.ai_output_error) }
        // Étape 4 : post-traitement
        val detections=DetectionCore.decode(raw,lb,confidenceByClass=confidenceByClass,nmsIou=nmsIou)
        val display=DetectionCore.forDisplay(detections)
        val message=if(display.isEmpty()) context.getString(R.string.ai_none)
          else context.getString(R.string.ai_proposals)
        return Analysis(display,detections,message,false,ms,quality.first,quality.second)
    }

    /**
     * Prétraite un bitmap en entrée float32 NCHW pour le modèle YOLOv8.
     *
     * Algorithme :
     * 1. Redimensionne l'image avec interpolation bilinéaire explicite (identique au Python).
     * 2. Place les pixels redimensionnés dans la zone active de la grille letterbox.
     * 3. Remplit les marges avec la valeur 114/255 (gris YOLOv8).
     * 4. Normalise les pixels en [0,1] et les range en ordre NCHW (R puis G puis B).
     *
     * @param bitmap Image source.
     * @param lb     Paramètres letterbox calculés avec [Letterbox.of].
     * @return ByteBuffer direct contenant le tenseur float32 NCHW, prêt pour l'interpréteur.
     */
    /** RGB float32 /255, NCHW, letterbox 114. Explicit bilinear interpolation shared with Python. */
    fun preprocess(bitmap: Bitmap, lb: Letterbox=Letterbox.of(bitmap.width,bitmap.height,size)): ByteBuffer {
        val pixels=IntArray(bitmap.width*bitmap.height); bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        // Initialise le buffer avec la valeur de remplissage (114/255 ≈ 0.447)
        val data=FloatArray(3*size*size) { 114f/255f }
        for(y in 0 until lb.resizedHeight) {
            // Coordonnée source correspondant au centre du pixel destination (sub-pixel)
            val sy=(y+.5)*bitmap.height/lb.resizedHeight-.5; val fy=floor(sy).toInt(); val wy=sy-fy
            val y0=fy.coerceIn(0,bitmap.height-1); val y1=(fy+1).coerceIn(0,bitmap.height-1)
            for(x in 0 until lb.resizedWidth) {
                val sx=(x+.5)*bitmap.width/lb.resizedWidth-.5; val fx=floor(sx).toInt(); val wx=sx-fx
                val x0=fx.coerceIn(0,bitmap.width-1); val x1=(fx+1).coerceIn(0,bitmap.width-1)
                val p00=pixels[y0*bitmap.width+x0]; val p01=pixels[y0*bitmap.width+x1]
                val p10=pixels[y1*bitmap.width+x0]; val p11=pixels[y1*bitmap.width+x1]
                // Interpolation bilinéaire pour chaque canal RGB (bits 16-8-0 de l'entier ARGB)
                for(c in 0..2) {
                    val shift=16-c*8
                    val top=((p00 shr shift) and 255)*(1-wx)+((p01 shr shift) and 255)*wx
                    val bottom=((p10 shr shift) and 255)*(1-wx)+((p11 shr shift) and 255)*wx
                    val value=floor(top*(1-wy)+bottom*wy+.5).toInt().coerceIn(0,255)
                    // Stockage NCHW : canal c, ligne y+padY, colonne x+padX
                    data[c*size*size+(y+lb.padY)*size+x+lb.padX]=value/255f
                }
            }
        }
        return ByteBuffer.allocateDirect(data.size*4).order(ByteOrder.nativeOrder()).apply { asFloatBuffer().put(data); rewind() }
    }

    /**
     * Calcule la luminosité moyenne et la netteté d'une image.
     *
     * Méthode :
     * - Réduit l'image à 256×256 pour accélérer le calcul.
     * - Luminosité : moyenne du canal Y (formule BT.601 : 0.299R + 0.587G + 0.114B).
     * - Netteté : variance du filtre Laplacien discret appliqué aux pixels intérieurs.
     *   Une variance élevée indique des contours nets (image nette) ; une variance faible indique un flou.
     *
     * @return Paire (luminositéMoyenne, netteté) où netteté ≥ 0.
     */
    private fun quality(bitmap: Bitmap): Pair<Double,Double> {
        val small=Bitmap.createScaledBitmap(bitmap,256,256,true); val p=IntArray(256*256)
        small.getPixels(p,0,256,0,0,256,256)
        // Conversion RGB → niveaux de gris (canal Y BT.601)
        val g=DoubleArray(p.size) { i -> .299*((p[i] shr 16) and 255)+.587*((p[i] shr 8) and 255)+.114*(p[i] and 255) }
        var sum=0.0; var square=0.0; var n=0
        // Laplacien discret : v = g[haut] + g[bas] + g[gauche] + g[droite] − 4×g[centre]
        for(y in 1..254) for(x in 1..254) {
            val i=y*256+x; val v=g[i-1]+g[i+1]+g[i-256]+g[i+256]-4*g[i]
            sum+=v; square+=v*v; n++
        }
        if(small!==bitmap) small.recycle()
        // Variance = E[X²] − E[X]² (mesure de la dispersion des contours)
        return Pair(g.average(), max(0.0,square/n-(sum/n).pow(2)))
    }

    /** Libère l'interpréteur TFLite (obligatoire pour éviter les fuites mémoire). */
    override fun close() { interpreter.close() }
}
