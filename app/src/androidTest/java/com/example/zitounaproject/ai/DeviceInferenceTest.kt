package com.example.zitounaproject.ai
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import android.content.Intent
import android.net.Uri
import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView

@RunWith(AndroidJUnit4::class)
class DeviceInferenceTest {
 private fun reportDir(context: android.content.Context): File {
  val destination=InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
  return (destination?.let { File(it) } ?: context.filesDir).apply { mkdirs() }
 }

 @Test fun qualitativePersonalPhotos() {
  val ins=InstrumentationRegistry.getInstrumentation();val ctx=ins.targetContext
  val activity=ins.startActivitySync(Intent(ctx,OliveAnalysisActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as OliveAnalysisActivity
  fun views(v:View):List<View> = listOf(v)+(if(v is ViewGroup)(0 until v.childCount).flatMap { views(v.getChildAt(it)) }else emptyList())
  val records=JSONArray()
  for(index in 0..2) {
   val file=File(ctx.cacheDir,"personal_$index.jpg")
   ins.context.assets.open("personal_$index.jpg").use { input -> file.outputStream().use { input.copyTo(it) } }
   ins.runOnMainSync { activity.loadImage(Uri.fromFile(file)) }
   var ready=false
   for(i in 0 until 200) {
    ins.runOnMainSync { ready=views(activity.window.decorView).filterIsInstance<Button>().any { it.text==ctx.getString(com.example.zitounaproject.R.string.ai_analyze) && it.isEnabled } }
    if(ready)break;Thread.sleep(100)
   }
   assertTrue("Photo load failed",ready)
   ins.runOnMainSync { views(activity.window.decorView).filterIsInstance<Button>().first { it.text==ctx.getString(com.example.zitounaproject.R.string.ai_analyze) }.performClick() }
   var message=""
   for(i in 0 until 300) {
    ins.runOnMainSync { message=if(activity.findViewById<View>(com.example.zitounaproject.R.id.resultScreen).visibility==View.VISIBLE) activity.findViewById<TextView>(com.example.zitounaproject.R.id.resultSummary).text.toString() else "" }
    if(message.isNotEmpty())break;Thread.sleep(100)
   }
   assertTrue("No analysis outcome",message.isNotEmpty());ins.waitForIdleSync()
   ins.runOnMainSync { views(activity.window.decorView).filterIsInstance<android.widget.ScrollView>().firstOrNull()?.fullScroll(View.FOCUS_DOWN) }
   ins.waitForIdleSync()
   ins.uiAutomation.takeScreenshot().let { bitmap -> File(reportDir(ctx),"personal_$index.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
   records.put(JSONObject().put("photo","personal_$index.jpg").put("displayed_result",message))
  }
  File(reportDir(ctx),"qualitative.json").writeText(records.toString(2));ins.runOnMainSync { activity.finish() }
 }
 @Test fun navigateFromRdv() {
  val ins=InstrumentationRegistry.getInstrumentation();val ctx=ins.targetContext
  val welcome=ins.startActivitySync(Intent(ctx,com.example.zitounaproject.ui.agriculteur.DemandeRdvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  ins.waitForIdleSync()
  ins.uiAutomation.takeScreenshot().let { bitmap -> File(reportDir(ctx),"rdv.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
  val monitor=ins.addMonitor(OliveAnalysisActivity::class.java.name,null,false)
  ins.runOnMainSync { welcome.findViewById<View>(com.example.zitounaproject.R.id.btnSampleAnalyze).performClick() }
  val activity=ins.waitForMonitorWithTimeout(monitor,10000)
  assertNotNull("Analysis screen not reached",activity);ins.waitForIdleSync()
  ins.uiAutomation.takeScreenshot().let { bitmap -> File(reportDir(ctx),"scan.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
  val scan=activity as OliveAnalysisActivity
  val file=File(ctx.cacheDir,"rdv_fixture.png")
  ins.context.assets.open("fixture.png").use { input -> file.outputStream().use { input.copyTo(it) } }
  ins.runOnMainSync { scan.loadImage(Uri.fromFile(file)) }
  var ready=false
  for(i in 0 until 200) {
   ins.runOnMainSync { ready=scan.findViewById<View>(com.example.zitounaproject.R.id.scanUsePhoto).isEnabled }
   if(ready)break;Thread.sleep(100)
  }
  assertTrue(ready)
  ins.runOnMainSync { scan.findViewById<View>(com.example.zitounaproject.R.id.scanUsePhoto).performClick() }
  var resultReady=false
  for(i in 0 until 200) {
   ins.runOnMainSync { resultReady=scan.findViewById<View>(com.example.zitounaproject.R.id.resultScreen).visibility==View.VISIBLE }
   if(resultReady)break;Thread.sleep(100)
  }
  assertTrue(resultReady)
  ins.runOnMainSync { scan.findViewById<View>(com.example.zitounaproject.R.id.resultUse).performClick() }
  var returned=false
  for(i in 0 until 200) {
   ins.runOnMainSync { returned=welcome.findViewById<TextView>(com.example.zitounaproject.R.id.txtSampleResult).visibility==View.VISIBLE }
   if(returned)break;Thread.sleep(100)
  }
  assertTrue("Analysis not returned to RDV draft",returned)
  ins.runOnMainSync {
   assertTrue(welcome.findViewById<TextView>(com.example.zitounaproject.R.id.txtSampleResult).text.toString().contains("non transmise"))
   welcome.finish()
  }
 }

 @Test fun blockedPhotoDoesNotShowPurityOrAllowAssociation() {
  val ins=InstrumentationRegistry.getInstrumentation();val ctx=ins.targetContext
  val file=File(ctx.cacheDir,"blank_gray.png")
  val blank=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GRAY) }
  file.outputStream().use { blank.compress(Bitmap.CompressFormat.PNG,100,it) };blank.recycle()
  val activity=ins.startActivitySync(Intent(ctx,OliveAnalysisActivity::class.java).putExtra(OliveAnalysisActivity.EXTRA_RETURN_SAMPLE,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as OliveAnalysisActivity
  ins.runOnMainSync { activity.loadImage(Uri.fromFile(file)) }
  var ready=false
  for(i in 0 until 200) {
   ins.runOnMainSync { ready=activity.findViewById<View>(com.example.zitounaproject.R.id.scanUsePhoto).isEnabled }
   if(ready)break;Thread.sleep(100)
  }
  assertTrue(ready)
  ins.runOnMainSync { activity.findViewById<View>(com.example.zitounaproject.R.id.scanUsePhoto).performClick() }
  var shown=false
  for(i in 0 until 200) {
   ins.runOnMainSync { shown=activity.findViewById<View>(com.example.zitounaproject.R.id.resultScreen).visibility==View.VISIBLE }
   if(shown)break;Thread.sleep(100)
  }
  assertTrue(shown)
  ins.runOnMainSync {
   assertEquals(View.GONE,activity.findViewById<View>(com.example.zitounaproject.R.id.resultMetrics).visibility)
   assertEquals(View.GONE,activity.findViewById<View>(com.example.zitounaproject.R.id.resultUse).visibility)
   activity.finish()
  }
 }
 @Test fun profileExperimentalModel() {
  val ins=InstrumentationRegistry.getInstrumentation();val ctx=ins.targetContext
  val fixture=ins.context.assets.open("fixture.png").use { BitmapFactory.decodeStream(it) }
  OliveDetector(ctx).use { detector ->
   repeat(2) { detector.analyze(fixture) }
   val inference=JSONArray();val total=JSONArray();val pss=JSONArray()
   repeat(5) {
    val start=System.nanoTime();val result=detector.analyze(fixture)
    total.put((System.nanoTime()-start)/1e6);inference.put(result.inferenceMs);pss.put(android.os.Debug.getPss())
    assertFalse(result.blocked)
   }
   File(reportDir(ctx),"profile_B.json").writeText(JSONObject().put("environment","Android emulator, not real phone").put("warmup",2).put("repetitions",5).put("inference_ms",inference).put("analyze_ms",total).put("process_pss_kib",pss).put("width",fixture.width).put("height",fixture.height).toString(2))
  }
 }
 @Test fun testActualModelAndPreprocessing() {
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  val context=instrumentation.targetContext
  val fixture=instrumentation.context.assets.open("fixture.png").use { BitmapFactory.decodeStream(it) }
  val expected=JSONObject(instrumentation.context.assets.open("expected.json").bufferedReader().use { it.readText() })
  OliveDetector(context).use { detector ->
   val input=detector.preprocess(fixture).asFloatBuffer();var sum=0.0
   while(input.hasRemaining())sum+=input.get()
   assertEquals(expected.getDouble("input_sum"),sum,0.02)
   val result=detector.analyze(fixture);assertFalse(result.blocked)
   val predictions=expected.getJSONArray("predictions")
   assertEquals(predictions.length(),result.rawDetections.size)
   for(i in 0 until predictions.length()) {
    val p=predictions.getJSONObject(i);val b=p.getJSONArray("xyxy");val actual=result.rawDetections[i]
    assertEquals(p.getInt("cls"),actual.cls);assertEquals(p.getDouble("conf"),actual.score.toDouble(),.003)
    for((j,value) in listOf(actual.left,actual.top,actual.right,actual.bottom).withIndex())assertEquals(b.getDouble(j),value.toDouble(),1.0)
   }
   val blank=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
   assertTrue(detector.analyze(blank).blocked)
   blank.eraseColor(android.graphics.Color.WHITE);assertTrue(detector.analyze(blank).blocked)
   blank.eraseColor(android.graphics.Color.GRAY);assertTrue(detector.analyze(blank).blocked)
   assertTrue(detector.analyze(Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888)).blocked)
   val output=JSONObject().put("status","passed").put("detections",result.rawDetections.size).put("inference_ms",result.inferenceMs).put("preprocessing_sum",sum)
   File(reportDir(context),"device_smoke.json").writeText(output.toString(2))
  }
 }
 @Test fun fullImageToDisplayedResult() {
  val ins=InstrumentationRegistry.getInstrumentation();val ctx=ins.targetContext
  val file=File(ctx.cacheDir,"test_fixture.png")
  ins.context.assets.open("fixture.png").use { input -> file.outputStream().use { input.copyTo(it) } }
  val activity=ins.startActivitySync(Intent(ctx,OliveAnalysisActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as OliveAnalysisActivity
  fun views(v:View):List<View> = listOf(v)+(if(v is ViewGroup)(0 until v.childCount).flatMap { views(v.getChildAt(it)) }else emptyList())
  ins.runOnMainSync { activity.loadImage(Uri.fromFile(file)) }
  var ready=false
  for(i in 0 until 100) {
   ins.runOnMainSync { ready=views(activity.window.decorView).filterIsInstance<Button>().any { it.text=="Analyser la photo" && it.isEnabled } }
   if(ready)break;Thread.sleep(100)
  }
  assertTrue("Image load timeout",ready)
  ins.runOnMainSync { views(activity.window.decorView).filterIsInstance<Button>().first { it.text=="Analyser la photo" }.performClick() }
  var resultText=""
  for(i in 0 until 200) {
   ins.runOnMainSync { resultText=if(activity.findViewById<View>(com.example.zitounaproject.R.id.resultScreen).visibility==View.VISIBLE) activity.findViewById<TextView>(com.example.zitounaproject.R.id.resultSummary).text.toString() else "" }
   if(resultText.isNotEmpty())break;Thread.sleep(100)
  }
  assertTrue("No displayed analysis result",resultText.isNotEmpty())
  ins.waitForIdleSync()
  ins.uiAutomation.takeScreenshot().let { bitmap -> File(reportDir(ctx),"demo_result.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }
  File(reportDir(ctx),"ui_smoke.json").writeText(JSONObject().put("status","passed").put("displayed_result",resultText).toString(2))
  ins.runOnMainSync { activity.finish() }
 }
}
