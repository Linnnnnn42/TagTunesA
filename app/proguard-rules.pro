# jaudiotagger references desktop-only APIs (AWT / ImageIO / Swing) that are never touched on Android.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn org.jaudiotagger.**
-keep class org.jaudiotagger.** { *; }
