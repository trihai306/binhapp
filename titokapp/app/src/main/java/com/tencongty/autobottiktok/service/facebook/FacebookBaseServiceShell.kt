package com.tencongty.autobottiktok.service.facebook

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import com.tencongty.autobottiktok.core.BaseShellInteraction
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Facebook Base Service Shell - Base class cho shell operations và OpenCV
 * Chứa các hàm cơ bản: shell commands, OpenCV template matching, app control
 * Không chứa logic tương tác Facebook cụ thể
 */
class FacebookBaseServiceShell(service: AccessibilityService) : BaseShellInteraction(service) {

    companion object {
        private const val TAG = "FacebookBaseServiceShell"
        private val FACEBOOK_PACKAGES = listOf("com.facebook.katana")
        
        // Performance constants
        private const val DEFAULT_THRESHOLD = 0.8
        private val ADAPTIVE_THRESHOLDS = doubleArrayOf(0.95, 0.9, 0.8, 0.7, 0.6, 0.5)
        private const val SCREENSHOT_CACHE_TIME_MS = 2000L
        private const val MAX_CACHE_SIZE = 50
        private const val MEMORY_WARNING_THRESHOLD = 80.0
        private const val DEFAULT_DELAY_MS = 500L
        
        // Debug mode
        private const val DEBUG_MODE = false
        private const val DEBUG = DEBUG_MODE
    }

    // Performance optimization
    private var performanceConfig = PerformanceConfig(
        enableCaching = true,
        maxCacheSize = MAX_CACHE_SIZE,
        parallelProcessing = true,
        maxThreads = 4,
        memoryOptimization = true,
        debugMode = DEBUG_MODE
    )
    
    // Caching system (OpenCV đã được xóa)
    // private val templateCache = mutableMapOf<String, OpenCVService.TemplateMatchResult>()
    private val imageCache = mutableMapOf<String, android.graphics.Bitmap>()
    private var lastScreenshotPath = ""
    private var lastScreenshotTime = 0L
    
    // Thread-safe operations
    @Volatile private var isProcessing = false

    // ==================== OPENCV DELEGATION (ĐÃ XÓA) ====================
    // OpenCV đã được xóa khỏi project, các hàm dưới đây trả về giá trị mặc định
    
    /**
     * Initialize OpenCV với timeout protection - ĐÃ XÓA
     */
    suspend fun initializeOpenCVWithTimeout(): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Tìm nhiều template trong ảnh màn hình - ĐÃ XÓA
     */
    suspend fun findAllTemplatesInScreen(templatePath: String, threshold: Double = 0.8): List<Any> {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return emptyList()
    }

    /**
     * Tìm template với adaptive threshold - ĐÃ XÓA
     */
    suspend fun findTemplateAdaptiveThreshold(templatePath: String, @Suppress("UNUSED_PARAMETER") initialThreshold: Double = DEFAULT_THRESHOLD): Any? {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return null
    }
    
    /**
     * Fallback mechanism - ĐÃ XÓA
     */
    private suspend fun tryFallbackTemplateMatching(templatePath: String): Any? {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return null
    }


    // ==================== APP CONTROL ====================

    /**
     * Mở Facebook với logic đóng app trước
     */
    fun startFacebook(maxRetries: Int = 2, forceRestart: Boolean = true): Boolean {
        logInfoInternal("🚀 Bắt đầu mở Facebook bằng shell...")

        if (forceRestart) {
            logDebugInternal("🛑 Đóng Facebook trước khi mở...")
            val closed = forceStopFacebook()
            if (closed) {
                logDebugInternal("✅ Đã đóng Facebook thành công")
            } else {
                logWarningInternal("⚠️ forceStop trả về false (có thể app đã không chạy)")
            }
            try { Thread.sleep(1500) } catch (_: InterruptedException) {}
        }

        var attempt = 0
        while (attempt < maxRetries) {
            attempt++
            logDebugInternal("🔄 Lần thử mở Facebook $attempt/$maxRetries")

            val success = startApp(FACEBOOK_PACKAGES.first())
            if (success) {
                logInfoInternal("✅ Mở Facebook thành công")
                return true
            } else {
                logWarningInternal("⚠️ Mở Facebook thất bại ở lần thử $attempt")
                if (attempt < maxRetries) {
                    Thread.sleep(2000)
                }
            }
        }

        logErrorInternal("❌ Không thể mở Facebook sau $maxRetries lần thử", null)
        return false
    }

