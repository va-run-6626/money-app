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

# Sign-in through Credential Manager finds its Play services provider by class name.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}

# The receipt reader's fixture snapshot is serialised with kotlinx.serialization too.
-keepclassmembers class com.moneytracker.domain.receipt.** {
    *** Companion;
}
-keepclasseswithmembers class com.moneytracker.domain.receipt.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Workers, receivers and the watcher service are created by the system from the manifest or by
# WorkManager from their class names; the libraries' own rules cover this, kept here to be sure.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
