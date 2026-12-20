package com.darai.facade

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.util.concurrent.TimeUnit
import android.util.Base64

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client = OkHttpClient.Builder()
        .callTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private lateinit var originalView: ImageView
    private lateinit var resultView: ImageView
    private lateinit var status: TextView
    private lateinit var styleSpinner: Spinner
    private lateinit var generateButton: Button
    private var sourceBitmap: Bitmap? = null
    private var cameraUri: Uri? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { loadImage(it) }
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) cameraUri?.let { loadImage(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 20)
            setBackgroundColor(0xFFF7F5F0.toInt())
        }
        val title = TextView(this).apply {
            text = "واجهتي"
            textSize = 30f
            setTextColor(0xFF24352D.toInt())
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "حوّل واجهة منزلك إلى تصميم عصري"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xFF5E665F.toInt())
            setPadding(0, 6, 0, 18)
        }
        page.addView(title)
        page.addView(subtitle)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val camera = Button(this).apply {
            text = "📷 تصوير الواجهة"
            setOnClickListener { openCamera() }
        }
        val gallery = Button(this).apply {
            text = "اختيار صورة"
            setOnClickListener { pickImage.launch("image/*") }
        }
        actions.addView(camera, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(gallery, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(actions)

        val styleLabel = TextView(this).apply {
            text = "اختر نمط الواجهة"
            textSize = 16f
            setTextColor(0xFF24352D.toInt())
            setPadding(0, 16, 0, 5)
        }
        page.addView(styleLabel)
        styleSpinner = Spinner(this)
        val styles = listOf(
            "عصري بسيط",
            "فاخر بالحجر والزجاج",
            "مودرن مغاربي",
            "أبيض وخشب طبيعي",
            "كلاسيكي أنيق"
        )
        styleSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, styles)
        page.addView(styleSpinner)

        val previews = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        originalView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFFE2E0DA.toInt())
            contentDescription = "الصورة الأصلية"
        }
        resultView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFFE2E0DA.toInt())
            contentDescription = "التصميم الجديد"
        }
        previews.addView(originalView, LinearLayout.LayoutParams(0, 300, 1f).apply { marginEnd = 6 })
        previews.addView(resultView, LinearLayout.LayoutParams(0, 300, 1f).apply { marginStart = 6 })
        val labels = TextView(this).apply {
            text = "الصورة الأصلية                         التصميم الجديد"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF5E665F.toInt())
            setPadding(0, 5, 0, 8)
        }
        page.addView(previews)
        page.addView(labels)

        generateButton = Button(this).apply {
            text = "صمّم واجهتي بالذكاء الاصطناعي"
            isEnabled = false
            setOnClickListener { generateFacade() }
        }
        page.addView(generateButton)
        status = TextView(this).apply {
            text = "ابدأ بتصوير واجهة منزلك أو اختر صورة من المعرض."
            textSize = 13f
            setTextColor(0xFF47564D.toInt())
            setPadding(4, 12, 4, 0)
            gravity = Gravity.CENTER
        }
        page.addView(status)

        val scroll = ScrollView(this)
        scroll.addView(page)
        setContentView(scroll)
    }

    private fun openCamera() {
        try {
            val file = File(cacheDir, "facade_${System.currentTimeMillis()}.jpg")
            cameraUri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            takePhoto.launch(cameraUri!!)
        } catch (e: Exception) {
            status.text = "تعذر فتح الكاميرا: ${e.localizedMessage}"
        }
    }

    private fun loadImage(uri: Uri) {
        try {
            contentResolver.openInputStream(uri).use { input ->
                val raw = BitmapFactory.decodeStream(input) ?: error("الصورة غير مدعومة")
                // Downscale before upload to keep mobile memory and data use reasonable.
                val maxSide = 768
                val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height))
                val w = (raw.width * scale).toInt().coerceAtLeast(1)
                val h = (raw.height * scale).toInt().coerceAtLeast(1)
                sourceBitmap = Bitmap.createScaledBitmap(raw, w, h, true)
                originalView.setImageBitmap(sourceBitmap)
                resultView.setImageDrawable(null)
                generateButton.isEnabled = true
                status.text = "تم اختيار الصورة. اختر النمط ثم اضغط تصميم."
            }
        } catch (e: Exception) {
            status.text = "لم أستطع قراءة الصورة: ${e.localizedMessage}"
        }
    }

    private fun generateFacade() {
        val bitmap = sourceBitmap ?: return
        generateButton.isEnabled = false
        status.text = "جارٍ تجهيز الصورة وإرسال طلب التصميم..."
        val selectedStyle = styleSpinner.selectedItem.toString()
        scope.launch {
            try {
                val output = withContext(Dispatchers.IO) { requestRedesign(bitmap, selectedStyle) }
                resultView.setImageBitmap(output)
                status.text = "اكتمل التصميم. يمكنك أخذ لقطة شاشة لحفظ النتيجة حالياً."
            } catch (e: Exception) {
                status.text = "تعذر إنشاء التصميم: ${e.message ?: "خطأ غير معروف"}"
            } finally {
                generateButton.isEnabled = true
            }
        }
    }

    private suspend fun requestRedesign(bitmap: Bitmap, style: String): Bitmap {
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val stylePrompt = when (style) {
            "فاخر بالحجر والزجاج" -> "luxury contemporary facade, natural stone cladding, large elegant windows, warm architectural lighting"
            "مودرن مغاربي" -> "modern North African Maghrebi residential facade, refined geometric details, local stone, shaded openings"
            "أبيض وخشب طبيعي" -> "minimalist white plaster facade, natural wood accents, clean lines, elegant windows"
            "كلاسيكي أنيق" -> "refined contemporary-classic residential facade, balanced proportions, elegant stone details"
            else -> "modern minimalist residential facade, clean geometric lines, elegant materials"
        }
        val prompt = "Photorealistic architectural renovation of the exact same house shown in the input photo. Redesign only the exterior facade in this style: $stylePrompt. Preserve the building footprint, number of floors, overall structure, camera viewpoint, street context and perspective. Make a realistic buildable residential facade, coherent doors and windows, high quality architectural visualization, daylight. Do not add extra floors, do not change the camera angle, no text, no watermark."
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("source_image", encoded)
            put("source_processing", "img2img")
            put("params", JSONObject().apply {
                put("width", ((bitmap.width.coerceAtMost(768) / 64) * 64).coerceAtLeast(64))
                put("height", ((bitmap.height.coerceAtMost(768) / 64) * 64).coerceAtLeast(64))
                put("steps", 24)
                put("cfg_scale", 7.5)
                put("n", 1)
                put("sampler_name", "k_euler")
            })
            put("r2", true)
            put("shared", false)
            put("nsfw", false)
            put("censor_nsfw", true)
        }
        val media = "application/json; charset=utf-8".toMediaType()
        val submit = Request.Builder()
            .url("https://aihorde.net/api/v2/generate/async")
            .addHeader("apikey", "0000000000")
            .addHeader("Client-Agent", "Wajhati:0.1.0:android-app")
            .post(payload.toString().toRequestBody(media))
            .build()
        val submitJson = client.newCall(submit).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("خدمة التصميم رفضت الطلب (${response.code}): ${body.take(220)}")
            JSONObject(body)
        }
        val id = submitJson.optString("id")
        if (id.isBlank()) error("لم يصل رقم طلب من خدمة التصميم")

        var resultUrl: String? = null
        for (attempt in 1..90) {
            delay(4_000)
            val check = Request.Builder()
                .url("https://aihorde.net/api/v2/generate/status/$id")
                .addHeader("apikey", "0000000000")
                .addHeader("Client-Agent", "Wajhati:0.1.0:android-app")
                .get().build()
            val json = client.newCall(check).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("خطأ أثناء متابعة التصميم (${response.code})")
                JSONObject(body)
            }
            if (json.optBoolean("faulted")) error("لم يتمكن أي جهاز متاح من تنفيذ الطلب. حاول لاحقاً.")
            val generations = json.optJSONArray("generations")
            if (json.optBoolean("done") && generations != null && generations.length() > 0) {
                resultUrl = generations.getJSONObject(0).optString("img")
                if (!resultUrl.isNullOrBlank()) break
            }
            withContext(Dispatchers.Main) {
                status.text = "جارٍ انتظار جهاز معالجة متاح... ($attempt/90)"
            }
        }
        val url = resultUrl ?: error("انتهى وقت الانتظار. قد تكون طوابير الخدمة مزدحمة.")
        val imageRequest = Request.Builder().url(url).get().build()
        val imageBytes = client.newCall(imageRequest).execute().use { response ->
            if (!response.isSuccessful) error("تعذر تنزيل التصميم النهائي")
            response.body?.bytes() ?: error("الصورة الناتجة فارغة")
        }
       return BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: error("ملف الصورة الناتجة غير صالح")
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
