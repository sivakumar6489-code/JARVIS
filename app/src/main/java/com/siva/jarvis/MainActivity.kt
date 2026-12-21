
package com.siva.jarvis
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class MainActivity:ComponentActivity(){
 private lateinit var tts:TextToSpeech
 private var recognizer:SpeechRecognizer?=null
 private val scope=CoroutineScope(Dispatchers.Main+SupervisorJob())
 // state bridged to Compose via mutableState in activity
 val status=mutableStateOf("Standby"); val reply=mutableStateOf("Hello sir. I am JARVIS."); val task=mutableStateOf("No active task")
 val progress=mutableStateOf(0f); val eta=mutableStateOf("--"); val listening=mutableStateOf(false); val micOn=mutableStateOf(false)
 val mode=mutableStateOf("NORMAL"); val log=mutableStateListOf<String>(); val memoryText=mutableStateOf("")
 private var torchOn=false; private var job:Job?=null; private var lastTalk=0L
 private val prefs by lazy{getSharedPreferences("jarvis",MODE_PRIVATE)}

 override fun onCreate(b:Bundle?){super.onCreate(b)
  tts=TextToSpeech(this){if(it==TextToSpeech.SUCCESS){tts.language=Locale.UK;tts.setPitch(0.85f);tts.setSpeechRate(1.0f);
  tts.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
   override fun onStart(id:String?){}
   override fun onDone(id:String?){if(micOn.value)scope.launch{delay(400);if(micOn.value)listenOnce()}}
   override fun onError(id:String?){}
  })}}
  requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS,Manifest.permission.CALL_PHONE,Manifest.permission.READ_CONTACTS),1)
  memoryText.value=prefs.getString("memory","")?:"";(prefs.getString("chatlog","")?:"").split("\n").filter{it.isNotBlank()}.forEach{log.add(it)}
  setContent{JarvisUI()}
 }
 override fun onDestroy(){recognizer?.destroy();tts.shutdown();scope.cancel();super.onDestroy()}

 fun speak(t:String){reply.value=t;log.add(0,"JARVIS: $t");prefs.edit().putString("chatlog",log.take(50).joinToString("\n")).apply();tts.speak(t,TextToSpeech.QUEUE_FLUSH,null,"jarvis")}
 fun addLog(t:String){log.add(0,t)}

 fun listenOnce(){
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),1);speak("Microphone permission needed, sir.");return}
  if(!SpeechRecognizer.isRecognitionAvailable(this)){speak("Speech recognition is not available on this phone.");return}
  recognizer?.destroy(); recognizer=SpeechRecognizer.createSpeechRecognizer(this)
  recognizer?.setRecognitionListener(object:RecognitionListener{
   override fun onReadyForSpeech(p:Bundle?){listening.value=true;status.value="Listening"}
   override fun onResults(r:Bundle?){listening.value=false;val txt=r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?:"";if(txt.isNotBlank()){
     val low=txt.lowercase(); val fresh=System.currentTimeMillis()-lastTalk<30000
     if(!micOn.value||low.contains("jarvis")||fresh){lastTalk=System.currentTimeMillis();handle(txt)}
     else if(micOn.value)listenOnce()
    }else if(micOn.value)listenOnce()}
   override fun onError(e:Int){listening.value=false;status.value="Standby";if(micOn.value&&e!=SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)scope.launch{delay(600);if(micOn.value)listenOnce()}}
   override fun onBeginningOfSpeech(){};override fun onRmsChanged(v:Float){};override fun onBufferReceived(b:ByteArray?){}
   override fun onEndOfSpeech(){listening.value=false};override fun onPartialResults(p:Bundle?){};override fun onEvent(t:Int,p:Bundle?){}
  })
  val i=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-IN");putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)}
  recognizer?.startListening(i)
 }
 fun stopAll(){micOn.value=false;listening.value=false;recognizer?.stopListening();tts.stop();job?.cancel();task.value="Stopped by you";progress.value=0f;eta.value="--";status.value="Standby"}

 fun runTask(name:String,seconds:Int,block:suspend()->String){
  job?.cancel(); job=scope.launch{
   task.value=name; val start=System.currentTimeMillis()
   val ticker=launch{while(isActive){val el=(System.currentTimeMillis()-start)/1000f;progress.value=min(0.95f,el/max(1,seconds));eta.value="${max(0,seconds-el.toInt())}s left / est ${seconds}s";delay(200)}}
   try{val out=withContext(Dispatchers.IO){block()};ticker.cancel();progress.value=1f;eta.value="Done in ${((System.currentTimeMillis()-start)/1000)}s";speak(out)}
   catch(e:CancellationException){ticker.cancel();task.value="Cancelled"}
   catch(e:Exception){ticker.cancel();progress.value=0f;eta.value="Failed";speak("Sorry sir, that failed: ${e.message}")}
  }
 }

 fun openAppByName(q:String):Boolean{
  val known=mapOf("youtube" to "com.google.android.youtube","instagram" to "com.instagram.android","whatsapp" to "com.whatsapp","chrome" to "com.android.chrome","telegram" to "org.telegram.messenger","spotify" to "com.spotify.music","gmail" to "com.google.android.gm","maps" to "com.google.android.apps.maps","camera" to "com.sec.android.app.camera","settings" to "com.android.settings","termux" to "com.termux","github" to "com.github.android")
  known[q.lowercase()]?.let{pkg->packageManager.getLaunchIntentForPackage(pkg)?.let{startActivity(it);return true}}
  val pm=packageManager; val apps=pm.getInstalledApplications(0)
  val hit=apps.firstOrNull{pm.getApplicationLabel(it).toString().equals(q,true)}?:apps.firstOrNull{pm.getApplicationLabel(it).toString().contains(q,true)}
  if(hit!=null){val i=pm.getLaunchIntentForPackage(hit.packageName);if(i!=null){startActivity(i);return true}}
  return false
 }

 fun findNumber(name:String):String?{
  val uri=android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
  val cur=contentResolver.query(uri,arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),null,null,null)?:return null
  var best:String?=null
  while(cur.moveToNext()){val n=cur.getString(1)?:"";if(n.contains(name,true)){best=cur.getString(0);break}}
  cur.close();return best?.filter{it.isDigit()||it=='+'}
 }

 fun sdPrefs()=getSharedPreferences("selfdev",MODE_PRIVATE)
 fun http(url:String,method:String="GET",body:String?=null,token:String?=null):String{
  val c=java.net.URL(url).openConnection() as java.net.HttpURLConnection
  c.requestMethod=method;c.connectTimeout=30000;c.readTimeout=120000
  c.setRequestProperty("Content-Type","application/json")
  if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
  if(body!=null){c.doOutput=true;c.outputStream.write(body.toByteArray())}
  val stream=if(c.responseCode in 200..299)c.inputStream else c.errorStream
  return stream.bufferedReader().readText()
 }
 fun geminiText(prompt:String):String{
  val key=sdPrefs().getString("gemini","")?:""
  if(key.isBlank())return "ERROR: Say set gemini key first, sir."
  val body=org.json.JSONObject().put("contents",org.json.JSONArray().put(org.json.JSONObject().put("parts",org.json.JSONArray().put(org.json.JSONObject().put("text",prompt))))).put("generationConfig",org.json.JSONObject().put("maxOutputTokens",65536).put("temperature",0)).toString()
  val r=http("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$key","POST",body)
  return try{org.json.JSONObject(r).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")}catch(e:Exception){"ERROR: "+r.take(200)}
 }
 fun selfDev(task:String):String{
  val token=sdPrefs().getString("ghtoken","")?:""
  if(token.isBlank())return "ERROR: Say set github token first, sir."
  val api="https://api.github.com/repos/sivakumar6489-code/JARVIS/contents/app/src/main/java/com/siva/jarvis/MainActivity.kt"
  val cur=org.json.JSONObject(http(api,token=token))
  val sha=cur.getString("sha")
  val code=String(android.util.Base64.decode(cur.getString("content"),android.util.Base64.DEFAULT))
  val prompt="You are upgrading an Android Kotlin Jetpack Compose app called JARVIS. Below is the complete MainActivity.kt. Implement ONLY this upgrade: $task\nRules: keep all existing features, package, class names and signing. English voice only. Return ONLY the complete updated Kotlin file, no explanation, no markdown fences.\n\n$code"
  var newCode=geminiText(prompt).trim()
  newCode=newCode.removePrefix("```kotlin").removePrefix("```").removeSuffix("```").trim()
  if(!newCode.contains("class MainActivity")||newCode.length<code.length/2)return "ERROR: Generated code failed safety check. Nothing was pushed, sir."
  val put=org.json.JSONObject().put("message","JARVIS self-upgrade: $task").put("content",android.util.Base64.encodeToString(newCode.toByteArray(),android.util.Base64.NO_WRAP)).put("sha",sha).toString()
  val r=http(api,"PUT",put,token)
  return if(r.contains("commit"))"Upgrade pushed, sir. GitHub is building it. Wait 3 minutes, then say download update." else "ERROR: "+r.take(200)
 }
 fun downloadUpdate():String{
  val token=sdPrefs().getString("ghtoken","")?:""
  val r=org.json.JSONObject(http("https://api.github.com/repos/sivakumar6489-code/JARVIS/actions/artifacts?name=JARVIS-APK&per_page=1",token=token))
  val art=r.getJSONArray("artifacts").getJSONObject(0)
  val c=java.net.URL(art.getString("archive_download_url")).openConnection() as java.net.HttpURLConnection
  c.setRequestProperty("Authorization","Bearer $token");c.instanceFollowRedirects=true
  val zip=java.util.zip.ZipInputStream(c.inputStream);var e=zip.nextEntry
  while(e!=null){if(e.name.endsWith(".apk")){val f=java.io.File("/sdcard/Download/JARVIS-update.apk");f.outputStream().use{zip.copyTo(it)};return "Update downloaded to Downloads as JARVIS-update.apk, sir. Tap it and press Update."};e=zip.nextEntry}
  return "ERROR: No APK found in build, sir."
 }
 fun handle(raw:String){
  val cmd=raw.lowercase().trim().removePrefix("jarvis").trim(' ',',')
  addLog("YOU: $raw"); status.value="Thinking"
  when{
   cmd.isEmpty()||cmd=="hello"||cmd=="hi"->{speak("Hello sir. What shall we do?");if(micOn.value)scope.launch{delay(1500);listenOnce()}}
   "stop"==cmd||cmd.contains("emergency stop")->{stopAll();speak("Stopped, sir.")}
   cmd.contains("remember that")->{val m=raw.substringAfter("remember that",raw).trim();val old=prefs.getString("memory","")?:"";val nw=(old+"\n• "+m).trim();prefs.edit().putString("memory",nw).apply();memoryText.value=nw;speak("Remembered, sir.")}
   cmd.contains("what do you remember")||cmd.contains("what were we working")->{speak(if(memoryText.value.isBlank())"Nothing saved yet, sir." else "You asked me to remember: "+memoryText.value.replace("\n"," "))}
   cmd.contains("forget everything")->{prefs.edit().remove("memory").apply();memoryText.value="";speak("Memory cleared, sir.")}
   cmd.contains("torch")||cmd.contains("flashlight")->runTask("Flashlight",2){val cm=getSystemService(CameraManager::class.java);val id=cm.cameraIdList.first();torchOn=!cmd.contains("off");cm.setTorchMode(id,torchOn);"Flashlight ${if(torchOn)"on" else "off"}, sir."}
   cmd.contains("battery")->runTask("Battery check",2){val i=registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED));val lvl=i?.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)?:-1;"Battery is $lvl percent, sir."}
   cmd.contains("volume up")||cmd.contains("volume down")->runTask("Volume",2){val am=getSystemService(AudioManager::class.java);am.adjustStreamVolume(AudioManager.STREAM_MUSIC,if(cmd.contains("up"))AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);"Volume adjusted, sir."}
   cmd.contains("bluetooth")->runTask("Bluetooth settings",3){startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS));"Opening Bluetooth controls, sir. Android does not let normal apps toggle it silently."}
   cmd.contains("wi-fi")||cmd.contains("wifi")->runTask("Wi-Fi panel",3){startActivity(Intent(Settings.Panel.ACTION_WIFI));"Opening Wi-Fi panel, sir."}
   cmd.contains("brightness")||cmd.contains("display settings")->runTask("Display settings",3){startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS));"Opening display settings, sir."}
   cmd.contains("do not disturb")||cmd.contains("dnd")->runTask("Do Not Disturb",3){startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));"Opening Do Not Disturb permission, sir."}
   cmd.contains("go home")||cmd.contains("home screen")->runTask("Home",2){if(JarvisAccessibilityService.instance?.home()==true)"Home, sir." else {startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));"Home, sir."}}
   cmd.contains("go back")->runTask("Back",2){if(JarvisAccessibilityService.instance?.back()==true)"Done, sir." else "Enable JARVIS Accessibility Service first, sir."}
   cmd.contains("read screen")->runTask("Read screen",4){JarvisAccessibilityService.instance?.screenText()?.take(400)?.ifBlank{"Screen is empty."}?:"Enable JARVIS Accessibility Service first, sir."}
   cmd.startsWith("tap ")||cmd.startsWith("click ")->runTask("Tap on screen",4){val t=cmd.removePrefix("tap ").removePrefix("click ").trim();if(JarvisAccessibilityService.instance?.clickText(t)==true)"Tapped $t, sir." else "I could not find $t on screen, sir."}
   cmd.contains("alarm")->runTask("Alarm",4){val nums=Regex("\\d+").findAll(cmd).map{it.value.toInt()}.toList();val h=nums.getOrElse(0){7};val m=nums.getOrElse(1){0};startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR,h).putExtra(AlarmClock.EXTRA_MINUTES,m).putExtra(AlarmClock.EXTRA_SKIP_UI,false));"Alarm set for $h:${"%02d".format(m)}, sir."}
   cmd.contains("timer")->runTask("Timer",4){val n=Regex("\\d+").find(cmd)?.value?.toIntOrNull()?:1;val sec=if(cmd.contains("minute"))n*60 else n;startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH,sec).putExtra(AlarmClock.EXTRA_SKIP_UI,false));"Timer started for $n ${if(cmd.contains("minute"))"minutes" else "seconds"}, sir."}
   cmd.contains("youtube")&&cmd.contains("search")->runTask("YouTube search",8){val q=cmd.substringAfter("search").replace("for","").trim();startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(q))));"Searching YouTube for $q, sir. Tap the result you want, or enable Accessibility and say tap, then the title."}
   cmd.startsWith("search ")->runTask("Web search",5){val q=cmd.removePrefix("search ").trim();startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(q))));"Searching for $q, sir."}
   cmd.startsWith("call ")->runTask("Call",6){val name=cmd.removePrefix("call ").trim();val num=findNumber(name);if(num==null)"I could not find $name in contacts, sir." else {startActivity(Intent(Intent.ACTION_CALL,Uri.parse("tel:$num")));"Calling $name, sir."}}
   cmd.startsWith("whatsapp ")->runTask("WhatsApp",8){val rest=raw.substringAfter("whatsapp",raw).trim();val name=rest.substringBefore(",").substringBefore(" ").trim();val msg=rest.substringAfter(",",rest.substringAfter(name,"")).trim().ifBlank{"Hi"};val num=findNumber(name)?.replace("+","")?.let{if(it.length==10)"91$it" else it};if(num==null)"I could not find $name in contacts, sir." else {startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/$num?text="+Uri.encode(msg))));"WhatsApp chat ready for $name, sir. Press send to confirm."}}
   cmd.contains("remind me in")->runTask("Reminder",5){val n=Regex("\\d+").find(cmd)?.value?.toIntOrNull()?:10;val what=cmd.substringAfter("to ",cmd).trim();val cal=java.util.Calendar.getInstance();cal.add(java.util.Calendar.MINUTE,n);startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR,cal.get(java.util.Calendar.HOUR_OF_DAY)).putExtra(AlarmClock.EXTRA_MINUTES,cal.get(java.util.Calendar.MINUTE)).putExtra(AlarmClock.EXTRA_MESSAGE,"Reminder: $what").putExtra(AlarmClock.EXTRA_SKIP_UI,true));"Reminder set in $n minutes, sir: $what"}
   cmd.startsWith("play ")&&cmd.contains("youtube")->runTask("YouTube play",8){val q=cmd.removePrefix("play ").replace("on youtube","").trim();startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(q))));"Searching YouTube for $q, sir."}
   cmd.contains("notification")->runTask("Notifications",4){if(NotifService.recent.isEmpty())"No notifications captured yet, sir. Enable JARVIS in Notification Access settings." else NotifService.recent.take(3).joinToString(". ")}
   cmd.startsWith("set github token ")->runTask("Save token",3){sdPrefs().edit().putString("ghtoken",raw.substringAfter("token ").trim()).apply();"GitHub token saved inside JARVIS only, sir."}
   cmd.startsWith("set gemini key ")->runTask("Save key",3){sdPrefs().edit().putString("gemini",raw.substringAfter("key ").trim()).apply();"Gemini key saved for self development, sir."}
   cmd.contains("what upgrades")||cmd.contains("upgrade list")->runTask("Upgrades",15){geminiText("You are JARVIS, an Android assistant app with voice, wake word, memory, call, WhatsApp, reminders, notifications. Suggest exactly 5 realistic next upgrades for a Samsung Android phone. Numbered list, one short line each, English only.")}
   cmd.startsWith("approve upgrade")->runTask("Self upgrade",120){selfDev(raw.substringAfter("approve upgrade").trim().ifBlank{"improve yourself"})}
   cmd.contains("download update")->runTask("Download update",30){downloadUpdate()}
   cmd.startsWith("open ")->runTask("Open app",5){val name=cmd.removePrefix("open ").trim();if(openAppByName(name))"Opening $name, sir." else "I could not find an app called $name, sir."}
   cmd.contains("time")->{speak("Time is "+SimpleDateFormat("h:mm a",Locale.ENGLISH).format(Date())+", sir.")}
   else->runTask("Gemini thinking",15){askGemini(raw)}
  }
 }

 fun askGemini(prompt:String):String{
  val key=prefs.getString("gemini_key","")?:""
  if(key.isBlank())return "Add your free Gemini API key in AI Configuration below, sir. Phone commands work without it."
  val sys="You are JARVIS. Mode=${mode.value}. Reply in English only. Calm, short spoken reply, 1-3 sentences unless study/developer. Memory: ${memoryText.value.take(800)}"
  val hist=try{JSONArray(prefs.getString("history","[]"))}catch(e:Exception){JSONArray()}
  hist.put(JSONObject().put("role","user").put("parts",JSONArray().put(JSONObject().put("text",prompt))))
  while(hist.length()>20)hist.remove(0)
  val body=JSONObject().put("systemInstruction",JSONObject().put("parts",JSONArray().put(JSONObject().put("text",sys))))
   .put("contents",hist).toString()
  val models=listOf("gemini-3.5-flash-lite","gemini-3.8-flash","gemini-flash-latest")
var lastErr=""
for(model in models){ try{ return callGemini(model,key,body,prompt) }catch(e:Exception){ lastErr=e.message?:""; if(!lastErr.contains("503")&&!lastErr.contains("429")) throw e } }
throw Exception(lastErr)
}
fun callGemini(model:String,key:String,body:String,prompt:String):String{
val c=URL("https://generativelanguage.googleapis.com/v1beta/models/"+model+":generateContent").openConnection() as HttpURLConnection
  c.requestMethod="POST";c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("x-goog-api-key",key);c.doOutput=true;c.connectTimeout=15000;c.readTimeout=30000
  c.outputStream.use{it.write(body.toByteArray())}
  val txt=(if(c.responseCode in 200..299)c.inputStream else c.errorStream).bufferedReader().readText()
  if(c.responseCode !in 200..299)throw Exception("Gemini ${c.responseCode}")
  val ans=JSONObject(txt).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
  val h2=try{JSONArray(prefs.getString("history","[]"))}catch(e:Exception){JSONArray()}
  h2.put(JSONObject().put("role","user").put("parts",JSONArray().put(JSONObject().put("text",prompt))))
  h2.put(JSONObject().put("role","model").put("parts",JSONArray().put(JSONObject().put("text",ans))))
  while(h2.length()>20)h2.remove(0)
  prefs.edit().putString("history",h2.toString()).apply()
  return ans
 }

 @Composable fun JarvisUI(){
  val cyan=Color(0xFF00D4FF); var tab by remember{mutableStateOf("Home")}; var typed by remember{mutableStateOf("")}; var key by remember{mutableStateOf(prefs.getString("gemini_key","")?:"")}
  val pulse=rememberInfiniteTransition(label="p"); val scale by pulse.animateFloat(0.92f,1.08f,infiniteRepeatable(tween(if(listening.value)500 else 1800),RepeatMode.Reverse),label="s")
  MaterialTheme(colorScheme=darkColorScheme(primary=cyan,background=Color.Black,surface=Color(0xFF11161D))){
   Column(Modifier.fillMaxSize().padding(top=36.dp).background(Color.Black).statusBarsPadding().padding(16.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("J.A.R.V.I.S",color=cyan,fontSize=24.sp,fontWeight=FontWeight.Bold);Text(SimpleDateFormat("h:mm a",Locale.ENGLISH).format(Date()),color=Color.White)}
    Text(status.value+"  •  "+mode.value,color=Color.Gray)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp)){listOf("Home","Tasks","Memory","Apps","AI","Permissions").forEach{t->Button(onClick={tab=t},colors=ButtonDefaults.buttonColors(containerColor=if(tab==t)cyan else Color.DarkGray),modifier=Modifier.padding(end=6.dp)){Text(t,color=Color.Black)}}}
    when(tab){
     "Home"->{
      Box(Modifier.fillMaxWidth().height(240.dp),contentAlignment=Alignment.Center){
       Box(Modifier.size(190.dp).scale(scale).clip(CircleShape).background(Brush.radialGradient(listOf(cyan.copy(alpha=.9f),Color(0xFF003B66),Color.Black))).border(2.dp,cyan,CircleShape),contentAlignment=Alignment.Center){Text(if(listening.value)"LISTENING" else "JARVIS",color=Color.White,fontWeight=FontWeight.Bold)}
      }
      Text(reply.value,color=Color.White,modifier=Modifier.padding(8.dp))
      Text("Task: ${task.value}",color=cyan); LinearProgressIndicator(progress={progress.value},modifier=Modifier.fillMaxWidth()); Text(eta.value,color=Color.Gray)
      Spacer(Modifier.height(12.dp))
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
       Button(onClick={micOn.value=!micOn.value;if(micOn.value)listenOnce() else stopAll()},colors=ButtonDefaults.buttonColors(containerColor=if(micOn.value)Color.Red else cyan)){Text(if(micOn.value)"🎙 MIC OFF" else "🎙 MIC ON",color=Color.Black)}
       Button(onClick={listenOnce()}){Text("Talk Once")}
       Button(onClick={stopAll()},colors=ButtonDefaults.buttonColors(containerColor=Color.DarkGray)){Text("■ STOP")}
      }
      Row(Modifier.padding(top=8.dp)){OutlinedTextField(typed,{typed=it},label={Text("Type command")},modifier=Modifier.weight(1f));Button(onClick={if(typed.isNotBlank()){handle(typed);typed=""}}){Text("Send")}}
      Row(Modifier.horizontalScroll(rememberScrollState()).padding(top=8.dp)){listOf("NORMAL","ASSISTANT","FOCUS","STUDY","DEVELOPER","RESEARCH","AUTOMATION").forEach{m->FilterChip(selected=mode.value==m,onClick={mode.value=m},label={Text(m)},modifier=Modifier.padding(end=6.dp))}}
     }
     "Tasks"->LazyColumn{items(log){Text(it,color=Color.White,modifier=Modifier.padding(6.dp))}}
     "Memory"->{Text(memoryText.value.ifBlank{"No memory saved. Say: Jarvis remember that ..."},color=Color.White);Button(onClick={prefs.edit().remove("memory").apply();memoryText.value=""}){Text("Delete all memory")}}
     "Apps"->{Text("Say: Open YouTube / Open WhatsApp\nSay: Tap <button name>  (needs Accessibility)\nSay: Read screen",color=Color.White);Button(onClick={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){Text("Enable Accessibility")}}
     "AI"->{OutlinedTextField(key,{key=it},label={Text("Gemini API key (stored only on phone)")},modifier=Modifier.fillMaxWidth());Button(onClick={prefs.edit().putString("gemini_key",key.trim()).apply();speak("Key saved, sir.")}){Text("Save key")};Text("Free key: aistudio.google.com/apikey\nPhone commands work offline. Gemini needs internet.",color=Color.Gray)}
     else->{Text("Mic: only listens when MIC ON / Talk Once. No secret recording.\nWake word 'Jarvis' always-on is restricted by Android for normal apps; use MIC ON loop in foreground.\nAccessibility: only for tap/read screen when you enable it.",color=Color.White);Button(onClick={startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}){Text("App permissions")}}
    }
   }
  }
 }
}
