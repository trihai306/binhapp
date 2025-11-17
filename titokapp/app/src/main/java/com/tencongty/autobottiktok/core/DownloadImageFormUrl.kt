package com.tencongty.autobottiktok.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

suspend fun Context.downloadAndSaveImage(
    imageUrl: String,
    displayName: String = "download_${System.currentTimeMillis()}"
): Uri? = withContext(Dispatchers.IO) {
    try {
        println("📥 Bắt đầu tải ảnh từ: $imageUrl")

        // 1. Tải ảnh từ URL
        val url = URL(imageUrl)
        val conn = url.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.doInput = true
        conn.setRequestProperty("User-Agent", "Mozilla/5.0")
        conn.setRequestProperty("Accept", "image/*")
        conn.setRequestProperty("Accept-Encoding", "identity")
        conn.connectTimeout = 30000
        conn.readTimeout = 30000
        conn.connect()

        if (conn.responseCode != HttpURLConnection.HTTP_OK) {
            val errorStream = conn.errorStream
            val errorMessage = errorStream?.bufferedReader()?.use { it.readText() } ?: "Không có nội dung lỗi"
            println("❌ Phản hồi HTTP không thành công: ${conn.responseCode}, Nội dung: $errorMessage")
            return@withContext null
        }

        val input: InputStream = conn.inputStream
        val bitmap: Bitmap? = try {
            BitmapFactory.decodeStream(input)
        } catch (e: Exception) {
            println("❌ Lỗi khi decode InputStream: ${e.message}")
            null
        }
        input.close()

        if (bitmap == null) {
            println("❌ Không thể decode ảnh từ URL: $imageUrl")
            return@withContext null
        }

        // 2. Lấy đuôi file từ header hoặc URL
        val extension = conn.contentType?.let { contentType ->
            when {
                contentType.contains("image/png") -> "png"
                contentType.contains("image/webp") -> "webp"
                else -> "jpg"
            }
        } ?: imageUrl.substringAfterLast(".", "jpg").lowercase()

        val mimeType = when (extension) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }

        val finalDisplayName = if (displayName.endsWith(".$extension")) {
            displayName
        } else {
            "$displayName.$extension"
        }
        println("📝 File sẽ được lưu với tên: $finalDisplayName, mimeType: $mimeType")

        // 3. Chuẩn bị thông tin lưu ảnh
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, finalDisplayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.IS_PENDING, 1)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AutoBotTikTok")
            }
        }

        val resolver = contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        val imageUri = resolver.insert(collection, values) ?: run {
            println("❌ Không thể tạo URI")
            return@withContext null
        }
        println("📍 URI được tạo: $imageUri")

        // 4. Ghi ảnh vào OutputStream
        resolver.openOutputStream(imageUri)?.use { out ->
            val format = when (extension) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.JPEG
                else -> Bitmap.CompressFormat.JPEG
            }

            val success = bitmap.compress(format, 90, out)
            out.flush()
            if (!success) {
                println("❌ Không thể ghi ảnh vào OutputStream")
                resolver.delete(imageUri, null, null)
                return@withContext null
            }
        } ?: run {
            println("❌ OutputStream null")
            resolver.delete(imageUri, null, null)
            return@withContext null
        }

        // 5. Kiểm tra kích thước file
        resolver.openFileDescriptor(imageUri, "r")?.use { pfd ->
            val size = pfd.statSize
            println("📏 Kích thước file: $size bytes")
            if (size <= 0) {
                println("❌ File rỗng, xóa URI: $imageUri")
                resolver.delete(imageUri, null, null)
                return@withContext null
            }
        }

        // 6. Xác minh file hợp lệ
        resolver.openInputStream(imageUri)?.use { input ->
            val testBitmap = BitmapFactory.decodeStream(input)
            println("✅ File hợp lệ, kích thước bitmap: ${testBitmap?.width}x${testBitmap?.height}")
        } ?: println("❌ Không thể mở InputStream từ URI")

        // 7. Cập nhật MediaStore
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            val updated = resolver.update(imageUri, values, null, null)
            println("📝 Cập nhật IS_PENDING: $updated hàng")
            if (updated == 0) {
                println("⚠️ Cập nhật IS_PENDING thất bại")
            }
        } else {
            // Sử dụng MediaScannerConnection cho Android < Q
            var scanCompleted = false
            MediaScannerConnection.scanFile(this@downloadAndSaveImage, arrayOf(getRealPathFromURI(imageUri)), null) { path, uri ->
                println("📢 Quét file hoàn tất: $path, URI: $uri")
                scanCompleted = true
            }
            // Đợi quét hoàn tất (không block thread lâu)
            withTimeoutOrNull(5000) { // Đợi tối đa 5 giây
                while (!scanCompleted) {
                    delay(100)
                }
            } ?: println("⚠️ Quét file timeout sau 5 giây")
        }

        // 9. Kiểm tra kích thước từ MediaStore
        val cursor = resolver.query(imageUri, arrayOf(MediaStore.Images.Media.SIZE), null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val size = it.getLong(it.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE))
                println("📏 Kích thước MediaStore: $size bytes")
            }
        }

        println("✅ Ảnh đã được lưu thành công: $imageUri")
        imageUri
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

// Hàm chuyển đổi Uri sang đường dẫn thực tế (cho Android < Q)
private fun Context.getRealPathFromURI(uri: Uri): String {
    val cursor = contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val idx = it.getColumnIndex(MediaStore.Images.ImageColumns.DATA)
            return if (idx >= 0) it.getString(idx) else uri.toString()
        }
    }
    return uri.toString()
}
