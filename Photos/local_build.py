"""Shared Windows tools and a separate, local signing identity for each app."""
import os
from pathlib import Path
import secrets
import subprocess


ROOT = Path(__file__).resolve().parent.parent
TOOLS = Path(os.environ.get("UGREEN_TOOLS", ROOT / ".tools")).resolve()
JDK = TOOLS / "jdk/jdk-21/bin"
BT = TOOLS / "android-sdk/build-tools/36.0.0"
ANDROID_JAR = TOOLS / "android-sdk/platforms/android-36/android.jar"
JADX = TOOLS / "jadx/lib/jadx-1.5.6-all.jar"


def check_tools():
    for path in (JDK / "java.exe", JDK / "javac.exe", JDK / "jar.exe", JDK / "keytool.exe",
                 BT / "aapt2.exe", BT / "zipalign.exe", BT / "lib/apksigner.jar",
                 BT / "lib/d8.jar", ANDROID_JAR, JADX):
        if not path.is_file():
            raise SystemExit(f"Missing {path}. See README.md or set UGREEN_TOOLS.")


def sign(project, build, output):
    aligned = build / "aligned.apk"
    subprocess.run([BT / "zipalign.exe", "-P", "16", "-f", "4", build / "unsigned.apk", aligned],
                   check=True)
    folder = project / ".signing"
    store, password = folder / "local.p12", folder / "local.pass"
    if not folder.exists():
        folder.mkdir(mode=0o700)
        with password.open("x", encoding="ascii") as f:
            f.write(secrets.token_hex(32) + "\n")
        subprocess.run([JDK / "keytool.exe", "-genkeypair", "-alias", "local",
                        "-keystore", store, "-storetype", "PKCS12", "-storepass:file", password,
                        "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000",
                        "-dname", "CN=Local Android Build", "-noprompt"], check=True)
    if not store.is_file() or not password.is_file():
        raise SystemExit(f"Incomplete signing files. Restore your backup of {folder}.")
    signer = [JDK / "java.exe", "-jar", BT / "lib/apksigner.jar"]
    subprocess.run([*signer, "sign", "--ks", store, "--ks-key-alias", "local",
                    "--ks-pass", f"file:{password}", "--v4-signing-enabled", "false",
                    "--out", output, aligned], check=True)
    subprocess.run([*signer, "verify", output], check=True)
    print(f"Signed and verified {output}")
