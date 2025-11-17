package com.tencongty.autobottiktok.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object TwoCaptchaSolver {
    private const val API_KEY = "d78f29a218a4e9090d40a534ed23a7d1"  // Thay bằng API key của bạn
    private const val CREATE_URL = "http://2captcha.com/in.php"
    private const val RESULT_URL = "http://2captcha.com/res.php"
    private val client = OkHttpClient.Builder()
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Giải reCAPTCHA v2 (VD: Google checkbox)
     * @param siteKey: Google sitekey trên form
     * @param pageUrl: URL trang chứa recaptcha
     * @return g-recaptcha-response token, hoặc null nếu fail
     */
    suspend fun solveRecaptchaV2(siteKey: String, pageUrl: String): String? = withContext(Dispatchers.IO) {
        // 1. Gửi yêu cầu tạo job
        val createForm = FormBody.Builder()
            .add("key", API_KEY)
            .add("method", "userrecaptcha")
            .add("googlekey", siteKey)
            .add("pageurl", pageUrl)
            .build()
        val createReq = Request.Builder().url(CREATE_URL).post(createForm).build()
        val createResp = client.newCall(createReq).execute().body?.string() ?: return@withContext null
        if (!createResp.startsWith("OK|")) return@withContext null
        val captchaId = createResp.split("|")[1]

        // 2. Polling kết quả
        repeat(30) {  // thử tối đa 30 lần, mỗi lần delay 5s
            delay(5000)
            val resultUrl = "$RESULT_URL?key=$API_KEY&action=get&id=$captchaId"
            val resultReq = Request.Builder().url(resultUrl).get().build()
            val resultResp = client.newCall(resultReq).execute().body?.string() ?: return@withContext null
            if (resultResp.startsWith("OK|")) {
                return@withContext resultResp.split("|")[1]
            } else if (resultResp != "CAPCHA_NOT_READY") {
                // lỗi khác
                return@withContext null
            }
        }
        return@withContext null
    }

    /**
     * Giải image-based CAPTCHA (upload base64)
     * @param imageBase64: ảnh CAPTCHA đã encode Base64
     * @return text giải captcha, hoặc null
     */
    suspend fun solveImageCaptcha(imageBase64: String): String? = withContext(Dispatchers.IO) {
        val createForm = FormBody.Builder()
            .add("key", API_KEY)
            .add("method", "base64")
            .add("body", imageBase64)
            .add("json", "1")
            .build()
        val createReq = Request.Builder().url(CREATE_URL).post(createForm).build()
        val createResp = client.newCall(createReq).execute().body?.string() ?: return@withContext null
        val createJson = JSONObject(createResp)
        if (createJson.optString("status") != "1") return@withContext null
        val captchaId = createJson.getString("request")

        // Polling
        repeat(30) {
            delay(5000)
            val resultUrl = "$RESULT_URL?key=$API_KEY&action=get&id=$captchaId&json=1"
            val resultReq = Request.Builder().url(resultUrl).get().build()
            val resultResp = client.newCall(resultReq).execute().body?.string() ?: return@withContext null
            val resJson = JSONObject(resultResp)
            if (resJson.optString("status") == "1") {
                return@withContext resJson.getString("request")
            }
        }
        return@withContext null
    }
}
