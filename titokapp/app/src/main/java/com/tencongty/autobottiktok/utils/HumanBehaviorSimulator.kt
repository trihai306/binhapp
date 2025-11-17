package com.tencongty.autobottiktok.utils

import android.graphics.Path
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * HumanBehaviorSimulator - Mô phỏng hành vi người dùng thật để tránh bị TikTok phát hiện bot
 * 
 * Features:
 * - Gaussian distribution timing thay vì uniform random
 * - Natural gesture paths với jitter/noise
 * - Human error simulation
 * - Fatigue simulation
 * - Session profiles với behavior variation
 */
class HumanBehaviorSimulator {
    
    companion object {
        private const val TAG = "HumanBehaviorSimulator"
        
        // Probability constants
        private const val HUMAN_ERROR_SKIP_PROBABILITY = 0.05f // 5% chance to skip action
        private const val THINKING_PAUSE_PROBABILITY = 0.25f // 25% chance to pause and "think"
        private const val HESITATION_PROBABILITY = 0.15f // 15% chance to hesitate before action
        
        // Timing constants
        private const val MIN_THINKING_TIME_MS = 100L
        private const val MAX_THINKING_TIME_MS = 500L
        private const val MIN_HESITATION_TIME_MS = 200L
        private const val MAX_HESITATION_TIME_MS = 700L
        
        // Gesture constants
        private const val JITTER_RANGE = 4f // ±2 pixels jitter
        private const val MIN_GESTURE_POINTS = 5
        private const val MAX_GESTURE_POINTS = 10
    }
    
    // Session state
    private var fatigueLevel = 0.0
    private var actionCount = 0
    private val sessionStartTime = System.currentTimeMillis()
    
    // User profile (randomized per session)
    private val userProfile = UserProfile()
    
    /**
     * User profile with randomized characteristics
     */
    data class UserProfile(
        val speedMultiplier: Double = Random.nextDouble(0.7, 1.4), // Some users faster/slower
        val baseReactionTime: Long = Random.nextLong(200, 800), // Reaction time in ms
        val preferQuickActions: Boolean = Random.nextBoolean(),
        val fatigueRate: Double = Random.nextDouble(0.01, 0.05),
        val errorProneness: Float = Random.nextFloat() * 0.1f // 0-10% extra error chance
    )
    
    /**
     * Lấy delay với phân phối Gaussian thay vì uniform distribution
     * Tạo timing tự nhiên hơn, giống người thật
     */
    fun getHumanDelay(baseMs: Long, variance: Double = 0.3): Long {
        // Box-Muller transform để tạo Gaussian distribution
        val u1 = Random.nextDouble()
        val u2 = Random.nextDouble()
        val gaussian = sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2.0 * Math.PI * u2)
        
        // Apply variance and clamp to reasonable range
        val multiplier = (gaussian * variance + 1.0).coerceIn(0.5, 2.5)
        val delayWithProfile = (baseMs * multiplier * userProfile.speedMultiplier).toLong()
        
        // Add fatigue effect
        val fatigueMultiplier = 1.0 + (fatigueLevel * 0.5).coerceAtMost(0.4)
        
