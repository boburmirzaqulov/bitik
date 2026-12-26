#!/bin/sh
# A pretended phone for tests/start-time.test.js: one script under the name of adb and of every command the measurement runs on
# a device. An "APK" is a text file, "VERSION MS": after a start, fake Bitik needs MS until its Home is on the screen.
# The phone's clock runs five times faster than ours, so that a test of forty starts does not take minutes.
# $PHONE is its folder: installed, running (when it was started), kind (home or file), front, full (it has data), calls (what
# the computer asked for), qemu (1: an emulator), slow (N: the Nth cold start from now stands
# still on a white screen for ten seconds).
export PATH="$PHONE/bin:$PATH"
me=${0##*/}
date=/bin/date; [ -x $date ] || date=/usr/bin/date
ns() { b=$(cat "$PHONE/boot"); echo $((b + ($($date +%s%N) - b) * 5)); }
has() { [ -e "$PHONE/$1" ]; }
shown() { # what is on the screen now
  has front || { echo launcher; return; }
  need=$(cut -d' ' -f2 "$PHONE/installed"); if has hangs; then need=$((need + 10000)); fi
  if [ $((($(ns) - $(cat "$PHONE/running")) / 1000000)) -lt $need ]; then echo blank; return; fi
  if [ "$(cat "$PHONE/kind")" = file ]; then echo file; elif has full; then echo full; else echo empty; fi
}
case "$me" in
adb)
  echo "$*" >> "$PHONE/calls"
  case "$1" in
  uninstall) rm -f "$PHONE/installed" "$PHONE/running" "$PHONE/front" "$PHONE/full";;
  install) cp "$3" "$PHONE/installed"; rm -f "$PHONE/running" "$PHONE/front";;
  push) case "$3" in /data/*) sed "s#/data/local/tmp#$PHONE#g" "$2" > "$PHONE/${3##*/}";; esac;;
  shell|exec-out) shift; exec sh -c "$(echo "$*" | sed "s#/data/local/tmp#$PHONE#g;s#/sdcard#$PHONE#g")";;
  esac;;
date) ns;;
am)
  if [ "$1" = force-stop ]; then case "$2" in *muharrir) rm -f "$PHONE/running" "$PHONE/front" "$PHONE/hangs";; esac; exit; fi
  state=HOT
  if ! has running; then
    state=COLD; ns > "$PHONE/running"
    if has slow; then n=$(($(cat "$PHONE/slow") - 1)); echo $n > "$PHONE/slow"; if [ $n = 0 ]; then mv "$PHONE/slow" "$PHONE/hangs"; fi; fi
  fi
  case "$*" in *action.VIEW*) echo file;; *) echo home;; esac > "$PHONE/kind"
  : > "$PHONE/front"
  v=$(echo "$*" | sed -n 's/.*variant \([0-9]*\).*/\1/p'); echo "${v:-0}" >> "$PHONE/variants"
  n=$(($(ns) / 1000000)); printf 'trace create< %s\ntrace write< %s\ntrace write< %s\nother line\ntrace-page js %s page %s\n' $((n + 10 + ${v:-0})) $((n + 20)) $((n + 30)) $((n + 40)) $((n + 50)) > "$PHONE/trace"
  printf 'Status: ok\nLaunchState: %s\nTotalTime: 123\nComplete\n' $state;;
input) rm -f "$PHONE/front";;
screencap) # 10 x 100: the clock in the first tenth, which must not count, and as the last fifth something that never stands still
  p=$(shown); { yes "$(ns)" | head -c 416; yes "$p" | head -c 2800; yes "$(ns)" | head -c 800; };;
uiautomator)
  case "$(shown)" in
  empty) l='Open a file|Settings|Open your first file';; full) l='Open a file|Settings|Tanlangan 1|Hujjat 1.docx';; file) l='qidiruv.pdf|1 / 3';; *) l=none;;
  esac
  { echo '<hierarchy>'; echo "$l" | tr '|' '\n' | sed 's#.*#<node text="&" package="uz.bitik.muharrir" bounds="[0,0][10,10]" />#'; echo "</hierarchy>"; } > "$2"
  echo "UI hierchary dumped to: $2";;
dumpsys)
  case "$*" in
  'meminfo uz.bitik.muharrir') echo '  TOTAL PSS:   102400   TOTAL RSS: 1';;
  meminfo*) echo '  TOTAL PSS:   51200   TOTAL RSS: 1';;
  package*) echo "    versionName=$(cut -d' ' -f1 "$PHONE/installed")";;
  window*) echo 'mUserRotation=ROTATION_0';;
  esac;;
pidof) if has running; then echo 100; fi;;
ps) echo '  PID NAME'; echo '    1 init'; if has running; then echo '  101 com.google.android.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0'; fi;;
ls) echo /system/bin/pidof;;
getprop) case "$1" in ro.kernel.qemu) cat "$PHONE/qemu";; sys.boot_completed) echo 1;; *sdk) echo 35;; *locale) echo en-US;; esac;;
wm) echo 'Physical size: 10x100';;
pm) echo package:android;;
logcat) cat "$PHONE/trace" 2>/dev/null;;
content) echo 'Row: 0 _id=7';;
cmd) echo 'launcher.app/.Home';;
esac
exit 0