    /**
     * Đóng Facebook bằng shell
     */
    fun forceStopFacebook(): Boolean {
        logDebugInternal("🛑 Đóng Facebook bằng shell...")
        return forceStopApp(FACEBOOK_PACKAGES.first())
    }

    /**
     * Kiểm tra Facebook đang mở
     */
    fun isFacebookInForeground(): Boolean {
        return FACEBOOK_PACKAGES.any { isAppInForeground(it) }
    }

    /**
     * Chờ Facebook mở
     */
    suspend fun waitForFacebookLaunch(maxWaitMs: Long = 10000L, checkIntervalMs: Long = 300L): Boolean {
        val (ok, _) = waitForAppToLaunch(FACEBOOK_PACKAGES, maxWaitMs, checkIntervalMs)
        return ok
    }

    // ==================== SCROLL OPERATIONS ====================

    /**
     * Scroll để tìm element bằng shell
     */
    suspend fun scrollFindElement(
        maxScrolls: Int = 10,
        scrollDirection: ScrollDirection = ScrollDirection.DOWN,
        scrollDurationMs: Long = 300L,
        waitBetweenScrollsMs: Long = 600L
    ): Boolean {
        return try {
            if (DEBUG_MODE) {
                logDebugInternal("🔍 Scroll tìm element bằng shell: maxScrolls=$maxScrolls, direction=$scrollDirection")
            }

            var scrollCount = 0
            var found = false

            while (scrollCount < maxScrolls && !found) {
                scrollCount++

                if (DEBUG_MODE) {
                    logDebugInternal("🔄 Scroll lần $scrollCount/$maxScrolls")
                }

                // Thực hiện scroll
                val scrollSuccess = when (scrollDirection) {
                    ScrollDirection.DOWN -> swipeBottomToTop(scrollDurationMs)
                    ScrollDirection.UP -> swipeTopToBottom(scrollDurationMs)
                    ScrollDirection.BOTH -> {
                        swipeTopToBottom(scrollDurationMs) || swipeBottomToTop(scrollDurationMs)
                    }
                }

                if (!scrollSuccess) {
                    if (DEBUG_MODE) logDebugInternal("⚠️ Scroll thất bại ở lần $scrollCount")
                    break
                }

                // Chờ UI ổn định
                delay(waitBetweenScrollsMs)

                // Ở đây có thể thêm logic kiểm tra element (nếu cần)
                // Hiện tại chỉ scroll mà không kiểm tra cụ thể
            }

            if (DEBUG_MODE) {
                logDebugInternal("✅ Scroll hoàn thành: $scrollCount scrolls")
            }

            true
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi scroll tìm element: ${e.message}", e as Throwable)
            false
        }
    }

