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

-keep,includedescriptorclasses class kittoku.osc.update.**$$serializer { *; }
-keepclassmembers class kittoku.osc.update.** {
    *** Companion;
}
-keepclasseswithmembers class kittoku.osc.update.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kittoku.osc.update.** { *; }

-keep,includedescriptorclasses class kittoku.osc.wireguard.**$$serializer { *; }
-keepclassmembers class kittoku.osc.wireguard.** {
    *** Companion;
}
-keepclasseswithmembers class kittoku.osc.wireguard.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kittoku.osc.wireguard.** { *; }

# Keep WireGuard / AmneziaWG JNI and backend entry points
-keep class org.amnezia.awg.backend.** { *; }
-keep class org.amnezia.awg.GoBackend { *; }
-keep class org.amnezia.awg.ProxyGoBackend { *; }

# Keep Android entry points
-keep class kittoku.osc.activity.** { *; }
-keep class kittoku.osc.service.** { *; }
