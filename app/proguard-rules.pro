# Keep JmDNS intact: it loads discovery classes through internal factories and
# uses SLF4J through the service loader.
-keep class javax.jmdns.** { *; }
-keep class org.slf4j.** { *; }
-dontwarn org.slf4j.**
