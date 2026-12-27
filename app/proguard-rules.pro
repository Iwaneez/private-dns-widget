# Shrink only: the point of R8 here is to drop the unused 95% of BouncyCastle.
-dontobfuscate

-keep class io.github.iwaneez.privatedns.** { *; }

# ADB client and its SPAKE2 implementation are reached through JNI and reflection.
-keep class io.github.muntashirakon.** { *; }

# Conscrypt is loaded by class name and calls back into Java from native code.
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**

-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
