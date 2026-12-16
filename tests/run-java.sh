#!/bin/sh
# Compiles the Android-free classes with their tests and runs each test class.
set -eu
cd "$(dirname "$0")/.."
sources=app/src/main/java/uk/glimpse/viewer
javac -d build/classes "$sources/PhotosHttp.java" "$sources/SavedSet.java" "$sources/MediaLibrary.java" tests/*Test.java
for test in PhotosHttpTest SavedSetTest MediaLibraryTest; do
  java -cp build/classes "uk.glimpse.viewer.$test"
done
