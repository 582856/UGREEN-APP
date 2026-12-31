"""Exercise production gesture-level and native ABI argument policy, without ADB or NAS."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root))
from local_build import ANDROID_JAR, JDK

sources = [root / "bridge/dev/ugphoto/bridge" / name for name in
           ("FolderTimeline.java", "RotationReflection.java", "FolderViewTransition.java", "FolderSortPolicy.java")]
with TemporaryDirectory() as out:
    subprocess.run([JDK / "javac.exe", "--release", "8", "-encoding", "UTF-8", "-cp", ANDROID_JAR,
                    "-d", out, *sources, root / "tests/dev/ugphoto/bridge/FolderTimelineTest.java"], check=True)
    subprocess.run([JDK / "java.exe", "-ea", "-cp", f"{out};{ANDROID_JAR}",
                    "dev.ugphoto.bridge.FolderTimelineTest"], check=True)
