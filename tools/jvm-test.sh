#!/bin/sh
# Runs the JVM unit tests (app/src/test) without Android SDK or Gradle: plain javac + JUnit 4.
# The jars come from Maven Central into .tools/ (ignored by git), checked against their published SHA-1.
# Production classes are first compiled against Android's org.json, in Java 8, to catch what would not compile on Android.
# CI runs the same tests with `gradle test`.
set -e
cd "$(dirname "$0")/.."
T=.tools
mkdir -p "$T/jars"
fetch() {
    f="$T/jars/$(basename "$1")"
    if [ ! -f "$f" ]; then
        curl -fsSL -o "$f.part" "https://repo1.maven.org/maven2/$1"
        want=$(curl -fsSL "https://repo1.maven.org/maven2/$1.sha1" | cut -c1-40)
        got=$(shasum -a 1 "$f.part" | cut -c1-40)
        [ "$want" = "$got" ] || { rm -f "$f.part"; echo "SHA-1 mismatch for $1" >&2; exit 1; }
        mv "$f.part" "$f"
    fi
    CP="$CP:$f"
}
CP=""
fetch junit/junit/4.13.2/junit-4.13.2.jar
fetch org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
fetch org/json/json/20240303/json-20240303.jar
CP="${CP#:}"
# Android's own org.json (JSONException is a checked exception there): production code must compile against it too.
CP_TESTS="$CP"; CP=""
fetch com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar
ANDROID_JSON="${CP#:}"; CP="$CP_TESTS"
rm -rf "$T/android-check"
mkdir -p "$T/android-check"
javac -encoding UTF-8 --release 8 -d "$T/android-check" -cp "$ANDROID_JSON" app/src/main/java/fr/animadex/app/core/*.java
rm -rf "$T/classes"
mkdir -p "$T/classes"
javac -encoding UTF-8 -d "$T/classes" -cp "$CP" app/src/main/java/fr/animadex/app/core/*.java app/src/test/java/fr/animadex/app/core/*.java
tests=$(cd app/src/test/java && ls fr/animadex/app/core/*Test.java | sed 's/\.java$//' | tr / .)
java -cp "$T/classes:$CP" org.junit.runner.JUnitCore $tests