    /**
     * Tap template với advanced matching
     */
    suspend fun tapTemplateAdvanced(templatePath: String, threshold: Double = 0.8): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Click vào template sử dụng kết quả từ findTemplateSmart - tích hợp chờ đợi
     * Hàm tổng quát để tái sử dụng trong các workflow
     */
    suspend fun clickTemplateFromResult(
        result: Any,
        templateName: String = "template",
        pressMs: Long = 100L,
        waitAfterClickMs: Long = 500L
    ): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Tìm và click template trong một bước - hàm tổng quát với tích hợp chờ đợi
     */
    suspend fun findAndClickTemplate(
        templatePath: String,
        templateName: String = "template",
        strategies: List<TemplateStrategy> = listOf(
            TemplateStrategy.ADAPTIVE_THRESHOLD,
            TemplateStrategy.COLOR_MATCHING,
            TemplateStrategy.FEATURE_MATCHING
        ),
        pressMs: Long = 100L,
        waitAfterClickMs: Long = 500L
    ): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Tìm và click template với fallback mechanism
     */
    suspend fun findAndClickTemplateWithFallback(
        templatePath: String,
        templateName: String = "template",
        primaryStrategies: List<TemplateStrategy> = listOf(
            TemplateStrategy.ADAPTIVE_THRESHOLD,
            TemplateStrategy.COLOR_MATCHING
        ),
        fallbackStrategies: List<TemplateStrategy> = listOf(
            TemplateStrategy.FEATURE_MATCHING,
            TemplateStrategy.EDGE_DETECTION
        ),
        pressMs: Long = 100L,
        waitAfterClickMs: Long = 500L
    ): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Smart template matching với multiple strategies và timeout protection - tích hợp chờ đợi
     */
    suspend fun findTemplateSmart(templatePath: String, strategies: List<TemplateStrategy> = listOf(
        TemplateStrategy.ADAPTIVE_THRESHOLD,
        TemplateStrategy.MULTI_SCALE,
        TemplateStrategy.FEATURE_MATCHING
    )): Any? {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return null
    }

    /**
     * Tìm template theo màu sắc
     */
    private suspend fun findTemplateByColor(@Suppress("UNUSED_PARAMETER") templatePath: String): Any? {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return null
    }