        return (delayWithProfile * fatigueMultiplier).toLong().coerceAtLeast(50)
    }
    
    /**
     * Tạo khoảng dừng nhỏ ngẫu nhiên như khi người ta "suy nghĩ"
     */
    suspend fun thinkingPause() {
        if (Random.nextFloat() < THINKING_PAUSE_PROBABILITY) {
            val thinkTime = Random.nextLong(MIN_THINKING_TIME_MS, MAX_THINKING_TIME_MS)
            kotlinx.coroutines.delay(thinkTime)
        }
    }
    
    /**
     * Tạo khoảng dừng do "do dự" trước khi thực hiện action
     */
    suspend fun hesitationPause() {
        if (Random.nextFloat() < HESITATION_PROBABILITY) {
            val hesitateTime = Random.nextLong(MIN_HESITATION_TIME_MS, MAX_HESITATION_TIME_MS)
            kotlinx.coroutines.delay(hesitateTime)
        }
    }
    
    /**
     * Kiểm tra xem có nên bỏ qua action này không (human error simulation)
     * Return true = skip action
     */
    fun shouldSkipActionDueToHumanError(): Boolean {
        val totalErrorRate = HUMAN_ERROR_SKIP_PROBABILITY + userProfile.errorProneness
        return Random.nextFloat() < totalErrorRate
    }
    
    /**
     * Kiểm tra xem có nên thực hiện action dựa trên probability + human behavior
     */
    fun shouldPerformAction(enabled: Boolean, probability: Float): Boolean {
        if (!enabled) return false
        
        // Occasionally skip even when should perform (human error)
        if (shouldSkipActionDueToHumanError()) return false
        
        return Random.nextFloat() < probability
    }
    
    /**
     * Tạo gesture path tự nhiên với noise/jitter giống tay người
     */
    fun createNaturalGesturePath(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Path {
        val path = Path()
        
        // Add starting jitter
        val (startXJitter, startYJitter) = addJitter(startX, startY)
        path.moveTo(startXJitter, startYJitter)
        
        // Number of intermediate points (more = smoother but more natural variation)
        val numPoints = Random.nextInt(MIN_GESTURE_POINTS, MAX_GESTURE_POINTS + 1)
        
        // Create points along the path with noise
        for (i in 1 until numPoints) {
            val t = i.toFloat() / numPoints
            
            // Bezier curve calculation for smooth path
            val baseX = startX + (endX - startX) * t
            val baseY = startY + (endY - startY) * t
            
            // Add perpendicular noise for natural hand shake
            val noise = (Random.nextFloat() * 2 - 1) * JITTER_RANGE
            val angle = kotlin.math.atan2((endY - startY).toDouble(), (endX - startX).toDouble())
            val perpAngle = angle + Math.PI / 2
            
            val x = baseX + (noise * kotlin.math.cos(perpAngle)).toFloat()
            val y = baseY + (noise * kotlin.math.sin(perpAngle)).toFloat()
            
            path.lineTo(x, y)
        }
        
        // Add ending jitter
        val (endXJitter, endYJitter) = addJitter(endX, endY)
        path.lineTo(endXJitter, endYJitter)
        
        return path
    }
    
    /**
     * Thêm jitter (rung tay) vào tọa độ
     */
    private fun addJitter(x: Float, y: Float): Pair<Float, Float> {
        val jitterX = (Random.nextFloat() * 2 - 1) * (JITTER_RANGE / 2)
        val jitterY = (Random.nextFloat() * 2 - 1) * (JITTER_RANGE / 2)
        return Pair(x + jitterX, y + jitterY)
    }
    
    /**
     * Tính gesture duration dựa trên khoảng cách và tốc độ người dùng
     */
    fun getGestureDuration(distance: Float): Long {
        // Base speed: pixels per millisecond
        val baseSpeed = 0.5f
        
        // Add speed variation
        val speedVariation = Random.nextFloat() * 0.4f + 0.8f // 0.8-1.2x
        
        // Apply user profile
        val effectiveSpeed = baseSpeed * speedVariation * userProfile.speedMultiplier.toFloat()
        
        // Calculate duration
        val duration = (distance / effectiveSpeed).toLong()
        
        // Clamp to reasonable range
        return duration.coerceIn(300, 2000)
    }
    
    /**
     * Tính khoảng cách giữa 2 điểm
     */
    fun calculateDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        return sqrt(dx * dx + dy * dy)
    }
    
    /**
     * Lấy thời gian xem video có variation tự nhiên
     * Một số video thú vị hơn → xem lâu hơn
     */
    fun getRealisticWatchTime(minSeconds: Int, maxSeconds: Int): Long {
        val interestLevel = Random.nextFloat()
        val baseTime = Random.nextInt(minSeconds, maxSeconds + 1) * 1000L
        
        return when {
            interestLevel > 0.9 -> { // Really interesting (10% chance)
                (baseTime * Random.nextDouble(1.5, 2.5)).toLong()
            }
            interestLevel < 0.15 -> { // Boring, skip fast (15% chance)
                (baseTime * Random.nextDouble(0.3, 0.6)).toLong()
            }
            else -> { // Normal
                (baseTime * Random.nextDouble(0.8, 1.3)).toLong()
            }
        }
    }
    
    /**
     * Kiểm tra xem có nên nghỉ giải lao không (sau một số video nhất định)
     */
    suspend fun checkAndTakeBreak() {
        actionCount++
        
        // Increase fatigue
        fatigueLevel += userProfile.fatigueRate
        
        // Every 15-25 actions, consider taking a break
        if (actionCount % Random.nextInt(15, 26) == 0) {
            if (Random.nextFloat() < 0.6f) { // 60% chance to actually take break
                val breakDuration = getBreakDuration()
                kotlinx.coroutines.delay(breakDuration)
                
                // Reduce fatigue after break
                fatigueLevel *= 0.5
            }
        }
    }
    
    /**
     * Lấy thời gian nghỉ break
     */
    private fun getBreakDuration(): Long {
        val sessionDuration = System.currentTimeMillis() - sessionStartTime
        val hoursPassed = sessionDuration / 3600000.0
        
        // Longer sessions = longer breaks
        val baseBreak = 3000L // 3 seconds
        val breakMultiplier = 1.0 + (hoursPassed * 0.5).coerceAtMost(2.0)
        
        return (baseBreak * breakMultiplier * Random.nextDouble(0.8, 1.5)).toLong()
    }
    
    /**
     * Tạo smooth scroll path với Bezier curve
     */
    fun createSmoothScrollPath(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Path {
        val path = Path()
        path.moveTo(startX, startY)
        
        // Create control points for quadratic Bezier curve
        val midY = (startY + endY) / 2
        
        // Add some horizontal variation for natural scroll
        val controlX = startX + (Random.nextFloat() * 40 - 20) // ±20px horizontal drift
        
        // Add vertical variation
        val controlY = midY + (Random.nextFloat() * 30 - 15) // ±15px vertical variation
        
        // Create Bezier curve
        path.quadTo(controlX, controlY, endX, endY)
        
        return path
    }
    
    /**
     * Lấy scroll duration với variation
     */
    fun getScrollDuration(): Long {
        return getHumanDelay(800, 0.4) // Base 800ms with higher variance
    }
    
    /**
     * Lấy thông tin session để logging/debugging
     */
    fun getSessionInfo(): String {
        val sessionDuration = (System.currentTimeMillis() - sessionStartTime) / 1000
        return "Session: ${actionCount} actions, ${sessionDuration}s, fatigue: ${String.format("%.2f", fatigueLevel)}, speed: ${String.format("%.2f", userProfile.speedMultiplier)}x"
    }
    
    /**
     * Reset fatigue (ví dụ sau khi đóng và mở lại app)
     */
    fun resetFatigue() {
        fatigueLevel = 0.0
    }
    
    /**
     * Lấy reaction time của user (thời gian phản ứng khi thấy nội dung)
     */
    fun getReactionTime(): Long {
        return getHumanDelay(userProfile.baseReactionTime, 0.4)
    }
}

