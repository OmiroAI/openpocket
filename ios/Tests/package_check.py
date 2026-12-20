"""Check release metadata against the actual IPA, without an Apple account."""
import json
import plistlib
import sys
from pathlib import Path
from zipfile import ZipFile

folder = Path(sys.argv[1])
source = json.loads((folder / "open-pocket.json").read_text())
app, = source["apps"]
version, = app["versions"]
ipa = folder / "open-pocket.ipa"
assert version["size"] == ipa.stat().st_size
root = "Payload/OpenPocket.app/"
with ZipFile(ipa) as archive:
    assert archive.testzip() is None
    info = plistlib.loads(archive.read(root + "Info.plist"))
    assert info["CFBundleIdentifier"] == app["bundleIdentifier"]
    assert info["CFBundleShortVersionString"] == version["version"]
    assert info["CFBundleVersion"] == version["buildVersion"]
    assert info["MinimumOSVersion"] == version["minOSVersion"]
    assert version["downloadURL"].endswith("/v" + version["version"] + "/" + ipa.name)
    assert app["appPermissions"]["privacy"] == {
        k: v for k, v in info.items() if k.endswith("UsageDescription")
    }
    binary = archive.read(root + info["CFBundleExecutable"])
    assert b"@executable_path/Frameworks" in binary
    for engine in ("SpeechEngine", "SummaryEngine"):
        path = engine + ".framework/"
        assert ("@rpath/" + path + engine).encode() in binary
        framework = root + "Frameworks/" + path
        assert plistlib.loads(archive.read(framework + "Info.plist"))["CFBundleExecutable"] == engine
        assert archive.read(framework + engine)[:4] == bytes.fromhex("cffaedfe")
    for notice in ("llama-cpp.txt", "whisper.cpp.txt", "jsonhpp.txt"):
        assert archive.read(root + notice)
    assert not any(name.endswith((".gguf", ".bin", ".caf", ".mp3")) for name in archive.namelist())
print("IPA, framework, notice, permission and update feed checks passed")
