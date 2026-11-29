from pathlib import Path
import shutil,json,hashlib
R=Path(__file__).resolve().parents[1];S=Path('D:/ZitounaFlow_phase3');M=R/'app/src/main';K=M/'java/com/example/zitounaproject/ai'
if (K/'OliveDetector.kt').exists(): raise SystemExit('Integration already applied; do not overwrite reviewed files.')
K.mkdir(parents=True,exist_ok=True)
contract=json.loads((S/'model_contract.json').read_text(encoding='utf8'));assert hashlib.sha256((S/'selected.tflite').read_bytes()).hexdigest()==contract['sha256']
assets=M/'assets';assets.mkdir(exist_ok=True)
for source,dest in [('selected.tflite','olive_model.tflite'),('labels.txt','labels.txt'),('model_contract.json','model_contract.json')]:shutil.copy2(S/source,assets/dest)
for name in ['OliveDetector.kt','DetectionCore.kt']:
 s=(S/'android/app/src/main/java/tn/zitounaflow/ai'/name).read_text(encoding='utf8').replace('package tn.zitounaflow.ai','package com.example.zitounaproject.ai')
 if name=='OliveDetector.kt':
  s=s.replace('class OliveDetector(context: Context)','class OliveDetector(private val context: Context)')
  s=s.replace('import org.json.JSONObject','import org.json.JSONObject\nimport com.example.zitounaproject.R')
  marker='    private val confidenceByClass='
  s=s.replace(marker,'''    private val inputShape=contract.getJSONObject("input").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val outputShape=contract.getJSONObject("output").getJSONArray("shape").let { a -> IntArray(a.length()) { a.getInt(it) } }
    private val size=inputShape[2]
    private val anchors=outputShape[2]
    private val nmsIou=contract.getJSONObject("nms").getDouble("iou").toFloat()
    private val labels=(0..1).map { contract.getJSONObject("classes").getString(it.toString()) }
    init {
        require(inputShape.contentEquals(intArrayOf(1,3,size,size)) && size>0 && size%32==0)
        require(outputShape.contentEquals(intArrayOf(1,6,anchors)))
        require(anchors==(size/8)*(size/8)+(size/16)*(size/16)+(size/32)*(size/32))
        require(context.assets.open("labels.txt").bufferedReader().use { it.readLines().filter(String::isNotBlank) }==labels)
        require(nmsIou.isFinite() && nmsIou in 0f..1f)
    }
'''+marker)
  s=s.replace('960','size').replace('18900','anchors')
  s=s.replace('confidenceByClass=confidenceByClass)','confidenceByClass=confidenceByClass,nmsIou=nmsIou)')
  repl={'"Image trop petite : rapprochez-vous et reprenez la photo."':'context.getString(R.string.ai_small)','"Image trop sombre : éclairez les olives."':'context.getString(R.string.ai_dark)','"Image trop claire : évitez la surexposition."':'context.getString(R.string.ai_bright)','"Détails insuffisants : vérifiez la netteté et le cadrage."':'context.getString(R.string.ai_blur)','"Aucune olive détectée. Impossible de conclure sur la qualité ; reprenez la photo."':'context.getString(R.string.ai_none)','"Propositions expérimentales à vérifier. Les olives omises et les défauts internes ne sont pas évalués."':'context.getString(R.string.ai_proposals)','"Le modèle et son contrat ne correspondent pas"':'context.getString(R.string.ai_contract_error)','"Sortie du modèle invalide"':'context.getString(R.string.ai_output_error)'}
  for a,b in repl.items():s=s.replace(a,b)
 (K/name).write_text(s,encoding='utf8')