    /**
     * Lấy màu trung bình của bitmap
     */
    private fun getAverageColor(bitmap: android.graphics.Bitmap): Int {
        var r = 0
        var g = 0
        var b = 0
        val pixelCount = bitmap.width * bitmap.height
        
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
            }
        }
        
        r /= pixelCount
        g /= pixelCount
        b /= pixelCount
        
        return (r shl 16) or (g shl 8) or b
    }

    /**
     * Chuyển đổi RGB sang HSV
     */
    private fun rgbToHsv(rgb: Int): IntArray {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        
        val rNorm = r / 255.0
        val gNorm = g / 255.0
        val bNorm = b / 255.0
        
        val max = maxOf(rNorm, gNorm, bNorm)
        val min = minOf(rNorm, gNorm, bNorm)
        val delta = max - min
        
        var h = 0.0
        when {
            delta == 0.0 -> h = 0.0
            max == rNorm -> h = 60 * (((gNorm - bNorm) / delta) % 6)
            max == gNorm -> h = 60 * ((bNorm - rNorm) / delta + 2)
            max == bNorm -> h = 60 * ((rNorm - gNorm) / delta + 4)
        }
        
        val s = if (max == 0.0) 0.0 else delta / max
        val v = max
        
        return intArrayOf(
            (h * 180 / 360).toInt(),
            (s * 255).toInt(),
            (v * 255).toInt()
        )
    }


    // ==================== FOLDER MANAGEMENT ====================

    /**
     * Tạo tất cả folders cần thiết
     */
    fun createImageFolders(): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Lấy đường dẫn folder theo loại - ĐÃ XÓA
     */
    fun getImageFolder(folderType: Any): String {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return ""
    }

    /**
     * Lưu ảnh vào folder cụ thể - ĐÃ XÓA
     */
    suspend fun saveImageToFolder(
        bitmap: Bitmap,
        filename: String,
        folderType: Any,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG,
        quality: Int = 100
    ): Boolean {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return false
    }

    /**
     * Lấy danh sách ảnh trong folder - ĐÃ XÓA
     */
    fun getImagesInFolder(folderType: Any): List<String> {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return emptyList()
    }

    /**
     * Xóa ảnh cũ trong folder - ĐÃ XÓA
     */
    fun cleanOldImages(folderType: Any, maxAgeHours: Int = 24): Int {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return 0
    }

    /**
     * Lấy thông tin folder - ĐÃ XÓA
     */
    fun getFolderInfo(folderType: Any): Any {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return Any()
    }

    /**
     * Lưu template với tên tự động
     */
    suspend fun saveTemplateWithAutoName(
        x: Int, y: Int, width: Int, height: Int,
        templateName: String,
        applyPreprocessing: Boolean = false
    ): String? {
        return try {
            logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
            val templatePath = "" // "${getImageFolder(OpenCVService.ImageFolderType.TEMPLATES)}/$templateName.png"
            val success = false // openCVService.saveTemplateFromScreen(OpenCVService.ImageFolderType.TEMPLATES, templateName)
            if (success) {
                logInfoInternal("✅ Lưu template thành công: $templatePath")
                templatePath
            } else {
                logWarningInternal("⚠️ Lưu template thất bại")
                null
            }
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi lưu template: ${e.message}", e as Throwable)
            null
        }
    }

    /**
     * Tạo template từ vùng được chọn với preprocessing
     */
    suspend fun createTemplateFromSelection(
        x: Int, y: Int, width: Int, height: Int,
        templateName: String,
        preprocessingOptions: PreprocessingOptions = PreprocessingOptions()
    ): String? {
        return try {
            logInfoInternal("🎨 Tạo template với preprocessing: $templateName")
            
            // Chụp ảnh màn hình
            val screenshotPath = takeSmartScreenshot() ?: return null
            
            // Load bitmap
            val bitmap = android.graphics.BitmapFactory.decodeFile(screenshotPath)
            if (bitmap == null) {
                logErrorInternal("❌ Không thể load ảnh màn hình")
                return null
            }
            
            // Crop vùng được chọn
            val croppedBitmap = android.graphics.Bitmap.createBitmap(bitmap, x, y, width, height)
            
            // Apply preprocessing
            val processedBitmap = applyPreprocessing(croppedBitmap, preprocessingOptions)
            
            // Lưu template
            val templatePath = "" // "${getImageFolder(OpenCVService.ImageFolderType.TEMPLATES)}/$templateName.png" // OpenCV đã được xóa
            val success = saveBitmapToFile(processedBitmap, templatePath)
            
            if (success) {
                logInfoInternal("✅ Tạo template thành công: $templatePath")
                templatePath
            } else {
                logWarningInternal("⚠️ Lưu template thất bại")
                null
            }
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi tạo template: ${e.message}", e as Throwable)
            null
        }
    }

    /**
     * Apply preprocessing cho bitmap
     */
    private fun applyPreprocessing(bitmap: android.graphics.Bitmap, options: PreprocessingOptions): android.graphics.Bitmap {
        var processedBitmap = bitmap
        
        try {
            // Resize nếu cần
            if (options.resizeWidth > 0 && options.resizeHeight > 0) {
                processedBitmap = android.graphics.Bitmap.createScaledBitmap(
                    processedBitmap, 
                    options.resizeWidth, 
                    options.resizeHeight, 
                    true
                )
            }
            
            // Convert to grayscale nếu cần
            if (options.convertToGrayscale) {
                processedBitmap = convertToGrayscale(processedBitmap)
            }
            
            // Apply blur nếu cần
            if (options.blurRadius > 0) {
                processedBitmap = applyBlur(processedBitmap, options.blurRadius)
            }
            
            // Apply contrast nếu cần
            if (options.contrast != 1.0f) {
                processedBitmap = applyContrast(processedBitmap, options.contrast)
            }
            
            // Apply brightness nếu cần
            if (options.brightness != 0) {
                processedBitmap = applyBrightness(processedBitmap, options.brightness)
            }
            
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi preprocessing: ${e.message}", e as Throwable)
        }
        
        return processedBitmap
    }

    /**
     * Convert bitmap to grayscale
     */
    private fun convertToGrayscale(bitmap: android.graphics.Bitmap): android.graphics.Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val grayscaleBitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                
                val gray = (r * 0.299 + g * 0.587 + b * 0.114).toInt()
                val grayPixel = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
                grayscaleBitmap.setPixel(x, y, grayPixel)
            }
        }
        
        return grayscaleBitmap
    }

    /**
     * Apply blur effect
     */
    private fun applyBlur(bitmap: android.graphics.Bitmap, radius: Int): android.graphics.Bitmap {
        // Simple box blur implementation
        val width = bitmap.width
        val height = bitmap.height
        val blurredBitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val nx = (x + dx).coerceIn(0, width - 1)
                        val ny = (y + dy).coerceIn(0, height - 1)
                        val pixel = bitmap.getPixel(nx, ny)
                        r += (pixel shr 16) and 0xFF
                        g += (pixel shr 8) and 0xFF
                        b += pixel and 0xFF
                        count++
                    }
                }
                
                r /= count
                g /= count
                b /= count
                
                val blurredPixel = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                blurredBitmap.setPixel(x, y, blurredPixel)
            }
        }
        
        return blurredBitmap
    }

    /**
     * Apply contrast adjustment
     */
    private fun applyContrast(bitmap: android.graphics.Bitmap, contrast: Float): android.graphics.Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val contrastedBitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                val r = ((pixel shr 16) and 0xFF).toFloat()
                val g = ((pixel shr 8) and 0xFF).toFloat()
                val b = (pixel and 0xFF).toFloat()
                
                val newR = ((r - 128) * contrast + 128).coerceIn(0f, 255f).toInt()
                val newG = ((g - 128) * contrast + 128).coerceIn(0f, 255f).toInt()
                val newB = ((b - 128) * contrast + 128).coerceIn(0f, 255f).toInt()
                
                val newPixel = (0xFF shl 24) or (newR shl 16) or (newG shl 8) or newB
                contrastedBitmap.setPixel(x, y, newPixel)
            }
        }
        
        return contrastedBitmap
    }

    /**
     * Apply brightness adjustment
     */
    private fun applyBrightness(bitmap: android.graphics.Bitmap, brightness: Int): android.graphics.Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val brightenedBitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                val r = ((pixel shr 16) and 0xFF + brightness).coerceIn(0, 255)
                val g = ((pixel shr 8) and 0xFF + brightness).coerceIn(0, 255)
                val b = (pixel and 0xFF + brightness).coerceIn(0, 255)
                
                val newPixel = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                brightenedBitmap.setPixel(x, y, newPixel)
            }
        }
        
        return brightenedBitmap
    }

    /**
     * Lưu bitmap vào file
     */
    private fun saveBitmapToFile(bitmap: android.graphics.Bitmap, filePath: String): Boolean {
        return try {
            val file = java.io.File(filePath)
            file.parentFile?.mkdirs()
            
            val outputStream = java.io.FileOutputStream(file)
            val success = bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.close()
            
            success
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi lưu bitmap: ${e.message}", e as Throwable)
            false
        }
    }

    /**
     * Lấy thông tin tất cả folders
     */
    fun getAllFoldersInfo(): Map<Any, Any> {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return emptyMap()
    }

    /**
     * Dọn dẹp tất cả folders - ĐÃ XÓA
     */
    fun cleanAllOldImages(maxAgeHours: Int = 24): Map<Any, Int> {
        logWarningInternal("⚠️ OpenCV đã được xóa khỏi project")
        return emptyMap()
    }

    // ==================== PERFORMANCE MANAGEMENT ====================

    /**
     * Cấu hình performance
     */
    fun configurePerformance(config: PerformanceConfig) {
        performanceConfig = config
        logInfoInternal("⚙️ Cấu hình performance: $config")
    }

    /**
     * Xóa cache để giải phóng memory
     */
    fun clearAllCaches() {
        // templateCache.clear() // OpenCV đã được xóa
        imageCache.clear()
        // openCVService.clearTemplateCache() // OpenCV đã được xóa
        logInfoInternal("🧹 Đã xóa tất cả cache")
    }

    /**
     * Kiểm tra memory usage
     */
    fun getMemoryUsage(): MemoryUsage {
        val runtime = Runtime.getRuntime()
        val totalMemory = runtime.totalMemory()
        val freeMemory = runtime.freeMemory()
        val usedMemory = totalMemory - freeMemory
        val maxMemory = runtime.maxMemory()
        
        return MemoryUsage(
            totalMemory = totalMemory,
            usedMemory = usedMemory,
            freeMemory = freeMemory,
            maxMemory = maxMemory,
            cacheSize = /* templateCache.size + */ imageCache.size
        )
    }

    /**
     * Tối ưu memory nếu cần - cải tiến
     */
    fun optimizeMemoryIfNeeded() {
        val memoryUsage = getMemoryUsage()
        val usagePercent = memoryUsage.getUsagePercent()
        
        if (usagePercent > MEMORY_WARNING_THRESHOLD) {
            logWarningInternal("⚠️ Memory usage cao: ${usagePercent.toInt()}% - Đang tối ưu...")
            
            // Xóa cache cũ một cách thông minh
            cleanupCache()
            
            // Garbage collection
            System.gc()
            
            logInfoInternal("✅ Đã tối ưu memory")
        }
    }
    
    /**
     * Cleanup cache thông minh
     */
    private fun cleanupCache() {
        // Xóa template cache cũ - OpenCV đã được xóa
        // if (templateCache.size > performanceConfig.maxCacheSize) {
        //     val keysToRemove = templateCache.keys.take(templateCache.size - performanceConfig.maxCacheSize)
        //     keysToRemove.forEach { templateCache.remove(it) }
        // }
        
        // Xóa image cache cũ
        if (imageCache.size > performanceConfig.maxCacheSize) {
            val keysToRemove = imageCache.keys.take(imageCache.size - performanceConfig.maxCacheSize)
            keysToRemove.forEach { 
                imageCache[it]?.recycle()
                imageCache.remove(it) 
            }
        }
    }

    /**
     * Batch processing cho nhiều templates - tối ưu hóa
     */
    suspend fun processTemplatesBatch(
        templatePaths: List<String>,
        @Suppress("UNUSED_PARAMETER") threshold: Double = DEFAULT_THRESHOLD,
        strategies: List<TemplateStrategy> = listOf(TemplateStrategy.ADAPTIVE_THRESHOLD)
    ): Map<String, Any?> {
        if (isProcessing) {
            logWarningInternal("⚠️ Đang xử lý batch khác, bỏ qua")
            return emptyMap()
        }
        
        return try {
            isProcessing = true
            logInfoInternal("🔄 Batch processing ${templatePaths.size} templates")
            
            val results = mutableMapOf<String, Any?>()
            
            templatePaths.forEachIndexed { index, templatePath ->
                val result = findTemplateSmart(templatePath, strategies)
                results[templatePath] = result
                
                // Tối ưu memory sau mỗi 5 templates
                if (performanceConfig.memoryOptimization && (index + 1) % 5 == 0) {
                    optimizeMemoryIfNeeded()
                }
            }
            
            logInfoInternal("✅ Batch processing hoàn thành")
            results
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi batch processing: ${e.message}", e as Throwable)
            emptyMap()
        } finally {
            isProcessing = false
        }
    }



    /**
     * Smart screenshot - tối ưu hóa với caching và error handling
     */
    suspend fun takeSmartScreenshot(forceRefresh: Boolean = false, maxAgeMs: Long = SCREENSHOT_CACHE_TIME_MS): String? {
        return try {
            val currentTime = System.currentTimeMillis()
            val isRecent = (currentTime - lastScreenshotTime) < maxAgeMs
            
            if (!forceRefresh && isRecent && lastScreenshotPath.isNotEmpty()) {
                logDebugInternal("♻️ Sử dụng ảnh màn hình cũ: $lastScreenshotPath")
                return lastScreenshotPath
            }
            
            val filename = "smart_screenshot_${currentTime}.png"
            val success = takeScreenshot(filename)
            
            if (success) {
                lastScreenshotPath = "/sdcard/Pictures/AutoBotTikTok/screenshots/$filename"
                lastScreenshotTime = currentTime
                logDebugInternal("📸 Chụp ảnh mới thành công: $filename")
                lastScreenshotPath
            } else {
                logErrorInternal("❌ Chụp ảnh thất bại", null)
                null
            }
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi smart screenshot: ${e.message}", e as Throwable)
            null
        }
    }
    
    /**
     * Chụp ảnh màn hình với optimization
     */
    private fun takeScreenshot(filename: String): Boolean {
        return try {
            val dirPath = "/sdcard/Pictures/AutoBotTikTok/screenshots"
            try { File(dirPath).mkdirs() } catch (_: Exception) {}
            val filePath = "$dirPath/$filename"
            val cmd = "screencap -p $filePath"
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val exitCode = process.waitFor()
            exitCode == 0
        } catch (e: Exception) {
            logErrorInternal("❌ Lỗi chụp ảnh: ${e.message}", e as Throwable)
            false
        }
    }


    // ==================== LOGGING HELPERS ====================

    /**
     * Optimized logging helpers với performance check
     */
    private fun logDebugInternal(message: String) {
        if (DEBUG_MODE && performanceConfig.debugMode) {
            android.util.Log.d(TAG, message)
        }
    }

    private fun logInfoInternal(message: String) {
        android.util.Log.i(TAG, message)
    }

    private fun logWarningInternal(message: String) {
        android.util.Log.w(TAG, message)
    }

    private fun logErrorInternal(message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            android.util.Log.e(TAG, message, throwable)
        } else {
            android.util.Log.e(TAG, message)
        }
    }
    
    /**
     * Performance logging
     */
    private fun logPerformance(message: String, startTime: Long) {
        val duration = System.currentTimeMillis() - startTime
        logDebugInternal("⏱️ $message - Duration: ${duration}ms")
    }
    
    /**
     * Performance monitoring utilities
     */
    fun getPerformanceStats(): PerformanceStats {
        val memoryUsage = getMemoryUsage()
        val cacheStats = CacheStats(
            templateCacheSize = 0, // templateCache.size - OpenCV đã được xóa
            imageCacheSize = imageCache.size,
            lastScreenshotAge = System.currentTimeMillis() - lastScreenshotTime
        )
        
        return PerformanceStats(
            memoryUsage = memoryUsage,
            cacheStats = cacheStats,
            isProcessing = isProcessing,
            config = performanceConfig
        )
    }
    
    /**
     * Reset performance counters
     */
    fun resetPerformanceCounters() {
        // templateCache.clear() // OpenCV đã được xóa
        imageCache.clear()
        lastScreenshotPath = ""
        lastScreenshotTime = 0L
        logInfoInternal("🔄 Đã reset performance counters")
    }


    // ==================== ENUMS ====================

    /**
     * Hướng scroll
     */
    enum class ScrollDirection {
        DOWN,   // Scroll xuống
        UP,     // Scroll lên
        BOTH    // Scroll cả hai hướng
    }

    /**
     * Chiến lược template matching
     */
    enum class TemplateStrategy {
        ADAPTIVE_THRESHOLD,  // Thử nhiều threshold
        MULTI_SCALE,         // Tìm ở nhiều kích thước
        FEATURE_MATCHING,    // Matching theo đặc trưng
        EDGE_DETECTION,      // Matching theo cạnh
        COLOR_MATCHING,      // Matching theo màu sắc
        PYRAMID,             // Pyramid matching
        MORPHOLOGICAL        // Morphological matching
    }

    /**
     * Cấu hình performance - tối ưu hóa
     */
    data class PerformanceConfig(
        val enableCaching: Boolean = true,
        val maxCacheSize: Int = MAX_CACHE_SIZE,
        val parallelProcessing: Boolean = true,
        val maxThreads: Int = 4,
        val memoryOptimization: Boolean = true,
        val debugMode: Boolean = DEBUG_MODE,
        val screenshotCacheTimeMs: Long = SCREENSHOT_CACHE_TIME_MS,
        val memoryWarningThreshold: Double = MEMORY_WARNING_THRESHOLD
    ) {
        companion object {
            fun createDefault() = PerformanceConfig()
            fun createHighPerformance() = PerformanceConfig(
                maxCacheSize = 100,
                maxThreads = 8,
                memoryOptimization = true
            )
            fun createLowMemory() = PerformanceConfig(
                maxCacheSize = 20,
                maxThreads = 2,
                memoryOptimization = true
            )
        }
    }

    /**
     * Tùy chọn preprocessing cho template
     */
    data class PreprocessingOptions(
        val resizeWidth: Int = 0,           // 0 = không resize
        val resizeHeight: Int = 0,          // 0 = không resize
        val convertToGrayscale: Boolean = false,
        val blurRadius: Int = 0,            // 0 = không blur
        val contrast: Float = 1.0f,         // 1.0 = không thay đổi
        val brightness: Int = 0,            // 0 = không thay đổi
        val edgeDetection: Boolean = false,
        val noiseReduction: Boolean = false
    )

    /**
     * Thông tin memory usage - tối ưu hóa
     */
    data class MemoryUsage(
        val totalMemory: Long,
        val usedMemory: Long,
        val freeMemory: Long,
        val maxMemory: Long,
        val cacheSize: Int
    ) {
        fun getUsedMemoryMB(): Double = usedMemory / (1024.0 * 1024.0)
        fun getTotalMemoryMB(): Double = totalMemory / (1024.0 * 1024.0)
        fun getMaxMemoryMB(): Double = maxMemory / (1024.0 * 1024.0)
        fun getUsagePercent(): Double = (usedMemory.toDouble() / maxMemory.toDouble()) * 100
        fun isMemoryWarning(): Boolean = getUsagePercent() > MEMORY_WARNING_THRESHOLD
        
        override fun toString(): String {
            return "MemoryUsage(used=${getUsedMemoryMB()}MB/${getMaxMemoryMB()}MB, cache=$cacheSize, usage=${getUsagePercent().toInt()}%)"
        }
    }
    
    /**
     * Cache statistics
     */
    data class CacheStats(
        val templateCacheSize: Int,
        val imageCacheSize: Int,
        val lastScreenshotAge: Long
    ) {
        fun getTotalCacheSize(): Int = templateCacheSize + imageCacheSize
        fun isScreenshotFresh(maxAgeMs: Long = SCREENSHOT_CACHE_TIME_MS): Boolean = lastScreenshotAge < maxAgeMs
    }
    
    /**
     * Performance statistics
     */
    data class PerformanceStats(
        val memoryUsage: MemoryUsage,
        val cacheStats: CacheStats,
        val isProcessing: Boolean,
        val config: PerformanceConfig
    ) {
        fun isHealthy(): Boolean = !memoryUsage.isMemoryWarning() && !isProcessing
        fun getHealthScore(): Int {
            var score = 100
            if (memoryUsage.isMemoryWarning()) score -= 30
            if (isProcessing) score -= 20
            if (cacheStats.getTotalCacheSize() > config.maxCacheSize) score -= 20
            return maxOf(0, score)
        }
    }
}
