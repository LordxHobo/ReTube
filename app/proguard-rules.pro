# Keep class names readable in crash reports; R8 still optimises the code.
-dontobfuscate
# Some libraries reference optional classes that don't exist on Android.
-ignorewarnings
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# NewPipeExtractor and its JavaScript engine use reflection.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-keep class com.grack.nanojson.** { *; }
-keep class org.jsoup.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }

# V8 and Cronet are called from native code.
-keep class com.eclipsesource.v8.** { *; }
-keep class org.chromium.net.** { *; }
-keep class com.google.net.cronet.** { *; }