# No capture or analysis screen exists in this checkout; preserve all existing business code.
s=(S/'android/app/src/main/java/tn/zitounaflow/ai/MainActivity.kt').read_text(encoding='utf8')
s=s.replace('package tn.zitounaflow.ai','package com.example.zitounaproject.ai\nimport com.example.zitounaproject.R\nimport com.example.zitounaproject.ui.common.BaseActivity\nimport com.google.android.material.button.MaterialButton\nimport androidx.core.content.ContextCompat')
s=s.replace('class MainActivity: Activity()','class OliveAnalysisActivity: BaseActivity()')
s=s.replace('Button(this).apply','MaterialButton(this).apply')
s=s.replace('setBackgroundColor(Color.rgb(247,249,245))','setBackgroundColor(ContextCompat.getColor(this@OliveAnalysisActivity,R.color.cream))').replace('Color.rgb(30,65,39)','ContextCompat.getColor(this@OliveAnalysisActivity,R.color.olive_700)')
s=s.replace('val controls=LinearLayout(this)','root.addView(MaterialButton(this).apply { text=getString(R.string.ai_back);setOnClickListener { finish() } })\n        val controls=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }')
s=s.replace('LinearLayout.LayoutParams(0,-2,1f)','LinearLayout.LayoutParams(-1,-2)')
s=s.replace('root.addView(canvas,LinearLayout.LayoutParams(-1,0,1f))','root.addView(canvas,LinearLayout.LayoutParams(-1,(360*resources.displayMetrics.density).toInt()))')
s=s.replace('setContentView(root)','val scroll=ScrollView(this).apply { addView(root) };setContentView(scroll);applyEdgeToEdge(scroll)')
s=s.replace('private lateinit var gallery: Button','private lateinit var gallery: Button\n    private lateinit var progress: ProgressBar')
s=s.replace('canvas=ResultView(this);','progress=ProgressBar(this).apply { visibility=View.GONE;contentDescription=getString(R.string.ai_loading) };root.addView(progress)\n        canvas=ResultView(this);')
s=s.replace('camera.isEnabled=!busy;','progress.visibility=if(busy) View.VISIBLE else View.GONE;camera.isEnabled=!busy;')
s=s.replace('val engine=detector?:OliveDetector(applicationContext).also { detector=it }\n                val result=engine.analyze(bitmap)','val result=OliveDetector(applicationContext).use { it.analyze(bitmap) }\n                android.util.Log.i("ZitounaOliveAI","B analysis detections=${result.rawDetections.size} blocked=${result.blocked} inferenceMs=${result.inferenceMs}")')
s=s.replace('status=TextView(this).apply {','status=TextView(this).apply { accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE;')
texts={
'"ZitounaFlow · Essai IA"':'getString(R.string.ai_title)',
'"Photographiez des olives nettes, bien éclairées et visibles. Modèle expérimental : confirmez chaque résultat."':'getString(R.string.ai_experimental)',
'"Prendre une photo"':'getString(R.string.ai_camera)',
'"Choisir une image"':'getString(R.string.ai_gallery)',
'"Choisissez une photo pour commencer."':'getString(R.string.ai_choose)',
'"Analyser la photo"':'getString(R.string.ai_analyze)',
'"Vert : proposition saine · Rouge : proposition défectueuse · Orange : incertain. Aucun classement automatique du lot."':'getString(R.string.ai_legend)',
'"Caméra indisponible. Utilisez Choisir une image."':'getString(R.string.ai_camera_unavailable)',
'"Chargement de l\'image…"':'getString(R.string.ai_loading)',
'"Format d\'image non reconnu"':'getString(R.string.ai_bad_image)',
'"Image illisible"':'getString(R.string.ai_bad_image)',
'"Photo chargée. Lancez l\'analyse."':'getString(R.string.ai_ready)',
'"Impossible de lire cette image : ${e.message}"':'getString(R.string.ai_read_error)',
'"Analyse locale en cours…"':'getString(R.string.ai_running)',
'"${result.detections.size} détections proposées : $healthy saines, $bad défectueuses, $uncertain incertaines.\\n${result.message}"':'getString(R.string.ai_result,result.detections.size,healthy,bad,uncertain,result.message)',
'"Analyse indisponible : ${e.message}. Aucun résultat de qualité n\'est établi."':'getString(R.string.ai_failed)',
'"Incertain"':'context.getString(R.string.ai_uncertain)',
'"Saine ?"':'context.getString(R.string.ai_healthy)',
'"Défectueuse ?"':'context.getString(R.string.ai_defective)'}
for a,b in texts.items():s=s.replace(a,b)
# Do not retain an obsolete photo when a new URI cannot be decoded.
s=s.replace('setBusy(true);status.text=getString(R.string.ai_loading)','photo=null;setBusy(true);status.text=getString(R.string.ai_loading)')
s=s.replace('photo=bitmap;boxes=detections;invalidate()','photo=bitmap;boxes=detections;contentDescription=context.getString(R.string.ai_photo_description,detections.size);invalidate()')
(K/'OliveAnalysisActivity.kt').write_text(s,encoding='utf8')
# French resource strings; no fabricated quality percentage or autonomous lot classification.
strings={'ai_title':'Analyse IA des olives','ai_experimental':'Analyse expérimentale, à confirmer par un humain. Photographiez des olives nettes et bien éclairées.','ai_back':'Retour','ai_camera':'Prendre une photo','ai_gallery':'Choisir une image','ai_choose':'Choisissez une photo pour commencer.','ai_analyze':'Analyser la photo','ai_legend':'Vert : proposition saine · Rouge : proposition défectueuse · Orange : incertain. Aucun classement automatique du lot.','ai_camera_unavailable':'Caméra indisponible. Choisissez une image dans la galerie.','ai_loading':'Chargement de la photo…','ai_bad_image':'Image illisible ou format non reconnu.','ai_ready':'Photo chargée. Lancez l’analyse.','ai_read_error':'Impossible de lire cette image. Choisissez une autre photo.','ai_running':'Analyse locale en cours…','ai_failed':'Analyse indisponible. Impossible de conclure sur le lot. Réessayez avec une autre photo.','ai_result':'%1$d détections proposées : %2$d saines, %3$d défectueuses, %4$d incertaines.\n%5$s','ai_uncertain':'Incertain','ai_healthy':'Saine ?','ai_defective':'Défectueuse ?','ai_small':'Image trop petite : rapprochez-vous et reprenez la photo.','ai_dark':'Image trop sombre : éclairez les olives et reprenez la photo.','ai_bright':'Image trop claire : évitez la surexposition et reprenez la photo.','ai_blur':'Détails insuffisants : reprenez une photo nette.','ai_none':'Aucune olive détectée. Impossible de conclure ; reprenez la photo.','ai_proposals':'Propositions expérimentales à vérifier. Les olives omises et les défauts internes ne sont pas évalués.','ai_contract_error':'Le modèle et son contrat ne correspondent pas.','ai_output_error':'Sortie du modèle invalide.','ai_photo_description':'Photo analysée avec %1$d propositions, à vérifier visuellement.'}
from xml.sax.saxutils import escape
p=M/'res/values/strings.xml';s=p.read_text(encoding='utf8');s=s.replace('</resources>','\n'.join(f'    <string name="{k}">{escape(v).replace(chr(10),chr(92)+"n")}</string>' for k,v in strings.items())+'\n</resources>');p.write_text(s,encoding='utf8')
for layout in ['activity_onboarding.xml','activity_lot_detail.xml']:
 p=M/'res/layout'/layout;s=p.read_text(encoding='utf8');pos=s.rfind('    </LinearLayout>');s=s[:pos]+'''    <com.google.android.material.button.MaterialButton android:id="@+id/btnOliveAnalysis"
        android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="16dp"
        style="@style/Widget.Zitouna.Button.Outlined" android:text="@string/ai_title" />
'''+s[pos:];p.write_text(s,encoding='utf8')
for java in ['ui/auth/OnboardingActivity.java','ui/common/LotDetailActivity.java']:
 p=M/'java/com/example/zitounaproject'/java;s=p.read_text(encoding='utf8').replace('applyEdgeToEdge(binding.getRoot());','applyEdgeToEdge(binding.getRoot());\n        binding.btnOliveAnalysis.setOnClickListener(v -> startActivity(new Intent(this, com.example.zitounaproject.ai.OliveAnalysisActivity.class)));');p.write_text(s,encoding='utf8')
