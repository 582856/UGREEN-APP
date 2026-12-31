"""Offline first-frame gate and lifecycle wiring regression; never uses ADB/NAS."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

PROJECT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT))
from local_build import JDK

bridge = PROJECT / "bridge/dev/ugphoto/bridge"
with TemporaryDirectory() as out:
    subprocess.run([JDK / "javac.exe", "--release", "8", "-encoding", "UTF-8", "-d", out,
                    *(PROJECT / "tests/folder-gate-stubs").rglob("*.java"),
                    bridge / "FolderRestoreGate.java",
                    PROJECT / "tests/dev/ugphoto/bridge/FolderRestoreGateTest.java"], check=True)
    subprocess.run([JDK / "java.exe", "-ea", "-cp", out, "dev.ugphoto.bridge.FolderRestoreGateTest"], check=True)

# Source-level integration assertions complement the actual gate tests above.
session = (bridge / "NativeSession.java").read_text(encoding="utf-8")
memory = (bridge / "FolderMemory.java").read_text(encoding="utf-8")
assert session.index("FolderMemory.prepareLaunch(activity, intent)") < session.index("activity.startActivity(intent)")
created = memory.split("@Override public void onActivityCreated", 1)[1].split("@Override", 1)[0]
assert "holdRoot(activity, home)" in created and "key.equals(intent.getStringExtra(OWNER))" in created
assert "if (!home.bound) return" in memory  # Never restore against the native default Day view.
assert "home.restoreTimedOut" in memory and "if (home.restoreTimedOut) { release(home); return; }" in memory
paused = memory.split("@Override public void onActivityPaused", 1)[1].split("@Override", 1)[0]
stopped = memory.split("@Override public void onActivityStopped", 1)[1].split("@Override", 1)[0]
assert "release(" not in paused and "release(homes.get(activity))" in stopped
assert "state.putBoolean(FIRST, home.firstResume)" in memory and "state.getBoolean(FIRST)" in memory
assert "state.putBoolean(HAD_FOLDER, home.hadFolder)" in memory and "state.getBoolean(HAD_FOLDER)" in memory
assert "current.resumeHandled" in memory and "if (home.resumeHandled) return;" in memory
assert "home.resumeHandled = false" in paused  # A real Back return must still be processed.
assert "activity.startActivities(intents)" in memory  # Keep the complete original Back stack.
assert "prefs.edit().remove(setting(home.key)).commit()" in memory  # Returning to root still clears memory.
print("PASS: source-level cold-launch/lifecycle integration checks; native Home initialization retained")
