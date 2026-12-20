# Shrink, but do not rename. The app shows its own crash report on the phone and sends it
# for diagnosis; with names kept, that stack trace still reads as the real code.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
