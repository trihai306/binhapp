package com.tencongty.autobottiktok.helper

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

object ElementHelper {

    fun clickNode(node: AccessibilityNodeInfo?): Boolean {
        return try {
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        } catch (_: Exception) { false }
    }

    fun focusNode(node: AccessibilityNodeInfo?): Boolean {
        return try {
            node?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ?: false
        } catch (_: Exception) { false }
    }

    fun setText(node: AccessibilityNodeInfo?, text: String): Boolean {
        return try {
            if (node == null) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) { false }
    }

    fun getCenter(node: AccessibilityNodeInfo?): Pair<Float, Float>? {
        return try {
            if (node == null) return null
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            Pair(r.centerX().toFloat(), r.centerY().toFloat())
        } catch (_: Exception) { null }
    }
}


