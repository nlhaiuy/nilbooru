# Shizuku UserService 按类名在 shell 进程里反射实例化，类名与构造器不能混淆
-keep class com.nlhaiuy.nilbooru.InstallUserService { <init>(...); }
-keep class com.nlhaiuy.nilbooru.IInstallService { *; }
-keep class com.nlhaiuy.nilbooru.IInstallService$* { *; }

# JNI 原生方法（Glasmio 玻璃库等）：方法名必须与 .so 对应
-keepclasseswithmembernames class * {
    native <methods>;
}

# kotlinx.serialization 官方 R8 规则：converter 按类型反射找 @Serializable
# 的 generated serializer，类名/Companion/serializer 方法不能被混淆掉
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
}
-keepclasseswithmembers @kotlinx.serialization.Serializable class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class **$$serializer { *; }
