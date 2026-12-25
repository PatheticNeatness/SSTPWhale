# Keep kotlinx.serialization models and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class kittoku.osc.preference.Profile$$serializer { *; }
-keepclassmembers class kittoku.osc.preference.Profile {
    *** Companion;
}
-keepclasseswithmembers class kittoku.osc.preference.Profile {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kittoku.osc.preference.Profile { *; }

# Keep Android entry points
-keep class kittoku.osc.activity.** { *; }
-keep class kittoku.osc.service.** { *; }
