#!/bin/bash
# Usage: emulator.sh <folder with both APKs> <folder for screenshots>. Needs one running emulator that allows `adb root`.
# Never run this on a real phone: the test app stands in for WhatsApp's permission.
set -euo pipefail
apks=$1
shots=$2
id=io.github.mahe9041.stickerstudio
provider=content://$id.stickers
mkdir -p "$shots"
trap 'adb logcat -d > "$shots/logcat.txt" 2>/dev/null || true; adb exec-out screencap -p > "$shots/last.png" 2>/dev/null || true' EXIT
shot() { adb exec-out screencap -p > "$shots/$1.png"; }
fail() { echo "FAILED: $1" >&2; exit 1; }

[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || [ "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1 ] || fail "this is not an emulator"
adb logcat -c || true
adb install -r -t "$apks/sticker-studio-test.apk"
adb install -r -t "$apks/smoke-test.apk"

echo "== First start, offline"
adb shell cmd connectivity airplane-mode enable || true
adb shell am start -W -n "$id/.MainActivity"
sleep 12
shot 1-first-start

echo "== Page, worker, bridge, provider, Downloads"
adb shell am instrument -w "$id.test/$id.SmokeTest" | tee "$shots/smoke.txt"
grep -q "INSTRUMENTATION_RESULT: result=ok" "$shots/smoke.txt" || fail "smoke test"

echo "== Another app without WhatsApp's permission gets nothing"
adb shell content query --uri "$provider/metadata" > "$shots/denied.txt" 2>&1 || true
cat "$shots/denied.txt"
grep -q "Permission Denial" "$shots/denied.txt" || fail "the provider did not refuse"
if grep -q "smoke-1" "$shots/denied.txt"; then fail "the provider told a stranger about a pack"; fi

echo "== A reader with the permission gets the pack (root passes every permission check)"
adb root
sleep 3
adb wait-for-device
adb shell content query --uri "$provider/metadata" | tee "$shots/packs.txt"
grep -q "sticker_pack_identifier=smoke-1" "$shots/packs.txt" || fail "metadata"
grep -q "image_data_version=2" "$shots/packs.txt" || fail "version"
adb shell content query --uri "$provider/stickers/smoke-1" | tee "$shots/stickers.txt"
[ "$(grep -c "sticker_file_name=" "$shots/stickers.txt")" = 3 ] || fail "stickers"
adb exec-out content read --uri "$provider/stickers_asset/smoke-1/01.webp" > "$shots/01.webp"
[ "$(head -c 4 "$shots/01.webp")" = RIFF ] || fail "sticker file"

adb shell am start -W -n "$id/.MainActivity"
sleep 5
shot 2-after-tests
echo "All good"
