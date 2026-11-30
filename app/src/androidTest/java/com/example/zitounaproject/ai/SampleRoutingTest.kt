package com.example.zitounaproject.ai

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.zitounaproject.R
import com.example.zitounaproject.ui.agriculteur.DemandeRdvActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SampleRoutingTest {
    private val ins=InstrumentationRegistry.getInstrumentation()
    private val ctx=ins.targetContext
    private fun awaitUi(message: String, check: () -> Boolean) {
        repeat(900) {
            var ready=false
            ins.runOnMainSync { ready=check() }
            if(ready)return
            Thread.sleep(100)
        }
        fail(message)
    }
    private fun screenshot(name: String) {
        ins.uiAutomation.takeScreenshot().let { bitmap ->
            File(ctx.filesDir,name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test fun selectedGallerySampleOpensResultWithoutScan() {
        val file=File(ctx.cacheDir,"routing_fixture.png")
        ins.context.assets.open("fixture.png").use { input -> file.outputStream().use { input.copyTo(it) } }
        val rdv=ins.startActivitySync(Intent(ctx,DemandeRdvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // Supply the document picker's result; the real form callback and inference run unchanged.
        val filter=IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);addDataType("image/*")
        }
        val manualPicker=InstrumentationRegistry.getArguments().getString("manualPicker")=="true"
        val picker=if(manualPicker)null else ins.addMonitor(filter,Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(Uri.fromFile(file))),true)
        val navigation=ins.addMonitor(OliveAnalysisActivity::class.java.name,null,false)
        var analysis: Activity?=null
        try {
            ins.runOnMainSync { rdv.findViewById<View>(R.id.btnSampleGallery).performClick() }
            awaitUi("Sample not loaded into card") {
                rdv.findViewById<TextView>(R.id.txtSampleBadge).text==ctx.getString(R.string.sample_ready) &&
                    rdv.findViewById<ImageView>(R.id.imgSample).drawable!=null &&
                    rdv.findViewById<View>(R.id.btnSampleAnalyze).isEnabled
            }
            if(picker!=null)assertEquals(1,picker.hits)
            ins.runOnMainSync { rdv.findViewById<View>(R.id.btnSampleAnalyze).performClick() }
            analysis=ins.waitForMonitorWithTimeout(navigation,10000)
            val screen=analysis as OliveAnalysisActivity
            assertNotNull(screen.intent.getStringExtra(OliveAnalysisActivity.EXTRA_SAMPLE_URI))
            awaitUi("Direct inference did not reach result") {
                assertEquals("Scan must never appear for the supplied sample",View.GONE,screen.findViewById<View>(R.id.scanScreen).visibility)
                screen.findViewById<View>(R.id.resultScreen).visibility==View.VISIBLE
            }
            ins.runOnMainSync { assertTrue(screen.findViewById<TextView>(R.id.resultSummary).text.isNotEmpty()) }
            screenshot("routing_gallery_result.png")
        } finally {
            if(picker!=null)ins.removeMonitor(picker)
            ins.removeMonitor(navigation)
            ins.runOnMainSync { analysis?.finish();rdv.finish() }
        }
    }

    @Test fun noSampleStillOpensCameraAndCaptureReachesResult() {
        val rdv=ins.startActivitySync(Intent(ctx,DemandeRdvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val monitor=ins.addMonitor(OliveAnalysisActivity::class.java.name,null,false)
        var analysis: Activity?=null
        try {
            ins.runOnMainSync { rdv.findViewById<View>(R.id.btnSampleAnalyze).performClick() }
            analysis=ins.waitForMonitorWithTimeout(monitor,10000)
            val screen=analysis as OliveAnalysisActivity
            awaitUi("Camera unavailable") {
                assertEquals(View.VISIBLE,screen.findViewById<View>(R.id.scanScreen).visibility)
                screen.findViewById<View>(R.id.scanCapture).isEnabled &&
                    screen.findViewById<androidx.camera.view.PreviewView>(R.id.cameraPreview).previewStreamState.value==androidx.camera.view.PreviewView.StreamState.STREAMING
            }
            ins.runOnMainSync { screen.findViewById<View>(R.id.scanCapture).performClick() }
            awaitUi("Camera capture did not reach result") { screen.findViewById<View>(R.id.resultScreen).visibility==View.VISIBLE }
            ins.runOnMainSync { assertTrue(screen.findViewById<TextView>(R.id.resultSummary).text.isNotEmpty()) }
            screenshot("routing_camera_result.png")
        } finally {
            ins.removeMonitor(monitor)
            ins.runOnMainSync { analysis?.finish();rdv.finish() }
        }
    }
}
