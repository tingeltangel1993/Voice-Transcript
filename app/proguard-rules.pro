# sherpa-onnx: the native library reads Kotlin config objects field by field via JNI.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
# commons-compress optional dependencies (not used: xz, zstd, brotli, lzma, osgi)
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
-dontwarn org.apache.commons.compress.harmony.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
