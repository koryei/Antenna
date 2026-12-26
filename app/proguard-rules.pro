# Libraries ship their own consumer rules. Keep line numbers so crash reports stay readable.
-keepattributes SourceFile,LineNumberTable
# Error types are named in the log and the connection check, which are useless as "ab2".
-keepnames class * extends java.lang.Throwable
