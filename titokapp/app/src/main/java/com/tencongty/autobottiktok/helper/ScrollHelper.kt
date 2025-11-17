package com.tencongty.autobottiktok.helper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Path
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object ScrollHelper {

    private const val TAG = "ScrollHelper"

    fun performDispatchGestureSwipe(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ): Boolean {
        return try {
            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(
                GestureDescription.StrokeDescription(path, 0, durationMs)
            )

            var gestureSuccess = false
            val latch = CountDownLatch(1)

            val dispatched = service.dispatchGesture(
                gestureBuilder.build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) {
                        gestureSuccess = true
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription) {
                        gestureSuccess = false
                        latch.countDown()
                    }
                },
                null
            )

            if (!dispatched) {
                Log.w(TAG, "dispatchGesture returned false")
                return false
            }

            val awaited = latch.await(durationMs + 1000, TimeUnit.MILLISECONDS)
            awaited && gestureSuccess
        } catch (e: Exception) {
            Log.e(TAG, "performDispatchGestureSwipe error: ${e.message}", e)
            false
        }
    }

    fun scrollDownByGesture(
        service: AccessibilityService,
        durationMs: Long = 500L
    ): Boolean {
        return try {
            val displayMetrics = android.content.res.Resources.getSystem().displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val startX = screenWidth / 2f
            val startY = screenHeight * 0.3f
            val endX = screenWidth / 2f
            val endY = screenHeight * 0.8f

            performDispatchGestureSwipe(service, startX, startY, endX, endY, durationMs)
        } catch (e: Exception) {
            Log.e(TAG, "scrollDownByGesture error: ${e.message}", e)
            false
        }
    }

    fun scrollUpByGesture(
        service: AccessibilityService,
        durationMs: Long = 500L
    ): Boolean {
        return try {
            val displayMetrics = android.content.res.Resources.getSystem().displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val startX = screenWidth / 2f
            val startY = screenHeight * 0.8f
            val endX = screenWidth / 2f
            val endY = screenHeight * 0.3f

            performDispatchGestureSwipe(service, startX, startY, endX, endY, durationMs)
        } catch (e: Exception) {
            Log.e(TAG, "scrollUpByGesture error: ${e.message}", e)
            false
        }
    }

    fun scrollDownFast(
        service: AccessibilityService,
        times: Int = 3,
        durationMs: Long = 300L,
        waitBetweenMs: Long = 500L
    ): Boolean {
        var success = false
        repeat(times) {
            val ok = scrollDownByGesture(service, durationMs)
            if (ok) success = true
            try { Thread.sleep(waitBetweenMs) } catch (_: InterruptedException) {}
        }
        return success
    }

    fun scrollUpFast(
        service: AccessibilityService,
        times: Int = 3,
        durationMs: Long = 300L,
        waitBetweenMs: Long = 500L
    ): Boolean {
        var success = false
        repeat(times) {
            val ok = scrollUpByGesture(service, durationMs)
            if (ok) success = true
            try { Thread.sleep(waitBetweenMs) } catch (_: InterruptedException) {}
        }
        return success
    }

    // suspend variants (không block thread)
    suspend fun scrollDownFastSuspend(
        service: AccessibilityService,
        times: Int = 3,
        durationMs: Long = 300L,
        waitBetweenMs: Long = 500L
    ): Boolean {
        var success = false
        repeat(times) {
            val ok = scrollDownByGesture(service, durationMs)
            if (ok) success = true
            kotlinx.coroutines.delay(waitBetweenMs)
        }
        return success
    }

    suspend fun scrollUpFastSuspend(
        service: AccessibilityService,
        times: Int = 3,
        durationMs: Long = 300L,
        waitBetweenMs: Long = 500L
    ): Boolean {
        var success = false
        repeat(times) {
            val ok = scrollUpByGesture(service, durationMs)
            if (ok) success = true
            kotlinx.coroutines.delay(waitBetweenMs)
        }
        return success
    }

    fun accessibilityScrollForward(node: AccessibilityNodeInfo?): Boolean {
        return try {
            node?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
        } catch (e: Exception) {
            Log.e(TAG, "accessibilityScrollForward error: ${e.message}", e)
            false
        }
    }

    fun accessibilityScrollBackward(node: AccessibilityNodeInfo?): Boolean {
        return try {
            node?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) ?: false
        } catch (e: Exception) {
            Log.e(TAG, "accessibilityScrollBackward error: ${e.message}", e)
            false
        }
    }
}


