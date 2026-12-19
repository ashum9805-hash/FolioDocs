# FolioDocs R8 / ProGuard Rules

# Preserve generics, inner classes, annotations, and readable stack traces
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,SourceFile,LineNumberTable

# Keep @Keep classes and members
-keep @androidx.annotation.Keep class * { *; }

# Keep Firestore data models and enums intact for reflection deserialization
-keep class com.example.model.** { *; }
-keepclassmembers class com.example.model.** { *; }

-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# Keep Credential Manager Play Services provider and Google ID token credential classes
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Keep generated BuildConfig fields intact
-keep class com.example.BuildConfig { *; }
