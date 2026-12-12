-keepattributes SourceFile,LineNumberTable
-keep class com.lyricaod.data.remote.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
