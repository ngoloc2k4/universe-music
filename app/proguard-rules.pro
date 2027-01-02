# Rhino: JavaBeans APIs unavailable on Android
-dontwarn java.beans.**
# NewPipeExtractor runs JavaScript (Rhino) on device
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**

-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.lang.invoke.**
-dontwarn org.mozilla.javascript.optimizer.**
