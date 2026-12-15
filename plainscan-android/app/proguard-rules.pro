# ML Kit and AndroidX ship their own consumer rules.

# Navigation 3 saves the back stack by class name and finds each key's serializer by
# reflection (when the app goes to the background, e.g. while the scanner is open).
# Keep the screen keys whole so saving and restoring always works.
-keep class app.plainscan.*Key { *; }
-keep class app.plainscan.*Key$* { *; }
