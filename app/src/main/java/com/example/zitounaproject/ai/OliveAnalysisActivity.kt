package com.example.zitounaproject.ai
import com.example.zitounaproject.R
import com.example.zitounaproject.ui.common.BaseActivity
import com.google.android.material.button.MaterialButton
import androidx.core.content.ContextCompat

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.Executors

class OliveAnalysisActivity: BaseActivity() {
    private val worker=Executors.newSingleThreadExecutor()
    private var photo: Bitmap?=null
    private var capture: Uri?=null
    private lateinit var canvas: ResultView
    private lateinit var status: TextView
    private lateinit var analyze: Button
    private lateinit var camera: Button
    private lateinit var gallery: Button
    private lateinit var progress: ProgressBar
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        capture=savedInstanceState?.getString("capture")?.let(Uri::parse)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(20,32,20,16);setBackgroundColor(ContextCompat.getColor(this@OliveAnalysisActivity,R.color.cream)) }
        root.addView(TextView(this).apply { text=getString(R.string.ai_title);textSize=24f;setTextColor(ContextCompat.getColor(this@OliveAnalysisActivity,R.color.olive_700)) })
        root.addView(TextView(this).apply { text=getString(R.string.ai_experimental);textSize=16f })
        root.addView(MaterialButton(this).apply { text=getString(R.string.ai_back);setOnClickListener { finish() } })
        val controls=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        camera=MaterialButton(this).apply { text=getString(R.string.ai_camera);setOnClickListener { takePhoto() } }
        gallery=MaterialButton(this).apply { text=getString(R.string.ai_gallery);setOnClickListener { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="image/*";addCategory(Intent.CATEGORY_OPENABLE) },20) } }
        controls.addView(camera,LinearLayout.LayoutParams(-1,-2));controls.addView(gallery,LinearLayout.LayoutParams(-1,-2));root.addView(controls)
        progress=ProgressBar(this).apply { visibility=View.GONE;contentDescription=getString(R.string.ai_loading) };root.addView(progress)
        canvas=ResultView(this);root.addView(canvas,LinearLayout.LayoutParams(-1,(360*resources.displayMetrics.density).toInt()))
        status=TextView(this).apply { accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE; text=getString(R.string.ai_choose);textSize=16f };root.addView(status)
        analyze=MaterialButton(this).apply { text=getString(R.string.ai_analyze);isEnabled=false;setOnClickListener { runAnalysis() } };root.addView(analyze)
        root.addView(TextView(this).apply { text=getString(R.string.ai_legend);textSize=13f })
        val scroll=ScrollView(this).apply { addView(root) };setContentView(scroll);applyEdgeToEdge(scroll)
    }
    override fun onSaveInstanceState(out: Bundle) { capture?.let { out.putString("capture",it.toString()) };super.onSaveInstanceState(out) }
    private fun takePhoto() {
        try {
            val folder=File(cacheDir,"captures").apply { mkdirs() };val file=File.createTempFile("olive_",".jpg",folder)
            capture=FileProvider.getUriForFile(this,"$packageName.files",file)
            val intent=Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,capture)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData=android.content.ClipData.newRawUri(getString(R.string.ai_title),capture)
            startActivityForResult(intent,10)
        } catch(e:Exception) { status.text=getString(R.string.ai_camera_unavailable) }
    }
    @Deprecated("Compatibility with Activity photo intents")
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK)return
        val uri=if(requestCode==10) capture else if(requestCode==20) data?.data else null
        if(uri==null)return
        loadImage(uri)
    }
    fun loadImage(uri: Uri) {
        photo=null;canvas.clear()
        setBusy(true);status.text=getString(R.string.ai_loading)
        worker.execute {
            try {
                val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,options) }
                require(options.outWidth>0 && options.outHeight>0) { getString(R.string.ai_bad_image) }
                var sample=1;while(maxOf(options.outWidth,options.outHeight)/sample>4096)sample*=2
                val bitmap=contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888 }) } ?: error(getString(R.string.ai_bad_image))
                val orientation=contentResolver.openInputStream(uri).use { ExifInterface(it!!).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL) }
                val matrix=Matrix();when(orientation) {
                    2 -> matrix.setScale(-1f,1f)
                    3 -> matrix.setRotate(180f)
                    4 -> matrix.setScale(1f,-1f)
                    5 -> { matrix.setRotate(90f);matrix.postScale(-1f,1f) }
                    6 -> matrix.setRotate(90f)
                    7 -> { matrix.setRotate(-90f);matrix.postScale(-1f,1f) }
                    8 -> matrix.setRotate(-90f)
                }
                val oriented=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
                if(oriented!==bitmap)bitmap.recycle()
                runOnUiThread { if(!isDestroyed) { photo=oriented;canvas.show(oriented,emptyList());status.text=getString(R.string.ai_ready);setBusy(false) } }
            } catch(e:Exception) { runOnUiThread { if(!isDestroyed) { status.text=getString(R.string.ai_read_error);setBusy(false) } } }
        }
    }
    private fun setBusy(busy: Boolean) { progress.visibility=if(busy) View.VISIBLE else View.GONE;camera.isEnabled=!busy;gallery.isEnabled=!busy;analyze.isEnabled=!busy && photo!=null }
    private fun runAnalysis() {
        val bitmap=photo?:return;setBusy(true);status.text=getString(R.string.ai_running)
        worker.execute {
            try {
                val result=OliveDetector(applicationContext).use { it.analyze(bitmap) }
                android.util.Log.i("ZitounaOliveAI","B analysis detections=${result.rawDetections.size} blocked=${result.blocked} inferenceMs=${result.inferenceMs}")
                runOnUiThread { if(!isDestroyed) {
                    canvas.show(bitmap,result.detections)
                    val uncertain=result.detections.count { it.uncertain }
                    val healthy=result.detections.count { !it.uncertain && it.cls==0 }
                    val bad=result.detections.count { !it.uncertain && it.cls==1 }
                    status.text=if(result.blocked)result.message else getString(R.string.ai_result,result.detections.size,healthy,bad,uncertain,result.message)
                    setBusy(false)
                } }
            } catch(e:Exception) {
                android.util.Log.e("ZitounaOliveAI","Local analysis failed",e)
                runOnUiThread { if(!isDestroyed) { status.text=getString(R.string.ai_failed);setBusy(false) } }
            }
        }
    }
    override fun onDestroy() { worker.shutdown();super.onDestroy() }
}

