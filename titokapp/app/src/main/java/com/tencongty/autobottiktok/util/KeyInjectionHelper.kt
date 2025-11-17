package com.tencongty.autobottiktok.util

import android.accessibilityservice.AccessibilityService
import android.app.Instrumentation
import android.content.Context
import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.util.Log
import java.lang.reflect.Method

/**
 * Helper class để inject key events sử dụng system APIs
 */
class KeyInjectionHelper(private val context: Context) {
    
    companion object {
        private const val TAG = "KeyInjectionHelper"
    }
    
    /**
     * Gửi Enter key sử dụng nhiều phương pháp
     */
    fun sendEnterKey(): Boolean {
        return sendEnterViaReflection() || 
               sendEnterViaInstrumentation() ||
               sendEnterViaInputManager()
    }
    
    /**
     * Phương pháp 1: Sử dụng reflection để inject key event
     */
    private fun sendEnterViaReflection(): Boolean {
        return try {
            Log.d(TAG, "🔄 Thử inject Enter key via reflection")
            
            val inputManagerClass = Class.forName("android.hardware.input.InputManager")
            val instanceMethod = inputManagerClass.getDeclaredMethod("getInstance")
            val inputManager = instanceMethod.invoke(null)
            
            val injectMethod = inputManagerClass.getDeclaredMethod(
                "injectInputEvent", 
                android.view.InputEvent::class.java, 
                Int::class.javaPrimitiveType
            )
            injectMethod.isAccessible = true
            
            val downEvent = KeyEvent(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_ENTER,
                0
            )
            
            val upEvent = KeyEvent(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_ENTER,
                0
            )
            
            val INJECT_INPUT_EVENT_MODE_ASYNC = 0
            
            val downResult = injectMethod.invoke(inputManager, downEvent, INJECT_INPUT_EVENT_MODE_ASYNC) as Boolean
            Thread.sleep(50)
            val upResult = injectMethod.invoke(inputManager, upEvent, INJECT_INPUT_EVENT_MODE_ASYNC) as Boolean
            
            val success = downResult && upResult
            if (success) {
                Log.d(TAG, "✅ Reflection key injection thành công")
            }
            success
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Reflection key injection thất bại: ${e.message}")
            false
        }
    }
    
    /**
     * Phương pháp 2: Sử dụng Instrumentation
     */
    private fun sendEnterViaInstrumentation(): Boolean {
        return try {
            Log.d(TAG, "🔄 Thử inject Enter key via Instrumentation")
            
            val instrumentation = Instrumentation()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
            
            Log.d(TAG, "✅ Instrumentation key injection thành công")
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Instrumentation key injection thất bại: ${e.message}")
            false
        }
    }
    
    /**
     * Phương pháp 3: Sử dụng InputManager trực tiếp
     */
    private fun sendEnterViaInputManager(): Boolean {
        return try {
            Log.d(TAG, "🔄 Thử inject Enter key via InputManager")
            
            val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            
            val downEvent = KeyEvent(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(), 
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_ENTER,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                KeyEvent.FLAG_FROM_SYSTEM,
                InputDevice.SOURCE_KEYBOARD
            )
            
            val upEvent = KeyEvent(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                KeyEvent.ACTION_UP, 
                KeyEvent.KEYCODE_ENTER,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                KeyEvent.FLAG_FROM_SYSTEM,
                InputDevice.SOURCE_KEYBOARD
            )
            
            // Sử dụng reflection để gọi injectInputEvent
            val injectMethod = InputManager::class.java.getDeclaredMethod(
                "injectInputEvent",
                android.view.InputEvent::class.java,
                Int::class.javaPrimitiveType
            )
            injectMethod.isAccessible = true
            
            val success1 = injectMethod.invoke(inputManager, downEvent, 0) as Boolean
            Thread.sleep(50)
            val success2 = injectMethod.invoke(inputManager, upEvent, 0) as Boolean
            
            val success = success1 && success2
            if (success) {
                Log.d(TAG, "✅ InputManager key injection thành công")
            }
            success
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ InputManager key injection thất bại: ${e.message}")
            false
        }
    }
    
    /**
     * Gửi text sử dụng key events
     */
    fun sendText(text: String): Boolean {
        return try {
            Log.d(TAG, "🔄 Gửi text: '$text'")
            
            for (char in text) {
                val keyCode = getKeyCodeForChar(char)
                if (keyCode != KeyEvent.KEYCODE_UNKNOWN) {
                    sendKeyCode(keyCode)
                    Thread.sleep(50)
                }
            }
            
            Log.d(TAG, "✅ Gửi text thành công")
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Gửi text thất bại: ${e.message}")
            false
        }
    }
    
    /**
     * Gửi một key code cụ thể
     */
    private fun sendKeyCode(keyCode: Int): Boolean {
        return try {
            val instrumentation = Instrumentation()
            instrumentation.sendKeyDownUpSync(keyCode)
            true
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * Chuyển đổi character thành key code
     */
    private fun getKeyCodeForChar(char: Char): Int {
        return when (char.lowercaseChar()) {
            'a' -> KeyEvent.KEYCODE_A
            'b' -> KeyEvent.KEYCODE_B
            'c' -> KeyEvent.KEYCODE_C
            'd' -> KeyEvent.KEYCODE_D
            'e' -> KeyEvent.KEYCODE_E
            'f' -> KeyEvent.KEYCODE_F
            'g' -> KeyEvent.KEYCODE_G
            'h' -> KeyEvent.KEYCODE_H
            'i' -> KeyEvent.KEYCODE_I
            'j' -> KeyEvent.KEYCODE_J
            'k' -> KeyEvent.KEYCODE_K
            'l' -> KeyEvent.KEYCODE_L
            'm' -> KeyEvent.KEYCODE_M
            'n' -> KeyEvent.KEYCODE_N
            'o' -> KeyEvent.KEYCODE_O
            'p' -> KeyEvent.KEYCODE_P
            'q' -> KeyEvent.KEYCODE_Q
            'r' -> KeyEvent.KEYCODE_R
            's' -> KeyEvent.KEYCODE_S
            't' -> KeyEvent.KEYCODE_T
            'u' -> KeyEvent.KEYCODE_U
            'v' -> KeyEvent.KEYCODE_V
            'w' -> KeyEvent.KEYCODE_W
            'x' -> KeyEvent.KEYCODE_X
            'y' -> KeyEvent.KEYCODE_Y
            'z' -> KeyEvent.KEYCODE_Z
            ' ' -> KeyEvent.KEYCODE_SPACE
            '0' -> KeyEvent.KEYCODE_0
            '1' -> KeyEvent.KEYCODE_1
            '2' -> KeyEvent.KEYCODE_2
            '3' -> KeyEvent.KEYCODE_3
            '4' -> KeyEvent.KEYCODE_4
            '5' -> KeyEvent.KEYCODE_5
            '6' -> KeyEvent.KEYCODE_6
            '7' -> KeyEvent.KEYCODE_7
            '8' -> KeyEvent.KEYCODE_8
            '9' -> KeyEvent.KEYCODE_9
            else -> KeyEvent.KEYCODE_UNKNOWN
        }
    }
} 