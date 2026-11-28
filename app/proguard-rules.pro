# Keep kotlinx.serialization serializers for models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.miuix.downloader.model.**$$serializer { *; }
-keepclassmembers class com.miuix.downloader.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.miuix.downloader.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
