# Keep kotlinx.serialization serializers & models intact if R8 is enabled later
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.isecure.app.core.model.**$$serializer { *; }
-keepclassmembers class com.isecure.app.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.isecure.app.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
