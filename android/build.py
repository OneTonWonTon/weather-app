"""Build the Android app and widget into android/build/feels-like-v<version>.apk, without Gradle.

    python android/build.py

Needs a JDK (JAVA_HOME, or the one inside PyCharm) and the Android SDK
build-tools and platform (ANDROID_HOME, or android/sdk).
"""
import glob
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD = HERE / "build"
VERSION = "1.6"
# Signs the APK. Keep it: updates only install over an app signed with the same key.
KEYSTORE = HERE / "debug.keystore"


def newest(pattern, what):
    found = sorted(glob.glob(str(pattern)))
    if not found:
        sys.exit(f"Missing {what} (looked for {pattern})")
    return Path(found[-1])


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def main():
    java_home = os.environ.get("JAVA_HOME") or newest(
        "C:/Program Files/JetBrains/*/jbr", "a JDK")
    jdk = Path(java_home) / "bin"
    sdk = Path(os.environ.get("ANDROID_HOME") or HERE / "sdk")
    tools = newest(sdk / "build-tools" / "*", "Android build-tools")
    android_jar = newest(sdk / "platforms" / "*" / "android.jar", "an Android platform")

    shutil.rmtree(BUILD, ignore_errors=True)
    (BUILD / "res" / "drawable").mkdir(parents=True)
    shutil.copytree(HERE / "res", BUILD / "res", dirs_exist_ok=True)
    shutil.copy(HERE.parent / "static" / "icons" / "icon-192.png", BUILD / "res" / "drawable" / "icon.png")

    run(tools / "aapt2", "compile", "--dir", BUILD / "res", "-o", BUILD / "res.zip")
    run(tools / "aapt2", "link", "-o", BUILD / "base.apk", "-I", android_jar,
        "--manifest", HERE / "AndroidManifest.xml", "--java", BUILD / "gen",
        "--min-sdk-version", "29", "--target-sdk-version", "34",
        "--version-code", "7", "--version-name", VERSION, BUILD / "res.zip")

    sources = [*HERE.glob("src/**/*.java"), *BUILD.glob("gen/**/*.java")]
    run(jdk / "javac", "-encoding", "utf-8", "-source", "11", "-target", "11", "-Xlint:-options",
        "-classpath", android_jar, "-d", BUILD / "classes", *sources)
    run(jdk / "java", "-cp", tools / "lib" / "d8.jar", "com.android.tools.r8.D8",
        "--lib", android_jar, "--min-api", "29", "--output", BUILD,
        *BUILD.glob("classes/**/*.class"))
    with zipfile.ZipFile(BUILD / "base.apk", "a", zipfile.ZIP_DEFLATED) as apk:
        apk.write(BUILD / "classes.dex", "classes.dex")

    run(tools / "zipalign", "-f", "4", BUILD / "base.apk", BUILD / "aligned.apk")
    if not KEYSTORE.exists():
        run(jdk / "keytool", "-genkeypair", "-keystore", KEYSTORE, "-storepass", "android",
            "-keypass", "android", "-alias", "debug", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "10000", "-dname", "CN=Debug")
    out = BUILD / f"feels-like-v{VERSION}.apk"
    run(jdk / "java", "-jar", tools / "lib" / "apksigner.jar", "sign", "--ks", KEYSTORE,
        "--ks-pass", "pass:android", "--out", out, BUILD / "aligned.apk")
    run(jdk / "java", "-jar", tools / "lib" / "apksigner.jar", "verify", out)
    print("Built", out)


if __name__ == "__main__":
    main()
