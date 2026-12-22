# Keep kotlinx.serialization serializers used by network DTOs.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lumina.captions.**$$serializer { *; }
-keepclassmembers class com.lumina.captions.** {
    *** Companion;
}
-keepclasseswithmembers class com.lumina.captions.** {
    kotlinx.serialization.KSerializer serializer(...);
}
