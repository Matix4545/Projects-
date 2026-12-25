# ML Kit and AndroidX ship their own consumer rules, but one of them falls short:

# ML Kit (the scanner and text recognition) finds its parts through the class names listed in
# the manifest and creates each one by reflection. Firebase's rule keeps those classes but not
# their constructors, which R8's full mode then removes, and the scanner fails with a
# NullPointerException in release builds only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# The app has no crash reporting (it has no internet access), so the only clue to a problem is
# the error a user sees or sends. Keep class names readable so those errors make sense.
-dontobfuscate

# Navigation 3 saves the back stack by class name and finds each key's serializer by
# reflection (when the app goes to the background, e.g. while the scanner is open).
# Keep the screen keys whole so saving and restoring always works.
-keep class app.plainscan.*Key { *; }
-keep class app.plainscan.*Key$* { *; }
