# Project-specific ProGuard / R8 rules for Nekoyume release builds.
# AndroidX Media3, Hilt, and DataStore ship bundled consumer ProGuard rules;
# only app-specific entry points requiring explicit retention are listed here.

# Google Hilt Dependency Injection
-keep,allowobfuscation,allowshrinking @dagger.hilt.EntryPoint class *
-keep,allowobfuscation,allowshrinking @dagger.hilt.GeneratesRootInput class *
-keepclassmembers class * {
    @javax.inject.Inject *;
}

# AndroidX Media3 Playback Service entry point referenced by AndroidManifest.xml
-keep public class com.bl4ckswordsman.nekoyume.core.audio.service.NekoyumePlaybackService {
    public <init>();
}