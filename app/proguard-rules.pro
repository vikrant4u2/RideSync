# RideSync R8 optimization & keep rules

# Retain source file and line numbers for production crash stack trace deobfuscation
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod

# Keep Android entry point classes declared in AndroidManifest.xml (beyond aapt_rules defense-in-depth)
-keep class com.thinkingparts.ridesync.RideSyncApp { <init>(); }
-keep class com.thinkingparts.ridesync.ui.MainActivity { <init>(); }
-keep class com.thinkingparts.ridesync.ui.AccessibilityGuideActivity { <init>(); }
-keep class com.thinkingparts.ridesync.feedback.OpenSourceLicensesActivity { <init>(); }
-keep class com.thinkingparts.ridesync.privacy.DataDisclosuresActivity { <init>(); }
-keep class com.thinkingparts.ridesync.onboarding.OnboardingActivity { <init>(); }
-keep class com.thinkingparts.ridesync.accessibility.RideAccessibilityService {
    <init>();
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent);
    public void onInterrupt();
}

# Custom XML view inflated via layout binding
-keep class com.thinkingparts.ridesync.ui.SpotlightTourOverlay {
    public <init>(android.content.Context, android.util.AttributeSet);
}

# Strip verbose debug/info/verbose logging in release builds while retaining Log.w/Log.e diagnostics
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Google Play Review KTX compile-time nullness annotation missing at runtime
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
