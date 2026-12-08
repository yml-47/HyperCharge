# ProGuard rules for HyperCharge
# YukiHookAPI 使用 compileOnly，不需要混淆规则
# MPAndroidChart
-keep class com.github.mikephil.charting.** { *; }
# Gson
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.hypercharge.** { *; }