package com.tencongty.autobottiktok.manager

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.websocket.WebSocketManager

class TikTokController {
    companion object {
        private const val TAG = "TikTokController"

        fun closeTikTokApp(service: AccessibilityService) {
            try {
                Log.d(TAG, "Closing TikTok app...")
                WebSocketManager.sendLog("Closing TikTok app...")
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                Thread.sleep(1000)
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                Thread.sleep(1500)
                if (forceCloseTikTokWithBack(service)) return
                closeTikTokFromRecentApps(service)
            } catch (e: Exception) {
                Log.e(TAG, "Error closing TikTok app: ${e.message}", e)
                WebSocketManager.sendLog("Error closing TikTok app: ${e.message}")
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        }

        private fun forceCloseTikTokWithBack(service: AccessibilityService): Boolean {
            return try {
                val maxBackAttempts = 8
                var attempts = 0
                while (attempts < maxBackAttempts) {
                    attempts++
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    Thread.sleep(800)
                    if (isTikTokAppClosed(service)) return true
                }
                false
            } catch (e: Exception) {
                false
            }
        }

        private fun isTikTokAppClosed(service: AccessibilityService): Boolean {
            try {
                val currentPackage = service.packageName
                if (currentPackage != null && !currentPackage.contains("tiktok", ignoreCase = true)) {
                    return true
                }
                val rootNode = service.rootInActiveWindow ?: return false
                val allTexts = collectAllTexts(rootNode)
                rootNode.recycle()
                val hasTikTokText = allTexts.any { text ->
                    text.contains("TikTok", ignoreCase = true) ||
                    text.contains("tiktok", ignoreCase = true) ||
                    text.contains("For You", ignoreCase = true) ||
                    text.contains("Following", ignoreCase = true) ||
                    text.contains("LIVE", ignoreCase = true)
                }
                return !hasTikTokText
            } catch (e: Exception) {
                return false
            }
        }

        private fun collectAllTexts(node: AccessibilityNodeInfo): List<String> {
            val texts = mutableListOf<String>()
            fun collectRecursively(currentNode: AccessibilityNodeInfo) {
                try {
                    currentNode.text?.toString()?.let { if (it.isNotBlank() && it.length > 1) texts.add(it) }
                    currentNode.contentDescription?.toString()?.let { if (it.isNotBlank() && it.length > 1) texts.add(it) }
                    for (i in 0 until currentNode.childCount) {
                        val child = currentNode.getChild(i)
                        if (child != null) {
                            collectRecursively(child)
                            child.recycle()
                        }
                    }
                } catch (_: Exception) { }
            }
            collectRecursively(node)
            return texts
        }

        private fun closeTikTokFromRecentApps(service: AccessibilityService) {
            try {
                val rootNode = service.rootInActiveWindow ?: return
                val tikTokNodes = findTikTokNodesInRecentApps(rootNode)
                if (tikTokNodes.isNotEmpty()) {
                    for (node in tikTokNodes) {
                        if (node.isClickable) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            Thread.sleep(500)
                            break
                        }
                    }
                }
                rootNode.recycle()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            } catch (_: Exception) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        }

        private fun findTikTokNodesInRecentApps(rootNode: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
            val tikTokNodes = mutableListOf<AccessibilityNodeInfo>()
            try {
                val tikTokTextNodes = findNodesByText(rootNode, "TikTok")
                for (node in tikTokTextNodes) {
                    val closeNode = findCloseButtonForNode(node)
                    if (closeNode != null) tikTokNodes.add(closeNode)
                }
                tikTokTextNodes.forEach { it.recycle() }
            } catch (_: Exception) { }
            return tikTokNodes
        }

        private fun findNodesByText(rootNode: AccessibilityNodeInfo, searchText: String): List<AccessibilityNodeInfo> {
            val foundNodes = mutableListOf<AccessibilityNodeInfo>()
            fun searchRecursively(node: AccessibilityNodeInfo) {
                try {
                    val nodeText = node.text?.toString() ?: ""
                    if (nodeText.contains(searchText, ignoreCase = true)) foundNodes.add(node)
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i)
                        if (child != null) {
                            searchRecursively(child)
                            child.recycle()
                        }
                    }
                } catch (_: Exception) { }
            }
            searchRecursively(rootNode)
            return foundNodes
        }

        private fun findCloseButtonForNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            try {
                var current = node
                var level = 0
                val maxLevels = 5
                while (current.parent != null && level < maxLevels) {
                    val parent = current.parent
                    for (i in 0 until parent.childCount) {
                        val child = parent.getChild(i)
                        if (child != null) {
                            try {
                                val childText = child.text?.toString() ?: ""
                                val childDesc = child.contentDescription?.toString() ?: ""
                                if (child.isClickable && (
                                        childText.contains("Đóng", true) ||
                                        childText.contains("Close", true) ||
                                        childText.contains("X", true) ||
                                        childDesc.contains("Đóng", true) ||
                                        childDesc.contains("Close", true) ||
                                        childDesc.contains("Remove", true)
                                    )
                                ) {
                                    return child
                                }
                            } finally {
                                child.recycle()
                            }
                        }
                    }
                    current = parent
                    level++
                }
            } catch (_: Exception) { }
            return null
        }
    }
}


