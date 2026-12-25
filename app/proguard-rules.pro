# Shrink, but do not rename. The app shows its own crash report on the phone and sends it
# for diagnosis; with names kept, that stack trace still reads as the real code.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
# Optional image codec pdfbox can use; statements are read for their text only.
-dontwarn com.gemalto.jp2.**
# The PDF reader looks some of its classes up by name, so keep it whole.
-keep class com.tom_roush.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
# Sign in with Google finds its Play Services provider by name.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
