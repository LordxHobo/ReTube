"""Writes retube.json, the file the app's built-in updater reads (SmartTube's format)."""
import json, os, sys

repo, version_name, version_code = sys.argv[1], sys.argv[2], int(sys.argv[3])
message = os.environ.get("COMMIT_MESSAGE", "").strip()
# The commit message becomes the changelog the app shows when offering the update.
lines = [l.strip(" -*\t") for l in message.splitlines()]
changelog = [l for l in lines if l and not l.startswith(("Co-Authored-By", "Claude-Session"))] or ["Updated"]

base = f"https://github.com/{repo}/releases/download/latest/"
manifest = {
    "package": {
        "downloadUrl": base + "ReTube_universal.apk",
        "downloadUrlList_armeabi-v7a": [base + "ReTube_armeabi-v7a.apk"],
        "downloadUrlList_arm64-v8a": [base + "ReTube_arm64-v8a.apk"],
    },
    version_name: {"versionCode": version_code, "changelog": changelog},
}
with open("retube.json", "w") as f:
    json.dump(manifest, f, indent=2)
print(json.dumps(manifest, indent=2))
