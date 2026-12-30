# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.qareeb.mesh.mesh.**$$serializer { *; }
-keepclassmembers class com.qareeb.mesh.mesh.** {
    *** Companion;
}
-keepclasseswithmembers class com.qareeb.mesh.mesh.** {
    kotlinx.serialization.KSerializer serializer(...);
}
