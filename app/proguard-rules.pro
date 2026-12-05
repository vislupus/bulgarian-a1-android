# R8 rules for the release build (proguard-android-optimize.txt is applied as well).

# Lesson pages call these methods by name through the WebView JavaScript bridge (lesson.js).
# WebView only exposes methods that carry the @JavascriptInterface annotation at runtime.
-keepclassmembers class com.vislupus.bulgariana1.ui.lesson.LessonBridge {
    @android.webkit.JavascriptInterface public <methods>;
}
-keepattributes RuntimeVisibleAnnotations
