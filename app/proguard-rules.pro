# The Mozilla Rust bindings expose callbacks to native code through JNA.
-keep class mozilla.appservices.** { *; }
-keep class com.sun.jna.** { *; }

# GeckoView's runtime switches do not cover Java logging of page and file addresses.
-maximumremovedandroidloglevel 6 class org.mozilla.geckoview.** { <methods>; }
