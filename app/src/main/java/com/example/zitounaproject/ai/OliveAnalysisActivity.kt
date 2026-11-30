package com.example.zitounaproject.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.example.zitounaproject.R
import com.example.zitounaproject.ui.common.BaseActivity
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** UI only. Model B and its preprocessing/postprocessing are unchanged. */
class OliveAnalysisActivity: BaseActivity() {
    companion object {
        const val EXTRA_SAMPLE_URI="olive_sample_uri"
        const val EXTRA_RETURN_SAMPLE="return_olive_sample"
        const val EXTRA_SUMMARY="olive_sample_summary"
    }
    private val worker=Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider?=null
    private var camera: Camera?=null
    private var capture: ImageCapture?=null
    private var photo: Bitmap?=null
    private var photoUri: Uri?=null
    private var lastResult: Analysis?=null
    private var torch=false
    @Volatile private var busy=false
    @Volatile private var scanning=true
    @Volatile private var foreground=false
    private var lastFrame=0L
    private lateinit var preview: PreviewView
    private lateinit var scan: View
    private lateinit var resultScreen: ScrollView
    private lateinit var status: TextView
    private lateinit var picture: ResultView
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted)startCamera() else permissionMissing()
    }
    private val gallery=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)loadImage(uri)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_olive_analysis)
        applyEdgeToEdge(findViewById(R.id.analysisRoot))
        preview=findViewById(R.id.cameraPreview)
        preview.implementationMode=PreviewView.ImplementationMode.COMPATIBLE
        preview.scaleType=PreviewView.ScaleType.FILL_CENTER
        scan=findViewById(R.id.scanScreen);resultScreen=findViewById(R.id.resultScreen)
        status=findViewById(R.id.scanStatus);picture=findViewById(R.id.resultPhoto)
        findViewById<View>(R.id.scanBack).setOnClickListener { finish() }
        findViewById<View>(R.id.resultBack).setOnClickListener { showScan() }
        findViewById<View>(R.id.resultRescan).setOnClickListener { showScan() }
        findViewById<View>(R.id.scanGallery).setOnClickListener { gallery.launch(arrayOf("image/*")) }
        findViewById<View>(R.id.scanPermission).setOnClickListener { permission.launch(Manifest.permission.CAMERA) }
        findViewById<View>(R.id.scanCapture).setOnClickListener { takePhoto() }
        findViewById<View>(R.id.scanUsePhoto).setOnClickListener { runAnalysis() }
        findViewById<View>(R.id.scanFlash).setOnClickListener {
            val active=camera
            if(active?.cameraInfo?.hasFlashUnit()==true) {
                torch=!torch;active.cameraControl.enableTorch(torch)
                findViewById<View>(R.id.scanFlash).isSelected=torch
            } else Toast.makeText(this,R.string.scan_flash_unavailable,Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.resultUse).setOnClickListener {
            val value=lastResult?:return@setOnClickListener
            if(value.blocked || value.detections.isEmpty())return@setOnClickListener
            val summary=summaryText(value)
            setResult(RESULT_OK,Intent().putExtra(EXTRA_SAMPLE_URI,photoUri.toString()).putExtra(EXTRA_SUMMARY,summary))
            finish()
        }
        onBackPressedDispatcher.addCallback(this,object: OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if(!scanning)showScan() else finish() }
        })
        val initial=savedInstanceState?.getString(EXTRA_SAMPLE_URI)?:intent.getStringExtra(EXTRA_SAMPLE_URI)
        if(initial!=null) {
            // An existing sample is an analysis request, not a new camera session.
            scanning=false
            scan.visibility=View.GONE
            loadImage(Uri.parse(initial),true)
        } else showScan()
    }
    override fun onStart() { super.onStart();foreground=true }
    override fun onStop() { foreground=false;super.onStop() }
    override fun onSaveInstanceState(outState: Bundle) {
        photoUri?.let { outState.putString(EXTRA_SAMPLE_URI,it.toString()) }
        super.onSaveInstanceState(outState)
    }
    private fun permissionMissing() {
        status.setText(R.string.scan_permission)
        findViewById<View>(R.id.scanPermission).visibility=View.VISIBLE
        findViewById<View>(R.id.scanCapture).isEnabled=false
    }
    private fun showScan() {
        scanning=true;lastResult=null;scan.visibility=View.VISIBLE;resultScreen.visibility=View.GONE
        findViewById<View>(R.id.analysisRoot).setBackgroundColor(ContextCompat.getColor(this,R.color.olive_900))
        WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars=false
        status.setText(R.string.scan_wait)
        if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera()
        else permissionMissing()
    }
    private fun startCamera() {
        if(isDestroyed || !scanning)return
        findViewById<View>(R.id.scanPermission).visibility=View.GONE
        val future=ProcessCameraProvider.getInstance(this)
        future.addListener({
            if(isDestroyed || !scanning)return@addListener
            try {
                provider=future.get()
                val displayRotation=preview.display?.rotation?:android.view.Surface.ROTATION_0
                val p=Preview.Builder().setTargetRotation(displayRotation).build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val shot=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setTargetRotation(displayRotation).build()
                val frames=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setTargetRotation(displayRotation).build()
                frames.setAnalyzer(worker) { image ->
                    var bitmap: Bitmap?=null
                    try {
                        val now=SystemClock.elapsedRealtime()
                        if(busy || !scanning || !foreground || isDestroyed || now-lastFrame<1500)return@setAnalyzer
                        lastFrame=now
                        val original=image.toBitmap()
                        val matrix=Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                        bitmap=Bitmap.createBitmap(original,0,0,original.width,original.height,matrix,true)
                        if(bitmap!==original)original.recycle()
                        val measured=OliveDetector(applicationContext).use { it.analyze(bitmap!!) }
                        val counts=DetectionSummary.from(measured.detections)
                        runOnUiThread {
                            if(!isDestroyed && scanning && !busy && foreground)status.text=when {
                                measured.blocked -> measured.message
                                counts.total==0 -> getString(R.string.scan_live_empty)
                                else -> getString(R.string.scan_live,counts.total,counts.healthyPercent,counts.defectivePercent)
                            }
                        }
                    } catch(e:Exception) {
                        android.util.Log.w("ZitounaOliveAI","Preview inference unavailable",e)
                    } finally { bitmap?.recycle();image.close() }
                }
                provider?.unbindAll()
                camera=provider?.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,p,shot,frames)
                capture=shot
                findViewById<View>(R.id.scanCapture).isEnabled=!busy
            } catch(e:Exception) {
                capture=null;status.setText(R.string.scan_unavailable)
                findViewById<View>(R.id.scanCapture).isEnabled=false
                android.util.Log.e("ZitounaOliveAI","CameraX unavailable",e)
            }
        },ContextCompat.getMainExecutor(this))
    }
    private fun setBusy(value: Boolean) {
        busy=value;findViewById<View>(R.id.analysisBusy).visibility=if(value)View.VISIBLE else View.GONE
        findViewById<View>(R.id.scanGallery).isEnabled=!value
        findViewById<View>(R.id.scanUsePhoto).isEnabled=!value && photo!=null
        findViewById<View>(R.id.scanCapture).isEnabled=!value && capture!=null
    }
    private fun takePhoto() {
        val shot=capture?:return
        if(busy)return
        setBusy(true)
        shot.targetRotation=preview.display?.rotation?:android.view.Surface.ROTATION_0
        val folder=File(cacheDir,"captures").apply { mkdirs() }
        val file=File.createTempFile("capture_",".jpg",folder)
        shot.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(),ContextCompat.getMainExecutor(this),object: ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                if(!isDestroyed)loadImage(Uri.fromFile(file),true)
            }
            override fun onError(error: ImageCaptureException) {
                if(!isDestroyed) { setBusy(false);status.setText(R.string.scan_unavailable) }
            }
        })
    }
    fun loadImage(uri: Uri) { loadImage(uri,false) }
    private fun loadImage(uri: Uri, analyzeImmediately: Boolean) {
        if(!scanning && !analyzeImmediately)showScan()
        photo=null;lastResult=null;photoUri=null
        findViewById<View>(R.id.selectedSample).visibility=View.GONE
        setBusy(true)
        worker.execute {
            try {
                val bitmap=OlivePhotoIO.read(applicationContext,uri)
                val local=OlivePhotoIO.save(applicationContext,bitmap)
                runOnUiThread {
                    if(isDestroyed) { bitmap.recycle();return@runOnUiThread }
                    photo=bitmap;photoUri=Uri.fromFile(local)
                    findViewById<ImageView>(R.id.selectedPhoto).setImageBitmap(bitmap)
                    findViewById<View>(R.id.selectedSample).visibility=View.VISIBLE
                    setBusy(false)
                    if(analyzeImmediately)runAnalysis()
                }
            } catch(e:Exception) {
                runOnUiThread { if(!isDestroyed) {
                    setBusy(false)
                    if(scan.visibility==View.GONE) {
                        Toast.makeText(this,R.string.sample_failure,Toast.LENGTH_LONG).show();finish()
                    } else status.setText(R.string.sample_failure)
                } }
            }
        }
    }
    private fun runAnalysis() {
        val bitmap=photo?:return
        if(busy)return
        setBusy(true);scanning=false;provider?.unbindAll();capture=null
        worker.execute {
            try {
                val measured=OliveDetector(applicationContext).use { it.analyze(bitmap) }
                android.util.Log.i("ZitounaOliveAI","B capture detections=${measured.rawDetections.size} displayed=${measured.detections.size} blocked=${measured.blocked} inferenceMs=${measured.inferenceMs}")
                runOnUiThread { if(!isDestroyed)showResult(bitmap,measured) }
            } catch(e:Exception) {
                android.util.Log.e("ZitounaOliveAI","Capture inference failed",e)
                runOnUiThread { if(!isDestroyed) {
                    setBusy(false)
                    if(scan.visibility==View.GONE) {
                        Toast.makeText(this,R.string.ai_failed,Toast.LENGTH_LONG).show();finish()
                    } else { showScan();status.setText(R.string.ai_failed) }
                } }
            }
        }
    }
    private fun summaryText(result: Analysis): String {
        if(result.blocked)return result.message
        val n=DetectionSummary.from(result.detections)
        if(n.total==0)return getString(R.string.ai_none)
        return getString(R.string.result_summary,n.total,n.healthy,n.defective,n.uncertain,result.message)
    }
    private fun showResult(bitmap: Bitmap,result: Analysis) {
        lastResult=result;setBusy(false);scanning=false
        scan.visibility=View.GONE;resultScreen.visibility=View.VISIBLE
        findViewById<View>(R.id.analysisRoot).setBackgroundColor(ContextCompat.getColor(this,R.color.cream))
        WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars=true
        picture.show(bitmap,result.detections)
        findViewById<TextView>(R.id.resultSummary).text=summaryText(result)
        val counts=DetectionSummary.from(result.detections)
        val meaningful=!result.blocked && counts.total>0
        findViewById<View>(R.id.resultMetrics).visibility=if(meaningful)View.VISIBLE else View.GONE
        if(meaningful) {
            findViewById<TextView>(R.id.resultTotal).text=getString(R.string.result_total,counts.total)
            findViewById<TextView>(R.id.resultPurity).text=String.format(Locale.getDefault(),"%.1f %%",counts.healthyPercent)
            findViewById<TextView>(R.id.resultHealthy).text=getString(R.string.result_class_value,counts.healthyPercent,counts.healthy)
            findViewById<TextView>(R.id.resultDefective).text=getString(R.string.result_class_value,counts.defectivePercent,counts.defective)
            findViewById<LinearProgressIndicator>(R.id.healthyBar).progress=counts.healthyPercent!!.toInt()
            findViewById<LinearProgressIndicator>(R.id.defectiveBar).progress=counts.defectivePercent!!.toInt()
            findViewById<TextView>(R.id.resultUncertain).text=getString(R.string.result_uncertain,counts.uncertain)
        }
        val fromRdv=intent.getBooleanExtra(EXTRA_RETURN_SAMPLE,false)
        findViewById<View>(R.id.resultUse).visibility=if(fromRdv && meaningful)View.VISIBLE else View.GONE
        findViewById<View>(R.id.resultReturnNote).visibility=if(fromRdv)View.VISIBLE else View.GONE
        resultScreen.post { resultScreen.smoothScrollTo(0,0) }
    }
    override fun onDestroy() { provider?.unbindAll();worker.shutdown();super.onDestroy() }
}
