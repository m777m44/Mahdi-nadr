# Mode Agent — قواعد ProGuard (التطبيق لا يستخدم Reflection)
-keepattributes *Annotation*
-keep class com.apklive.app.** { *; }
-dontwarn org.json.**
