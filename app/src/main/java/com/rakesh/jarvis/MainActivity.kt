package com.rakesh.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var speechRecognizer: SpeechRecognizer
    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var micButton: Button
    private val client = OkHttpClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0F1C"))
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "J.A.R.V.I.S. SYSTEM"
            textSize = 24f
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            text = "Status: Online & Ready"
            textSize = 14f
            setTextColor(Color.parseColor("#80D8FF"))
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 32)
        }

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        logText = TextView(this).apply {
            text = "JARVIS: At your service, Sir.\n"
            textSize = 16f
            setTextColor(Color.WHITE)
        }
        scrollView.addView(logText)

        micButton = Button(this).apply {
            text = "ACTIVATE VOICE"
            setBackgroundColor(Color.parseColor("#00B8D4"))
            setTextColor(Color.BLACK)
            textSize = 18f
            setPadding(32, 32, 32, 32)
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(scrollView)
        root.addView(micButton)
        setContentView(root)

        checkPermissions()
        tts = TextToSpeech(this, this)
        setupSpeechRecognizer()

        micButton.setOnClickListener {
            startListening()
        }
    }

    private fun checkPermissions() {
        val perms = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE)
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.UK
            tts.setPitch(0.95f)
            tts.setSpeechRate(1.05f)
        }
    }

    private fun speak(text: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "JARVIS_ID")
    }

    private fun setupSpeechRecognizer() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                statusText.text = "Listening..."
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    appendLog("You: $spoken")
                    processCommand(spoken)
                }
                statusText.text = "Status: Online & Ready"
            }
            override fun onError(error: Int) {
                statusText.text = "Tap button to speak again"
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
        }
        speechRecognizer.startListening(intent)
    }

    private fun processCommand(input: String) {
        val lower = input.lowercase()

        when {
            lower.startsWith("play ") || lower.contains("youtube") -> {
                val query = lower.replace("play", "").replace("on youtube", "").trim()
                val reply = "Opening YouTube for $query, Sir."
                respond(reply)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}"))
                startActivity(intent)
            }
            lower.startsWith("call ") -> {
                val number = lower.replace("call", "").replace(" ", "").trim()
                val reply = "Dialing $number now, Sir."
                respond(reply)
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    startActivity(intent)
                }
            }
            lower.startsWith("whatsapp ") -> {
                val msg = input.substringAfter(" ").trim()
                val reply = "Opening WhatsApp with your message, Sir."
                respond(reply)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=${Uri.encode(msg)}"))
                startActivity(intent)
            }
            lower.startsWith("note ") || lower.startsWith("save note ") -> {
                val note = input.substringAfter("note ").trim()
                val prefs = getSharedPreferences("jarvis_notes", MODE_PRIVATE)
                val existing = prefs.getString("notes", "") ?: ""
                prefs.edit().putString("notes", "$existing\n- $note").apply()
                respond("Note saved to memory, Sir.")
            }
            else -> {
                askGemini(input)
            }
        }
    }

    private fun askGemini(prompt: String) {
        statusText.text = "Thinking..."
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val apiKey = BuildConfig.GEMINI_API_KEY
                if (apiKey.isBlank()) {
                    withContext(Dispatchers.Main) {
                        respond("Sir, Gemini API key is missing in GitHub Secrets.")
                    }
                    return@launch
                }

                val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
                val jsonBody = JSONObject().apply {
                    put("contents", JSONArray().put(
                        JSONObject().put("parts", JSONArray().put(
                            JSONObject().put("text", "You are JARVIS, Tony Stark's AI assistant. Reply concisely in 1-2 sentences, addressing the user as Sir. User says: $prompt")
                        ))
                    ))
                }

                val body = jsonBody.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder().url(url).post(body).build()
                val response = client.newCall(request).execute()
                val resText = response.body?.string() ?: ""

                val reply = JSONObject(resText)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()

                withContext(Dispatchers.Main) {
                    statusText.text = "Status: Online & Ready"
                    respond(reply)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    statusText.text = "Status: Error"
                    respond("Sir, I encountered a connection issue.")
                }
            }
        }
    }

    private fun respond(text: String) {
        appendLog("JARVIS: $text\n")
        speak(text)
    }

    private fun appendLog(line: String) {
        logText.append("$line\n")
    }

    override fun onDestroy() {
        tts.shutdown()
        speechRecognizer.destroy()
        super.onDestroy()
    }
}
