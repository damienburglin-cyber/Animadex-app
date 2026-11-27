#!/bin/sh
# Compiles the whole app's Java (MainActivity included) against Android 14's classes, without the Android SDK:
# Robolectric's android-all jar (Maven Central) and the androidx AARs (Google's Maven). A compile check only: no
# resources are built (R and BuildConfig are stubs), nothing runs. Needs a JDK 17 or newer: JDK=/path/to/jdk tools/android-check.sh
# Downloads (about 140 MB, once) go to .tools/, ignored by git, each checked against its published SHA-1.
set -e
cd "$(dirname "$0")/.."
JDK="${JDK:-$JAVA_HOME}"
T=.tools/android
mkdir -p "$T"
fetch() {
    f="$T/$(basename "$1")"
    if [ ! -f "$f" ]; then
        curl -fsSL -o "$f.part" "$1"
        want=$(curl -fsSL "$1.sha1" | cut -c1-40)
        got=$(shasum -a 1 "$f.part" | cut -c1-40)
        [ "$want" = "$got" ] || { rm -f "$f.part"; echo "SHA-1 mismatch for $1" >&2; exit 1; }
        mv "$f.part" "$f"
    fi
}
fetch https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar
fetch https://dl.google.com/dl/android/maven2/androidx/webkit/webkit/1.11.0/webkit-1.11.0.aar
fetch https://dl.google.com/dl/android/maven2/androidx/core/core/1.13.1/core-1.13.1.aar
for a in webkit-1.11.0 core-1.13.1; do
    [ -f "$T/$a.jar" ] || { unzip -p "$T/$a.aar" classes.jar > "$T/$a.jar"; }
done
rm -rf "$T/out" "$T/stub"
mkdir -p "$T/out" "$T/stub/fr/animadex/app"
cat > "$T/stub/fr/animadex/app/R.java" <<'R'
package fr.animadex.app;
public final class R { public static final class color { public static final int aube_bg = 0; } }
R
cat > "$T/stub/fr/animadex/app/BuildConfig.java" <<'B'
package fr.animadex.app;
public final class BuildConfig { public static final String ARTIFACT_URL = ""; public static final boolean UPDATES = true; }
B
"$JDK/bin/javac" -encoding UTF-8 -source 17 -target 17 -Xlint:-options -d "$T/out" \
    -cp "$T/android-all-14-robolectric-10818077.jar:$T/webkit-1.11.0.jar:$T/core-1.13.1.jar" \
    "$T/stub/fr/animadex/app/R.java" "$T/stub/fr/animadex/app/BuildConfig.java" app/src/main/java/fr/animadex/app/*.java app/src/main/java/fr/animadex/app/core/*.java
echo "Android compile check: OK"
