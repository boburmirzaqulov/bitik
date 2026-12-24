# The page talks to the app only through methods marked @JavascriptInterface: they are called by name from
# JavaScript, so they must keep their names and must never be removed as "unused".
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
# WebView looks for the annotation itself at run time: without it in the app, the page cannot call the method.
-keepattributes RuntimeVisibleAnnotations

# Bitik is open source, so hiding names protects nothing, and the error journal (Diagnostika) is only useful
# with real class names and line numbers. R8 still removes unused code.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# No inlining, merging or renumbering for now (R8 still simplifies inside methods and widens access): without
# -dontoptimize it renumbers lines and replaces file names, and a
# stack trace in the journal could no longer be read without the mapping file. Revisit when Compose arrives
# (its speed depends on R8's optimisations); the mapping then travels inside every .aab.
-dontoptimize
