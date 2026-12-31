"""Run pure Java sorting policy tests on the PC; never uses ADB or NAS."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from local_build import JDK

with TemporaryDirectory() as out:
    subprocess.run([JDK / "javac.exe", "--release", "8", "-encoding", "UTF-8", "-d", out,
                    ROOT / "bridge/dev/ugphoto/bridge/FolderSortPolicy.java",
                    ROOT / "tests/dev/ugphoto/bridge/FolderSortPolicyTest.java"], check=True)
    subprocess.run([JDK / "java.exe", "-ea", "-cp", out, "dev.ugphoto.bridge.FolderSortPolicyTest"], check=True)
