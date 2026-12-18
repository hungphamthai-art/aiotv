-keepattributes JavascriptInterface,Signature,InnerClasses,EnclosingMethod,*Annotation*
# P2: model enums are written to the user's library files by name; never rename or unbox them.
-keep enum vn.aio.core.model.** { *; }
-keep enum vn.aio.core.provider.** { *; }
