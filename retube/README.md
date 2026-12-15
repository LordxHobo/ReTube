# ReTube

ReTube is SmartTube with its own name, look and update channel. Everything ReTube-specific
lives in this folder, so SmartTube's files stay as they are and **Sync fork** on GitHub keeps
pulling in SmartTube's fixes (YouTube changes often) without conflicts.

- `overlay/` — files copied in at build time (name, icon, banner, logos, ReTube colour schemes)
- `source-patches/` — small edits to SmartTube's own code, applied at build time. If SmartTube
  changes the same lines, the build stops and says which patch needs updating
- `brand.sh` — applies the overlay, app id, version and update URL before each CI build
- `manifest.py` — writes `retube.json` for the in-app updater
- `retube.jks` — signing key, so every build installs over the previous one

Builds: every push to `master` builds the APKs and publishes them to the `latest` release.
The app checks that release for updates.
