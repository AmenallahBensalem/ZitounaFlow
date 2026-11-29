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

data class Analysis(val detections: List<Detection>,val rawDetections: List<Detection>,val message: String,
    val blocked: Boolean,val inferenceMs: Double,val meanBrightness: Double,val sharpness: Double)

/** Own one instance on a single worker thread. No Internet, no Google Play download. */
class OliveDetector(private val context: Context): Closeable {
    private val contract=JSONObject(context.assets.open("model_contract.json").bufferedReader().use { it.readText() })
    private val inputShape=contract.getJSONObject("input").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val outputShape=contract.getJSONObject("output").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val size=inputShape[2]
    private val anchors=outputShape[2]
    private val nmsIou=contract.getJSONObject("nms").getDouble("iou").toFloat()
    private val labels=(0..1).map { contract.getJSONObject("classes").getString(it.toString()) }
    init {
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
    private val confidenceByClass=contract.getJSONArray("confidence_by_class").let { values ->
        require(values.length()==2)
        FloatArray(2) { values.getDouble(it).toFloat() }.also { limits ->
            require(limits.all { it.isFinite() && it in 0f..1f })
        }
    }
    private val modelBytes=context.assets.open("olive_model.tflite").use { it.readBytes() }
    private val verifiedModelHash=MessageDigest.getInstance("SHA-256").digest(modelBytes).joinToString("") { "%02x".format(it) }.also {
        require(it==contract.getString("sha256")) { context.getString(R.string.ai_contract_error) }
    }
    private val modelBuffer=ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder()).apply { put(modelBytes); rewind() }
    private val interpreter=Interpreter(modelBuffer,Interpreter.Options().apply { setNumThreads(4) })
    init {
        require(interpreter.getInputTensor(0).shape().contentEquals(intArrayOf(1,3,size,size))) { "Unexpected model input" }
        require(interpreter.getOutputTensor(0).shape().contentEquals(intArrayOf(1,6,anchors))) { "Unexpected model output" }
        require(interpreter.getInputTensor(0).dataType()==DataType.FLOAT32)
        require(interpreter.getOutputTensor(0).dataType()==DataType.FLOAT32)
    }
    fun analyze(bitmap: Bitmap): Analysis {
        val quality=quality(bitmap)
        val reason=when {
            min(bitmap.width,bitmap.height)<160 -> context.getString(R.string.ai_small)
            quality.first<20 -> context.getString(R.string.ai_dark)
            quality.first>240 -> context.getString(R.string.ai_bright)
            quality.second<15 -> context.getString(R.string.ai_blur)
            else -> null
        }
        if(reason!=null) return Analysis(emptyList(),emptyList(),reason,true,0.0,quality.first,quality.second)
        val lb=Letterbox.of(bitmap.width,bitmap.height,size)
        val input=preprocess(bitmap,lb)
        val output=ByteBuffer.allocateDirect(6*anchors*4).order(ByteOrder.nativeOrder())
        val start=System.nanoTime();interpreter.run(input,output);val ms=(System.nanoTime()-start)/1e6
        output.rewind();val raw=FloatArray(6*anchors);output.asFloatBuffer().get(raw)
        require(raw.all { it.isFinite() }) { context.getString(R.string.ai_output_error) }
        val detections=DetectionCore.decode(raw,lb,confidenceByClass=confidenceByClass,nmsIou=nmsIou)
        val display=DetectionCore.forDisplay(detections)
        val message=if(display.isEmpty()) context.getString(R.string.ai_none)
          else context.getString(R.string.ai_proposals)
        return Analysis(display,detections,message,false,ms,quality.first,quality.second)
    }
    /** RGB float32 /255, NCHW, letterbox 114. Explicit bilinear interpolation shared with Python. */
    fun preprocess(bitmap: Bitmap,lb: Letterbox=Letterbox.of(bitmap.width,bitmap.height,size)): ByteBuffer {
        val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        val data=FloatArray(3*size*size) { 114f/255f }
        for(y in 0 until lb.resizedHeight) {
            val sy=(y+.5)*bitmap.height/lb.resizedHeight-.5;val fy=floor(sy).toInt();val wy=sy-fy
            val y0=fy.coerceIn(0,bitmap.height-1);val y1=(fy+1).coerceIn(0,bitmap.height-1)
            for(x in 0 until lb.resizedWidth) {
                val sx=(x+.5)*bitmap.width/lb.resizedWidth-.5;val fx=floor(sx).toInt();val wx=sx-fx
                val x0=fx.coerceIn(0,bitmap.width-1);val x1=(fx+1).coerceIn(0,bitmap.width-1)
                val p00=pixels[y0*bitmap.width+x0];val p01=pixels[y0*bitmap.width+x1]
                val p10=pixels[y1*bitmap.width+x0];val p11=pixels[y1*bitmap.width+x1]
                for(c in 0..2) {
                    val shift=16-c*8
                    val top=((p00 shr shift) and 255)*(1-wx)+((p01 shr shift) and 255)*wx
                    val bottom=((p10 shr shift) and 255)*(1-wx)+((p11 shr shift) and 255)*wx
                    val value=floor(top*(1-wy)+bottom*wy+.5).toInt().coerceIn(0,255)
                    data[c*size*size+(y+lb.padY)*size+x+lb.padX]=value/255f
                }
            }
        }
        return ByteBuffer.allocateDirect(data.size*4).order(ByteOrder.nativeOrder()).apply { asFloatBuffer().put(data); rewind() }
    }
    private fun quality(bitmap: Bitmap): Pair<Double,Double> {
        val small=Bitmap.createScaledBitmap(bitmap,256,256,true);val p=IntArray(256*256)
        small.getPixels(p,0,256,0,0,256,256)
        val g=DoubleArray(p.size) { i -> .299*((p[i] shr 16) and 255)+.587*((p[i] shr 8) and 255)+.114*(p[i] and 255) }
        var sum=0.0;var square=0.0;var n=0
        for(y in 1..254) for(x in 1..254) {
            val i=y*256+x;val v=g[i-1]+g[i+1]+g[i-256]+g[i+256]-4*g[i]
            sum+=v;square+=v*v;n++
        }
        if(small!==bitmap) small.recycle()
        return Pair(g.average(),max(0.0,square/n-(sum/n).pow(2)))
    }
    override fun close() { interpreter.close() }
}
