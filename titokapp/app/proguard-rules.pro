# Keep suspend functions in TikTokBaseService
-keepclassmembers class com.tencongty.autobottiktok.service.TikTokBaseService {
    suspend fun *(...);
}

# Keep coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Keep Kotlin metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}

# Keep AccessibilityNodeInfo related
-keepclassmembers class android.view.accessibility.AccessibilityNodeInfo {
    <methods>;
}

