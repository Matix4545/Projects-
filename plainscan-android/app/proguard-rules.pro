# ML Kit and AndroidX ship their own consumer rules.

# Navigation 3 saves the back stack by class name and finds each key's serializer by
# reflection (when the app goes to the background, e.g. while the scanner is open).
# Keep the screen keys whole so saving and restoring always works.
-keep class app.plainscan.LibraryKey { *; }
-keep class app.plainscan.SettingsKey { *; }
-keep class app.plainscan.DocumentKey { *; }
-keep class app.plainscan.DocumentKey$* { *; }
-keep class app.plainscan.PagesKey { *; }
-keep class app.plainscan.PagesKey$* { *; }
-keep class app.plainscan.TextKey { *; }
-keep class app.plainscan.TextKey$* { *; }
