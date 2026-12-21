# Keep MediaPipe native and proto classes
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-keepattributes *Annotation*, Signature

# Keep kotlinx.serialization config models if R8 shrinking is enabled
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.example.engine.**$$serializer { *; }
-keepclassmembers class com.example.engine.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.engine.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Strip verbose/debug logs in release builds if shrinking is enabled
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
