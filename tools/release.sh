#!/usr/bin/env bash
# Builds a signed release and publishes it to the "update" branch, where AIO TV looks for updates.
# Needs the private signing key on this machine (AIO_SIGNING=path/to/signing.properties).
# The key and its passwords are never committed.
#   usage: tools/release.sh "Ghi chú phiên bản"
set -euo pipefail
NOTES="${1:-}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${AIO_SIGNING:?set AIO_SIGNING to the signing.properties path}"
export AIO_GOOGLE="${AIO_GOOGLE:-$(dirname "$AIO_SIGNING")/google.properties}"
cd "$ROOT"
./gradlew --no-daemon -q :app:assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
CODE=$(grep -m1 'versionCode =' app/build.gradle.kts | grep -o '[0-9]\+')
NAME=$(grep -m1 'versionName =' app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
SIZE=$(stat -c %s "$APK")
WORK=$(mktemp -d)
git -C "$WORK" init -q -b update
cp "$APK" "$WORK/AIO-TV.apk"
python3 - "$WORK/latest.json" "$CODE" "$NAME" "$NOTES" "$SHA" "$SIZE" <<'PY'
import json, sys
p, code, name, notes, sha, size = sys.argv[1:]
json.dump({"versionCode": int(code), "versionName": name, "notes": notes, "apk": "AIO-TV.apk", "sha256": sha, "size": int(size)},
          open(p, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
PY
git -C "$WORK" add -A
git -C "$WORK" -c user.name="AIO TV release" -c user.email="release@aiotv.local" commit -qm "AIO TV $NAME"
REMOTE=$(git -C "${PUBLISH_REPO:-$ROOT}" remote get-url origin)
git -C "$WORK" push -f "$REMOTE" update:update
echo "Published $NAME ($CODE) sha256=$SHA"