p=M/'AndroidManifest.xml';s=p.read_text(encoding='utf8').replace('    </application>','''        <activity android:name=".ai.OliveAnalysisActivity" android:exported="false" />
        <provider android:name="androidx.core.content.FileProvider" android:authorities="${applicationId}.files" android:exported="false" android:grantUriPermissions="true">
            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/olive_file_paths" />
        </provider>
    </application>''');p.write_text(s,encoding='utf8')
(M/'res/xml/olive_file_paths.xml').write_text('<paths xmlns:android="http://schemas.android.com/apk/res/android"><cache-path name="captures" path="captures/" /></paths>')
p=R/'app/build.gradle.kts';s=p.read_text(encoding='utf8').replace('    buildFeatures {','    androidResources { noCompress += "tflite" }\n    buildFeatures {').replace('dependencies {','dependencies {\n    implementation("com.google.ai.edge.litert:litert:2.1.0")');p.write_text(s)
# Select Java21 without removing the original repository toolchain configuration from history.
p=R/'gradle/gradle-daemon-jvm.properties';s=p.read_text(encoding='utf8').replace('toolchainVersion=25','toolchainVersion=21');p.write_text(s)
(R/'local.properties').write_text('sdk.dir=C:/Users/AMENALLAH/AppData/Local/Android/Sdk\n')
(R/'integration/assets_verified.json').write_text(json.dumps(dict(source=str(S),sha256=contract['sha256'],classes=contract['classes'],input=contract['input']['shape'],output=contract['output']['shape']),indent=2))
print('Integrated B with no changes to source delivery')
