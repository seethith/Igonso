# Igonso R8 / ProGuard keep rules (v0.4.1)

# Keep Kotlin metadata, stack trace line numbers & Gson serialization models across :eh-core and :app
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses, SourceFile, LineNumberTable

-keep class com.igonso.eh.model.** { *; }
-keep class com.igonso.eh.protocol.*Exception { *; }
-keep class com.igonso.app.data.ReadHistoryEntry { *; }
-keep class com.igonso.app.data.PageBookmark { *; }
-keep class com.igonso.app.data.QuickSearchBookmark { *; }
-keep class com.igonso.app.data.BrowseSnapshotCache { *; }
-keep class com.igonso.app.data.IgonsoUiPrefs { *; }
-keep class com.igonso.app.data.DownloadGalleryTask { *; }
-keep class com.igonso.app.data.DownloadStatus { *; }
-keep class com.igonso.app.data.WebDavConfig** { *; }
-keep class com.igonso.app.data.WebDavSyncSnapshot** { *; }
-keep class com.igonso.app.data.store.** { *; }
-keep class com.igonso.app.SavedRouteDto** { *; }

# Gson TypeToken & reflection helpers
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Jsoup
-dontwarn org.jsoup.**
-keeppackagenames org.jsoup.nodes

# Keep Activity / Application / ViewModel entry points
-keep class com.igonso.app.IgonsoApplication { *; }
-keep class com.igonso.app.MainActivity { *; }
-keep class com.igonso.app.IgonsoAppViewModel { *; }
