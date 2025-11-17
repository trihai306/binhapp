package com.tencongty.autobottiktok.core

import android.accessibilityservice.AccessibilityService
import android.content.res.Resources
import kotlinx.coroutines.delay

/**
 * BaseShellInteraction - Lớp nền tảng chuyên cho thao tác shell/gesture
 * Kế thừa từ BaseAppInteraction để dùng chung logging, gesture, wait utils.
 * Cung cấp các API shell dùng lại được cho mọi service (tap, swipe, nhập text, phím cứng, scroll).
 */
open class BaseShellInteraction(service: AccessibilityService) : BaseAppInteraction(service) {

    companion object {
        private const val DEBUG_MODE = false
    }

    // ==================== TAP / CLICK ====================

    fun tap(x: Float, y: Float, pressMs: Long = 100L): Boolean {
        return clickAtPositionNonBlocking(x, y, pressMs)
    }

    fun tapCenter(pressMs: Long = 100L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val cx = dm.widthPixels.toFloat() / 2f
        val cy = dm.heightPixels.toFloat() / 2f
        return tap(cx, cy, pressMs)
    }

    fun tapAtPercent(xPercent: Float, yPercent: Float, pressMs: Long = 100L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val x = dm.widthPixels * xPercent
        val y = dm.heightPixels * yPercent
        return tap(x, y, pressMs)
    }

    // ==================== SWIPE / SCROLL ====================

    fun swipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long = 300L): Boolean {
        return performShellSwipe(startX, startY, endX, endY, durationMs)
    }

    fun swipeLeftToRight(durationMs: Long = 300L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val startX = dm.widthPixels * 0.1f
        val endX = dm.widthPixels * 0.9f
        val y = dm.heightPixels * 0.5f
        return swipe(startX, y, endX, y, durationMs)
    }

    fun swipeRightToLeft(durationMs: Long = 300L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val startX = dm.widthPixels * 0.9f
        val endX = dm.widthPixels * 0.1f
        val y = dm.heightPixels * 0.5f
        return swipe(startX, y, endX, y, durationMs)
    }

    fun swipeTopToBottom(durationMs: Long = 300L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val x = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.1f
        val endY = dm.heightPixels * 0.9f
        return swipe(x, startY, x, endY, durationMs)
    }

    fun swipeBottomToTop(durationMs: Long = 300L): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val x = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.9f
        val endY = dm.heightPixels * 0.1f
        return swipe(x, startY, x, endY, durationMs)
    }

    suspend fun scrollDown(times: Int = 1, durationMs: Long = 300L, waitBetweenMs: Long = 500L): Boolean {
        var success = true
        repeat(times) { i ->
            if (i > 0) delay(waitBetweenMs)
            success = success && swipeBottomToTop(durationMs)
        }
        return success
    }

    suspend fun scrollUp(times: Int = 1, durationMs: Long = 300L, waitBetweenMs: Long = 500L): Boolean {
        var success = true
        repeat(times) { i ->
            if (i > 0) delay(waitBetweenMs)
            success = success && swipeTopToBottom(durationMs)
        }
        return success
    }

    // ==================== TEXT INPUT ====================

    suspend fun typeText(inputText: String, hideKeyboardFirst: Boolean = true): Boolean {
        return try {
            if (DEBUG_MODE) logDebug("Shell type: ${inputText.take(3)}…")
            if (hideKeyboardFirst) {
                performShellKeyEvent(4)
                delay(300)
            }
            val ok = performShellInputText(inputText)
            if (ok) {
                logInfo("Nhập text qua shell thành công")
                delay(500)
            } else {
                logError("Shell input thất bại", null)
            }
            ok
        } catch (e: Exception) {
            logError("Lỗi shell input: ${e.message}", e)
            false
        }
    }

    suspend fun typeTextNaturally(inputText: String, minDelay: Long = 50, maxDelay: Long = 150): Boolean {
        return try {
            if (DEBUG_MODE) logDebug("Shell natural type: ${inputText.take(3)}…")
            performShellKeyEvent(4)
            delay(300)
            var okAll = true
            for (c in inputText) {
                val ok = performShellInputText(c.toString())
                okAll = okAll && ok
                delay(kotlin.random.Random.nextLong(minDelay, maxDelay))
            }
            if (okAll) logInfo("Nhập text tự nhiên thành công") else logDebug("Một số ký tự nhập thất bại")
            okAll
        } catch (e: Exception) {
            logError("Lỗi nhập text tự nhiên: ${e.message}", e)
            false
        }
    }

    suspend fun clearText(times: Int = 10): Boolean {
        return try {
            var okAll = true
            repeat(times) {
                okAll = okAll && performShellKeyEvent(67)
                delay(50)
            }
            if (okAll) logInfo("Xóa text thành công") else logDebug("Một số lần xóa thất bại")
            okAll
        } catch (e: Exception) {
            logError("Lỗi xóa text: ${e.message}", e)
            false
        }
    }

    // ==================== HARD KEYS ====================

    fun pressEnter(): Boolean = performShellKeyEvent(66)
    fun pressBack(): Boolean = performShellKeyEvent(4)
    fun pressHome(): Boolean = performShellKeyEvent(3)
    fun pressMenu(): Boolean = performShellKeyEvent(82)
    fun pressRecentApps(): Boolean = performShellKeyEvent(187)
    fun pressPower(): Boolean = performShellKeyEvent(26)
    fun pressVolumeUp(): Boolean = performShellKeyEvent(24)
    fun pressVolumeDown(): Boolean = performShellKeyEvent(25)
}


