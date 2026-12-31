"""Check the album's native collapsed, partially open and expanded sheet bounds."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root))
from local_build import JDK

with TemporaryDirectory() as out:
    subprocess.run([JDK / "javac.exe", "--release", "8", "-Xlint:-options", "-encoding", "UTF-8",
                    "-d", out, root / "bridge/dev/ugphoto/bridge/SelectionGeometry.java",
                    root / "tests/dev/ugphoto/bridge/SelectionGeometryTest.java"], check=True)
    subprocess.run([JDK / "java.exe", "-ea", "-cp", out, "dev.ugphoto.bridge.SelectionGeometryTest"], check=True)
