# Keep line numbers so crash reports from release builds are readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Anthropic SDK (Assistant): the SDK ships its own R8 rules for Jackson; these only silence optional classes it never uses here.
-dontwarn com.fasterxml.jackson.**
-dontwarn com.github.victools.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn kotlin.reflect.jvm.internal.**
-dontwarn com.google.auto.value.AutoValue
-dontwarn java.lang.reflect.AnnotatedType
-dontwarn io.opentelemetry.**
