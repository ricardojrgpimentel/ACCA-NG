# Keep readable stack traces in user reports.
-keepattributes SourceFile,LineNumberTable

# Profiles and schedules are stored as JSON named after these fields: in the
# Room database (Gson) and in exported files (Moshi, by Kotlin reflection).
# Renaming a field would make existing data unreadable.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keep class mattecarra.accapp.models.** { *; }
-keep class kotlin.Metadata { *; }

# Gson reads the generic type from this anonymous subclass.
-keep class * extends com.google.gson.reflect.TypeToken
