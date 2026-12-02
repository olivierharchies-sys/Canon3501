# Noms intacts : enums mémorisés par nom, fonctions JNI Gutenprint (Java_be_canonhub_*).
-dontobfuscate
# OpenCV : classes appelées depuis le code natif.
-keep class org.opencv.** { *; }
# Pilote Gutenprint : méthodes natives.
-keepclasseswithmembers class be.canonhub.** { native <methods>; }
-dontwarn org.opencv.**
