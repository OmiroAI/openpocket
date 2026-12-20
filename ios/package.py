"""Create the unsigned bundle metadata and its matching AltStore release source."""
import datetime
import json
import os
from pathlib import Path
import plistlib
import re
import shutil

version = os.environ.get("VERSION", "0.0.0")
assert re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version)
bundle = "ai.omiro.openpocket"
build = os.environ.get("GITHUB_RUN_NUMBER", "1")
privacy = {
    "NSMicrophoneUsageDescription": "Record conversations you choose to save on this iPhone.",
    "NSBluetoothAlwaysUsageDescription": "Find your Pocket recorder and import recordings.",
}
info = {
    "CFBundleIdentifier": bundle, "CFBundleExecutable": "OpenPocket",
    "CFBundleDisplayName": "Open Pocket", "CFBundleName": "OpenPocket",
    "CFBundleVersion": build, "CFBundleShortVersionString": version,
    "CFBundlePackageType": "APPL", "CFBundleInfoDictionaryVersion": "6.0",
    "CFBundleSupportedPlatforms": ["iPhoneOS"], "LSRequiresIPhoneOS": True,
    "MinimumOSVersion": "17.0", "UIDeviceFamily": [1],
    "UILaunchScreen": {}, "UIBackgroundModes": ["audio"],
    "CFBundleIconFiles": ["Icon60@2x.png", "Icon60@3x.png"],
    "UISupportedInterfaceOrientations": ["UIInterfaceOrientationPortrait"],
    **privacy,
}
Path("Payload/OpenPocket.app/Info.plist").write_bytes(plistlib.dumps(info))
shutil.make_archive("open-pocket", "zip", ".", "Payload")
ipa = Path("open-pocket.zip").replace("open-pocket.ipa")
base = "https://github.com/OmiroAI/openpocket/releases/download/v" + version + "/"
release = {
    "version": version, "buildVersion": build, "minOSVersion": info["MinimumOSVersion"],
    "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "downloadURL": base + ipa.name, "size": ipa.stat().st_size,
}
app = {
    "name": "Open Pocket", "bundleIdentifier": bundle, "developerName": "OmiroAI",
    "localizedDescription": "Record on iPhone or import from Pocket and transcribe offline.",
    "iconURL": base + "open-pocket-icon.png", "versions": [release],
    "appPermissions": {"entitlements": [], "privacy": privacy},
}
source = {"name": "Open Pocket", "identifier": bundle + ".source", "apps": [app], "news": []}
Path("open-pocket.json").write_text(json.dumps(source, indent=2) + "\n")
