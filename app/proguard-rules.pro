# Room generated classes are referenced reflectively through the generated _Impl classes.
-keep class com.moneytracker.data.local.** { *; }

# kotlinx.serialization keeps its generated serializers via companion objects.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.moneytracker.data.backup.** {
    *** Companion;
}
-keepclasseswithmembers class com.moneytracker.data.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}
