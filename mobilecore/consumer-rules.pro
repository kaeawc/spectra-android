# UniFFI's generated bindings reach the native library through JNA, which looks classes, fields
# and methods up by name.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.spectra_mobile_core.** { *; }
-dontwarn java.awt.**
