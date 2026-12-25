package com.myandroidide

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val model = "gemini-2.5-flash" // Miễn phí trên AI Studio

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("ide_prefs", MODE_PRIVATE)
        val panelAi = findViewById<View>(R.id.panelAi)
        val webPreview = findViewById<WebView>(R.id.webPreview)
        val panelBuild = findViewById<View>(R.id.panelBuild)

        val etPrompt = findViewById<EditText>(R.id.etPrompt)
        val etCode = findViewById<EditText>(R.id.etCode)
        val etGeminiKey = findViewById<EditText>(R.id.etGeminiKey)
        val etGithubToken = findViewById<EditText>(R.id.etGithubToken)
        val etRepo = findViewById<EditText>(R.id.etRepo)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        etGeminiKey.setText(prefs.getString("gemini_key", ""))
        etGithubToken.setText(prefs.getString("github_token", ""))
        etRepo.setText(prefs.getString("repo", "zongxeo-95/MyAndroidIDE"))

        webPreview.settings.javaScriptEnabled = true

        // Chuyển Tab
        findViewById<Button>(R.id.tabAi).setOnClickListener {
            panelAi.visibility = View.VISIBLE
            webPreview.visibility = View.GONE
            panelBuild.visibility = View.GONE
        }
        findViewById<Button>(R.id.tabPreview).setOnClickListener {
            panelAi.visibility = View.GONE
            webPreview.visibility = View.VISIBLE
            panelBuild.visibility = View.GONE
            val code = etCode.text.toString()
            webPreview.loadDataWithBaseURL(null, code, "text/html", "UTF-8", null)
        }
        findViewById<Button>(R.id.tabBuild).setOnClickListener {
            panelAi.visibility = View.GONE
            webPreview.visibility = View.GONE
            panelBuild.visibility = View.VISIBLE
        }

        // Lưu Key
        findViewById<Button>(R.id.btnSaveKeys).setOnClickListener {
            prefs.edit()
                .putString("gemini_key", etGeminiKey.text.toString().trim())
                .putString("github_token", etGithubToken.text.toString().trim())
                .putString("repo", etRepo.text.toString().trim())
                .apply()
            tvStatus.text = "Trạng thái: Đã lưu cấu hình!"
        }

        // Gọi AI tạo code
        findViewById<Button>(R.id.btnGenerate).setOnClickListener {
            val key = etGeminiKey.text.toString().trim()
            val prompt = etPrompt.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập Gemini API Key ở tab Build APK", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            etCode.setText("Đang nhờ Gemini AI tạo code...")
            callGemini(key, "Chỉ trả về mã nguồn HTML/CSS/JS hoàn chỉnh để chạy trực tiếp trong WebView. Không giải thích thừa, không bọc markdown ```html.", prompt) { result ->
                runOnUiThread { etCode.setText(cleanCode(result)) }
            }
        }

        // AI Tự kiểm tra & sửa lỗi
        findViewById<Button>(R.id.btnSelfCheck).setOnClickListener {
            val key = etGeminiKey.text.toString().trim()
            val currentCode = etCode.text.toString()
            if (key.isEmpty() || currentCode.isEmpty()) return@setOnClickListener
            etCode.setText("Đang tự kiểm tra & sửa lỗi...")
            callGemini(key, "Kiểm tra lỗi cú pháp, lỗi logic và tối ưu giao diện mobile cho đoạn code sau. Chỉ trả về code hoàn chỉnh đã sửa, không giải thích.", currentCode) { result ->
                runOnUiThread { etCode.setText(cleanCode(result)) }
            }
        }

        // Kích hoạt GitHub Actions Build APK
        findViewById<Button>(R.id.btnTriggerBuild).setOnClickListener {
            val token = etGithubToken.text.toString().trim()
            val repo = etRepo.text.toString().trim()
            if (token.isEmpty() || repo.isEmpty()) {
                tvStatus.text = "Thiếu GitHub Token hoặc tên Repo!"
                return@setOnClickListener
            }
            tvStatus.text = "Đang gửi lệnh build lên GitHub..."
            thread {
                try {
                    val url = URL("[https://api.github.com/repos/$repo/actions/workflows/build-apk.yml/dispatches](https://api.github.com/repos/$repo/actions/workflows/build-apk.yml/dispatches)")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Accept", "application/vnd.github+json")
                        doOutput = true
                    }
                    conn.outputStream.use { it.write("""{"ref":"main"}""".toByteArray()) }
                    val code = conn.responseCode
                    runOnUiThread {
                        tvStatus.text = if (code == 204) "Thành công! GitHub đang build APK..." else "Lỗi GitHub HTTP $code"
                    }
                } catch (e: Exception) {
                    runOnUiThread { tvStatus.text = "Lỗi: ${e.message}" }
                }
            }
        }

        // Mở trang tải APK
        findViewById<Button>(R.id.btnDownloadApk).setOnClickListener {
            val repo = etRepo.text.toString().trim()
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("[https://github.com/$repo/actions](https://github.com/$repo/actions)")))
        }
    }

    private fun callGemini(apiKey: String, sysPrompt: String, userPrompt: String, onDone: (String) -> Unit) {
        thread {
            try {
                val url = URL("[https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey](https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey)")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val body = JSONObject().apply {
                    put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
                }
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val result = JSONObject(text).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                onDone(result)
            } catch (e: Exception) {
                onDone("Lỗi gọi Gemini API: ${e.message}")
            }
        }
    }

    private fun cleanCode(raw: String): String {
        return raw.replace("```html", "").replace("```", "").trim()
    }
}
