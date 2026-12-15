#!/usr/bin/env bash
# Turns this SmartTube checkout into ReTube right before CI builds it.
# SmartTube's own files stay untouched in the repo, so GitHub's "Sync fork" never conflicts
# with the branding.
#   usage: retube/brand.sh <owner/repo> <build number>
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="${1:?owner/repo}"
BUILD="${2:-1}"
APP_ID="com.lordxhobo.retube2"   # its own app, so it installs next to SmartTube and the old ReTube

# Name, icon, banner and logos
cp -r retube/overlay/. .

# App id, plus the search provider that's tied to it (two apps can't share one)
sed -i "s/applicationId \"org.smarttube.stable\"/applicationId \"$APP_ID\"/" smarttubetv/build.gradle
sed -i "s/org\.smarttube\.stable/$APP_ID/g" \
    leanbackassistant/src/ststable/res/xml/searchable.xml \
    leanbackassistant/src/ststable/res/values/strings.xml

# Version: SmartTube's version name + our build number; our own increasing version code
UPSTREAM=$(grep -m1 'versionName "' smarttubetv/build.gradle | sed 's/.*versionName "\(.*\)".*/\1/')
VERSION_NAME="$UPSTREAM-retube.$BUILD"
VERSION_CODE=$((3000000 + BUILD))
sed -i "0,/versionCode [0-9]*/s//versionCode $VERSION_CODE/" smarttubetv/build.gradle
sed -i "0,/versionName \"[^\"]*\"/s//versionName \"$VERSION_NAME\"/" smarttubetv/build.gradle

# Updates come from this repo's releases instead of SmartTube's
sed -i "s#https://github.com/yuliskov/SmartTubeNext/releases/download/latest/smarttube_stable2.json#https://github.com/$REPO/releases/download/latest/retube.json#" \
    common/src/ststable/res/values/update_urls.xml

# One fixed signing key, so every build installs over the last one
cat > keystore.properties <<PROPS
storeFile=$PWD/retube/retube.jks
storePassword=retube
keyAlias=retube
keyPassword=retube
PROPS

echo "VERSION_NAME=$VERSION_NAME" >> "${GITHUB_ENV:-/dev/null}"
echo "VERSION_CODE=$VERSION_CODE" >> "${GITHUB_ENV:-/dev/null}"
echo "Branded as ReTube $VERSION_NAME ($VERSION_CODE), app id $APP_ID"
