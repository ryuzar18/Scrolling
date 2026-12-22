# Native video bridge (1.0.16): the JS interface the page calls to hand
# over the active video's direct URL must survive minification, or the
# bridge silently stops reporting and native playback never engages.
-keepclassmembers class com.ishar.scrolling.BrowserFrame$NativeVideoBridge {
    @android.webkit.JavascriptInterface <methods>;
}
