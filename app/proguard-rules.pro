-keepattributes JavascriptInterface,Signature,InnerClasses,EnclosingMethod,*Annotation*
# P2: model enums are written to the user's library files by name; never rename or unbox them.
-keep enum vn.aio.core.model.** { *; }
-keep enum vn.aio.core.provider.** { *; }

# ML Kit (on-device translation): its components are found by class name from the manifest.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_translate.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_label.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_label_bundled.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.firebase.components.** { *; }
-dontwarn com.google.mlkit.**
