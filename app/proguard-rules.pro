# Keep Boox reflection targets if Onyx SDK is bundled
-keep class com.onyx.android.sdk.** { *; }

# Keep Jakarta/JavaMail providers
-keep class javax.mail.** { *; }
-keep class com.sun.mail.** { *; }
-keep class javax.activation.** { *; }
