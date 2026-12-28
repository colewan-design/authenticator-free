# R8 configuration for release builds.
#
# Libraries used here (Room, Hilt, kotlinx.serialization, ML Kit, CameraX, ZXing)
# ship their own consumer rules. Only project-specific rules live in this file.

# Strip any android.util.Log call that might slip into the code base. The app is
# designed to never log secrets, QR payloads, passwords or OTP codes; this is a
# second line of defence for release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static java.lang.String getStackTraceString(java.lang.Throwable);
}

# Keep kotlinx.serialization metadata for the backup payload and navigation routes.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.example.authenticator.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.authenticator.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ZXing references optional desktop classes that do not exist on Android.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