class ResultView(context: android.content.Context): View(context) {
    private var photo: Bitmap?=null;private var boxes: List<Detection> =emptyList()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    fun clear() { photo=null;boxes=emptyList();contentDescription=null;invalidate() }
    fun show(bitmap: Bitmap,detections: List<Detection>) { photo=bitmap;boxes=detections;contentDescription=context.getString(R.string.ai_photo_description,detections.size);invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas);val image=photo?:return
        val scale=minOf(width.toFloat()/image.width,height.toFloat()/image.height)
        val dx=(width-image.width*scale)/2;val dy=(height-image.height*scale)/2
        paint.style=Paint.Style.FILL;canvas.drawBitmap(image,null,RectF(dx,dy,dx+image.width*scale,dy+image.height*scale),paint)
        for(b in boxes) {
            paint.color=if(b.uncertain) Color.rgb(230,140,0) else if(b.cls==0)Color.rgb(0,165,70) else Color.rgb(220,35,50)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=4f
            canvas.drawRect(dx+b.left*scale,dy+b.top*scale,dx+b.right*scale,dy+b.bottom*scale,paint)
            paint.style=Paint.Style.FILL;paint.textSize=28f
            canvas.drawText(if(b.uncertain)context.getString(R.string.ai_uncertain) else if(b.cls==0)context.getString(R.string.ai_healthy) else context.getString(R.string.ai_defective),dx+b.left*scale,(dy+b.top*scale-5).coerceAtLeast(30f),paint)
        }
    }
}
