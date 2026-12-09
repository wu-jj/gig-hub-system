# Retrofit + kotlinx.serialization 依赖保留其运行时注解与泛型签名。
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault

-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**

# @Serializable 生成的 serializer 由编译器引用，不做裁剪。
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.scxd.gig.app.data.model.**$$serializer { *; }
-keepclassmembers class com.scxd.gig.app.data.model.** { *** Companion; }
-keepclasseswithmembers class com.scxd.gig.app.data.model.** { kotlinx.serialization.KSerializer serializer(...); }

# Room 实体与 DAO 由 KSP 生成实现。
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
