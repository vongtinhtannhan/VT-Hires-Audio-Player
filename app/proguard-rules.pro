# Media3 services and Room databases are referenced through Android framework metadata.
-keep class hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackService { *; }
-keep class * extends androidx.room.RoomDatabase
-keepattributes *Annotation*

# Retrofit/Gson Navidrome response models.
-keep class hires.vppdangngoan.vthiresaudio.source.navidrome.** { *; }

# jcifs asks BouncyCastleProvider for MD4 (NTLM) and AES primitives; the provider
# loads each algorithm's Mappings class by name, which R8 cannot see.
-keep class org.bouncycastle.jcajce.provider.digest.** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.** { *; }

# jcifs uses an optional SLF4J backend and works with its no-op fallback.
-dontwarn org.slf4j.impl.StaticLoggerBinder
