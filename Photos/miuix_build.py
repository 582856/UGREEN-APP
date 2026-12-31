"""Build and link the MIUIX feature without replacing resources used by the host APK."""
import os
import shutil
import struct
import subprocess
from zipfile import ZipFile

from local_build import BT, JDK, JADX
from slim_apk import ids


def build_miuix(project, build, source, bridge, patch_classes, dex_files, offline):
    gradle = os.environ.get("GRADLE_BIN") or shutil.which("gradle")
    if not gradle:
        raise SystemExit("Set GRADLE_BIN to a Gradle 9.9.3 executable.")
    env = dict(os.environ, JAVA_HOME=str(JDK.parent), ANDROID_HOME=str(BT.parent.parent),
               ANDROID_SDK_ROOT=str(BT.parent.parent))
    aapt = BT / "aapt2.exe"
    host = ids(aapt, source)
    stable = project / "build/host-ids.txt"
    stable.write_text("".join(
        f"dev.ugphoto.miuix:{name} = {value:#010x}\n"
        for name, value in host.items() if name.startswith(("id/", "string/"))
    ), encoding="utf-8")
    module = project / "miuix"
    command = [gradle, "-p", module, "--console=plain", f"-PbridgeJar={bridge}", "assembleRelease"]
    if offline:
        command.append("--offline")
    subprocess.run(command, check=True, env=env)
    apk = module / "build/outputs/apk/release/PhotoMiuix-release-unsigned.apk"
    payload, linked = build / "miuix.dex", build / "linked-miuix.dex"
    with ZipFile(apk) as feature, ZipFile(source) as original:
        if [n for n in feature.namelist() if n.endswith(".dex")] != ["classes.dex"]:
            raise ValueError("Unexpected MIUIX DEX layout")
        code = feature.read("classes.dex")
        for name, value in ids(aapt, apk).items():
            if host.get(name) == value:
                continue
            # Window's unused enum IDs can survive aapt2 resource shrinking.
            if name in {"id/draggable", "id/jumpCut", "id/systemDefault"} and struct.pack("<I", value) not in code:
                continue
            raise ValueError(f"Missing or incompatible MIUIX resource: {name}")
        if any(n.startswith("res/") for n in feature.namelist()):
            raise ValueError("The MIUIX feature requires unlinked resource files")
        path = "lib/arm64-v8a/libandroidx.graphics.path.so"
        if feature.read(path) != original.read(path):
            raise ValueError("The host and MIUIX path libraries differ")
        services = {n: feature.read(n) for n in feature.namelist() if n.startswith("META-INF/services/")}
        if not services or any(n in original.NameToInfo or not n.startswith("META-INF/services/dev.ugphoto.miuix.")
                               for n in services):
            raise ValueError("Invalid MIUIX service providers")
        for name in feature.namelist():
            if name.endswith("/LICENSE.txt") and name not in original.NameToInfo:
                services[name] = feature.read(name)
        payload.write_bytes(code)
    subprocess.run([JDK / "java.exe", "-Xmx2g", "-cp", f"{patch_classes};{JADX}",
                    "LinkMiuix", payload, linked, *dex_files], check=True)
    return linked, services
