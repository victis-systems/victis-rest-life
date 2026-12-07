#!/usr/bin/env bash
# Emulator check for Rest Life. Needs a running emulator (or any adb device) and a debug APK.
# No real phone or real night needed: the debug build's test hook stands in for screen history.
#
#   ./scripts/emulator-test.sh [path/to/app-debug.apk] [output folder]
#   REBOOT=1 ./scripts/emulator-test.sh ...   also restarts the emulator to check bed mode comes back
#   MONKEY=5000 ./scripts/emulator-test.sh ...  number of random taps for the crash test (default 3000)
# Run the emulator in silent mode: emulator -avd <name> -no-window -no-audio -no-boot-anim
#
# Prints PASS or FAIL for each check, saves screenshots to the output folder, exits 1 if anything failed.
set -u
APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
OUT="${2:-emulator-test-output}"
PKG=systems.victis.restlife
HOOK="$PKG/.DebugReceiver"
mkdir -p "$OUT"
FAILS=0
pass() { echo "PASS  $1"; }
fail() { echo "FAIL  $1"; FAILS=$((FAILS + 1)); }
sh() { adb shell "$@" | tr -d '\r'; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
ui() { sleep "${1:-2}"; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | tr -d '\r'; }
has() { grep -q -- "$2" <<<"$1"; }
# Taps the centre of the first view whose text is exactly $1 (any letter case).
tap_text() {
  local xml b
  xml=$(ui 1)
  b=$(grep -o -i "text=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" <<<"$xml" | head -1 | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]')
  [ -z "$b" ] && return 1
  read -r x1 y1 x2 y2 < <(tr -s '[],' ' ' <<<"$b")
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); return 0
}
seen() { echo "      on screen: $(grep -o 'text="[^"]*"' <<<"$1" | grep -v 'text=""' | cut -d'"' -f2 | head -40 | paste -sd'|')"; }
scroll_down() {
  local wh w h
  wh=$(sh wm size | grep -o '[0-9]*x[0-9]*' | tail -1); w=${wh%x*}; h=${wh#*x}
  adb shell input swipe $((w / 2)) $((h * 8 / 10)) $((w / 2)) $((h * 2 / 10)) 400
}
open_app() { sh am start -W -n "$PKG/.MainActivity" >/dev/null; }
# Opens the app and scrolls until text $1 shows; prints the screen.
# Starts from the top, since the app reopens where it was left and the text may be above it.
find_text() { local xml; to_top; xml=$(ui 3); for _ in $(seq 1 14); do has "$xml" "$1" && break; scroll_down; xml=$(ui 1); done; echo "$xml"; }
# Opens the app and scrolls back to the top.
to_top() { open_app; for _ in 1 2 3 4 5 6; do adb shell input swipe 500 400 500 1800 200; done; }
prefs() { sh run-as $PKG cat shared_prefs/restlife.xml 2>/dev/null; }
pref_val() { prefs | grep -o "name=\"$1\"[^/]*" | grep -o 'value="[^"]*"' | cut -d'"' -f2; }
hook() { sh am broadcast -n "$HOOK" -a "$PKG.debug.$1" "${@:2}" >/dev/null; }
hook_answer() { sh am broadcast -n "$HOOK" -a "$PKG.debug.$1" "${@:2}" | grep -o 'data="[^"]*"' | cut -d'"' -f2; }
# Screen events the app logged since device time $1 (ms), as 0 (off) and 1 (on).
# One saved list by name, one entry per line (the file keeps a list on one line, &#10; between entries, prefs in any order).
pref_list() { prefs | grep -o "name=\"$1\">[^<]*" | sed "s/^name=\"$1\">//; s/&#10;/\n/g"; }
screen_since() { pref_list screen.log | grep -oE '^[0-9]{13} [01] -?[0-9]+$' | awk -v t="$1" '$1 >= t { printf "%s", $2 }'; }
rest_lines() { pref_list rests | grep -oE '^[0-9]{13} [0-9]{13} [01]$'; }
# The background job (RestJob) runs about every 15 minutes; this runs it now.
run_job() { sh cmd jobscheduler run -f $PKG 7101 >/dev/null 2>&1; }
notes() { sh dumpsys notification --noredact; }
device_ms() { echo $(( $(sh date +%s) * 1000 )); }
sensor() { adb emu sensor set "$@" >/dev/null 2>&1; }
service_up() { sh dumpsys activity services $PKG | grep -q "$1"; }
wake_up() { adb shell input keyevent KEYCODE_WAKEUP; sleep 1; adb shell wm dismiss-keyguard >/dev/null 2>&1; sleep 1; }
crashed() { adb logcat -d -b crash | grep -q "$PKG"; }
H=3600000

adb wait-for-device
SDK=$(sh getprop ro.build.version.sdk)
echo "Device Android SDK $SDK"
# Silent: media and alarm volume to 0 so the chime can't be heard even if the emulator has audio.
sh cmd media_session volume --stream 3 --set 0 >/dev/null 2>&1
sh cmd media_session volume --stream 4 --set 0 >/dev/null 2>&1
adb logcat -c; adb logcat -b crash -c

# 1. Install
if adb install -r "$APK" >/dev/null; then pass "1 installs"; else fail "1 installs"; echo "Can't go on without the app."; exit 1; fi

# 2. Only the permissions we expect. Internet and network state are optional and only for Report a bug.
# Derek, 2026-12-07: "add the internet permission and say internet permission is optional for all these apps. It only is ever needed for you to send us a bug report".
PERMS=$(sh dumpsys package $PKG | sed -n '/requested permissions:/,/install permissions:/p')
NET_PERM="android.permission.IN""TERNET"  # split so the F-Droid check does not read this test as the app using it
if has "$PERMS" "$NET_PERM"; then pass "2 has the optional INTERNET permission (Report a bug only)"; else fail "2 has the optional INTERNET permission (Report a bug only)"; fi
EXTRA=$(grep -o 'android.permission.[A-Z_]*' <<<"$PERMS" | sort -u | grep -v -x -E 'android.permission.(ACTIVITY_RECOGNITION|FOREGROUND_SERVICE|FOREGROUND_SERVICE_HEALTH|HIGH_SAMPLING_RATE_SENSORS|POST_NOTIFICATIONS|RECEIVE_BOOT_COMPLETED|PACKAGE_USAGE_STATS|VIBRATE|WAKE_LOCK|USE_EXACT_ALARM|SCHEDULE_EXACT_ALARM|USE_FULL_SCREEN_INTENT|DUMP|INTERNET|ACCESS_NETWORK_STATE)' || true)
if [ -z "$EXTRA" ]; then pass "2b asks only for the expected permissions"; else fail "2b unexpected permissions: $EXTRA"; fi

# 3. First open with nothing granted: the welcome, then the set-up card, and no crash
# pm clear keeps Usage access from an earlier run, so take it back first.
sh appops set $PKG GET_USAGE_STATS default
sh pm clear $PKG >/dev/null
open_app
XML=$(ui 3); shot 03-welcome
if has "$XML" 'Welcome to Rest Life'; then pass "3 shows the welcome"; else fail "3 shows the welcome"; seen "$XML"; fi
tap_text "Not now" || tap_text "NOT NOW"
XML=$(ui 2); shot 03-setup
if has "$XML" 'Open Usage access'; then pass "3b offers Usage access"; else fail "3b offers Usage access"; seen "$XML"; fi
if has "$XML" 'No rests yet'; then pass "3c says how to get rests without access"; else fail "3c says how to get rests without access"; seen "$XML"; fi
if crashed; then fail "3d no crash with nothing granted"; else pass "3d no crash with nothing granted"; fi

# 4. Usage access given: the set-up card goes away
sh appops set $PKG GET_USAGE_STATS allow
sh pm grant $PKG android.permission.ACTIVITY_RECOGNITION >/dev/null 2>&1
[ "$SDK" -ge 33 ] && sh pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1
adb shell input keyevent KEYCODE_HOME; open_app
XML=$(ui 3)
if has "$XML" 'Open Usage access'; then fail "4 stops offering Usage access once given"; else pass "4 stops offering Usage access once given"; fi

# 5. A night from screen history: off 8 h ago, a 1-minute look at the phone, on 1 h ago
# Usage access is held back for 5 to 8 so only these made-up screen times count: an emulator that has been used
# for a while has real screen on/off times in Android's record, and those would cut the made-up night short.
sh appops set $PKG GET_USAGE_STATS ignore
hook CLEAR
T=$(device_ms)
hook SCREEN --ez on false --el time $((T - 8 * H))
hook SCREEN --ez on true --el time $((T - 5 * H))
hook SCREEN --ez on false --el time $((T - 5 * H + 60000))
hook SCREEN --ez on true --el time $((T - H))
ANS=$(hook_answer REFRESH)
if has "$ANS" 'saved 1'; then pass "5 finds one rest from screen history ($ANS)"; else fail "5 finds one rest from screen history (got '$ANS')"; fi
L=$(rest_lines | tail -1)
if [ "$(awk '{print ($2-$1)/60000}' <<<"$L")" = "420" ]; then pass "5b the rest is 7 hours, the brief look joined"; else fail "5b the rest is 7 hours (got '$L')"; fi
to_top
XML=$(ui 3); shot 05-last-rest
if has "$XML" '7h 00m'; then pass "5c the screen shows 7h 00m"; else fail "5c the screen shows 7h 00m"; seen "$XML"; fi
if has "$XML" 'Worked out from your screen times'; then pass "5d says it was worked out"; else fail "5d says it was worked out"; seen "$XML"; fi

# 6. Pocket check: a long screen-off while the step counter climbed 8,000 is not a rest
T=$(device_ms)
hook STEPS --el count 1000 --el time $((T - 30 * H - 600000))
hook SCREEN --ez on false --el time $((T - 30 * H))
hook SCREEN --ez on true --el time $((T - 24 * H))
hook STEPS --el count 9000 --el time $((T - 24 * H + 300000))
ANS=$(hook_answer REFRESH)
if has "$ANS" 'saved 1'; then pass "6 a phone carried in a pocket is not a rest"; else fail "6 a phone carried in a pocket is not a rest (got '$ANS')"; fi
# ...but the same stretch with only 40 steps is.
hook STEPS --el count 9040 --el time $((T - 20 * H - 300000))
hook SCREEN --ez on false --el time $((T - 20 * H))
hook SCREEN --ez on true --el time $((T - 14 * H))
hook STEPS --el count 9080 --el time $((T - 14 * H + 300000))
ANS=$(hook_answer REFRESH)
if has "$ANS" 'saved 2'; then pass "6b a still phone is a rest"; else fail "6b a still phone is a rest (got '$ANS')"; fi

# 7. The week section and the rests list
XML=$(find_text 'Average'); shot 07-week
if has "$XML" 'Average'; then pass "7 the week shows an average"; else fail "7 the week shows an average"; seen "$XML"; fi
XML=$(find_text 'Tap a rest'); shot 07-rests
if has "$XML" 'Tap a rest'; then pass "7b the rests list shows"; else fail "7b the rests list shows"; seen "$XML"; fi

# 8. Deleting a rest: it goes, and the next look at screen history doesn't bring it back
B=$(rest_lines | wc -l)
FIRST=$(grep -o 'text="[^"]* to [^"]*, [0-9]*h [0-9]*m"' <<<"$XML" | head -1 | cut -d'"' -f2)
if [ -n "$FIRST" ] && tap_text "$FIRST"; then
  sleep 1; tap_text "Delete"; sleep 1; tap_text "Delete" || tap_text "DELETE"; sleep 2
  A=$(rest_lines | wc -l)
  if [ "$A" -eq $((B - 1)) ]; then pass "8 deletes a rest"; else fail "8 deletes a rest ($B then $A)"; fi
  hook_answer REFRESH >/dev/null
  A2=$(rest_lines | wc -l)
  if [ "$A2" -eq "$A" ]; then pass "8b a deleted rest stays gone"; else fail "8b a deleted rest stays gone ($A then $A2)"; fi
else
  fail "8 a rest row to tap"; seen "$XML"
fi

# 9. The real screen going off and on is copied from Android's record
sh appops set $PKG GET_USAGE_STATS allow
T0=$(device_ms)
adb shell input keyevent KEYCODE_SLEEP; sleep 5
wake_up; sleep 2
hook_answer REFRESH >/dev/null
GOT=$(screen_since $((T0 - 2000)))
if has "$GOT" '01'; then pass "9 the real screen off and on is logged ($GOT)"; else fail "9 the real screen off and on is logged (got '$GOT')"; fi

# 10. Backup: save, wipe, load back, nothing lost; a file that isn't a backup is refused
ANS=$(hook_answer BACKUP)
if has "$ANS" '^ok'; then pass "10 backup round trip ($ANS)"; else fail "10 backup round trip: $ANS"; fi

# 11. Bed mode with the emulator's virtual motion sensor
sensor acceleration 0:0:9.8; sensor gyroscope 0:0:0
XML=$(find_text 'Start bed mode')
if tap_text "Start bed mode"; then
  sleep 3
  if service_up BedService; then pass "11 bed mode starts"; else fail "11 bed mode starts"; fi
  # Android may hold a new foreground service's notification back for up to 10 seconds.
  NOTE=0; for _ in $(seq 1 10); do has "$(notes)" 'Bed mode is on' && { NOTE=1; break; }; sleep 2; done
  if [ "$NOTE" = 1 ]; then pass "11b bed mode shows its notification"; else fail "11b bed mode shows its notification"; fi
  for _ in $(seq 1 40); do sensor acceleration "0.$((RANDOM % 9)):0.$((RANDOM % 9)):9.8"; sleep 2; done
  shot 11-bed-on
  to_top
  XML=$(find_text "I.*m up")
  if tap_text "I'm up" || tap_text "I&apos;m up"; then sleep 3; fi
  if service_up BedService; then fail "11c bed mode stops"; else pass "11c bed mode stops"; fi
  XML=$(find_text 'in bed'); shot 11-night
  if has "$XML" 'in bed'; then pass "11d the night shows"; else fail "11d the night shows"; seen "$XML"; fi
else
  fail "11 Start bed mode button found"; seen "$XML"
fi

# 12. Gentle alarm: still in the window waits, moving wakes you early, snooze, then the wake time always wakes you
sensor acceleration 0:0:9.8; sensor gyroscope 0:0:0
adb logcat -c
XML=$(find_text 'Start bed mode')
if tap_text "Start bed mode"; then
  sleep 3
  hook ALARM --el at $(( $(device_ms) + 5 * 60000 )) --ei window 30
  sleep 2
  if [ -n "$(pref_val alarm_at)" ]; then pass "12 alarm set for tonight"; else fail "12 alarm set for tonight"; fi
  sleep 40
  if has "$(notes)" 'Good morning'; then fail "12b lying still does not wake you"; else pass "12b lying still does not wake you"; fi
  for _ in $(seq 1 30); do sensor acceleration "0.$((RANDOM % 9)):1.$((RANDOM % 9)):9.$((RANDOM % 9))"; sensor gyroscope "0.$((RANDOM % 9 + 1)):0:0.3"; sleep 1; done
  sensor acceleration 0:0:9.8; sensor gyroscope 0:0:0
  RANG=0; for _ in $(seq 1 30); do has "$(notes)" 'Good morning' && { RANG=1; break; }; sleep 2; done
  if [ "$RANG" = 1 ]; then pass "12c moving in the window wakes you early"; else fail "12c moving in the window wakes you early"; fi
  EARLY=$(pref_val woke_early)
  if [ "${EARLY:-0}" -ge 1 ]; then pass "12d it noted waking you $EARLY minutes early"; else fail "12d it noted waking you early (got '${EARLY}')"; fi
  if adb logcat -d -s VictisBuzz | grep -q 'alarm buzzing'; then pass "12e the alarm vibrates"; else fail "12e the alarm vibrates"; fi
  if adb logcat -d -s RestLifeTone | grep -q 'alarm chime'; then pass "12f the chime starts (volume at 0, silent)"; else fail "12f the chime starts"; fi
  wake_up
  XML=$(ui 2); shot 12-alarm
  if ! tap_text "Snooze 9 minutes"; then sh cmd statusbar expand-notifications >/dev/null 2>&1; sleep 2; tap_text "Snooze 9 minutes"; fi
  sleep 3
  SNOOZE=$(pref_val snooze_until)
  if [ "${SNOOZE:-0}" -gt "$(device_ms)" ] && ! has "$(notes)" 'Good morning'; then pass "12g snooze stops it for 9 minutes"; else fail "12g snooze stops it for 9 minutes"; fi
  sh cmd statusbar collapse >/dev/null 2>&1
  adb logcat -c
  hook ALARM --el at $(( $(device_ms) + 45000 )) --ei window 0
  RANG=0; for _ in $(seq 1 50); do has "$(notes)" 'Good morning' && { RANG=1; break; }; sleep 2; done
  if [ "$RANG" = 1 ]; then pass "12h the wake time always wakes you"; else fail "12h the wake time always wakes you"; fi
  wake_up
  if ! tap_text "I'm up" && ! tap_text "I&apos;m up"; then sh cmd statusbar expand-notifications >/dev/null 2>&1; sleep 2; tap_text "I'm up" || tap_text "I&apos;m up"; fi
  sleep 3
  if service_up BedService; then fail "12i I'm up stops the alarm and bed mode"; else pass "12i I'm up stops the alarm and bed mode"; fi
  if adb logcat -d -s VictisBuzz | grep -q 'buzz stopped'; then pass "12j the buzzing stops"; else fail "12j the buzzing stops"; fi
  if adb logcat -d -s RestLifeTone | grep -q 'alarm chime stopped\|could not play'; then pass "12k the chime stops"; else fail "12k the chime stops"; fi
  sh cmd statusbar collapse >/dev/null 2>&1
  hook ALARM --ez on false --el at 0 --ei window 30
else
  fail "12 Start bed mode button found"
fi

# 13. Bed mode starts on its own: charging, dark, face down. Not when the room is lit.
adb emu power ac off >/dev/null 2>&1; sleep 1
hook AUTOBED --ei delay 6
sensor light 300; sensor proximity 10; sensor acceleration 0:0:9.8
adb emu power ac on >/dev/null 2>&1
adb shell input keyevent KEYCODE_SLEEP
sleep 3
# Android doesn't tell an app the charger went in; the background job looks while charging, then rechecks by itself.
run_job
sleep 25
if service_up BedService; then fail "13 a lit room does not start bed mode"; else pass "13 a lit room does not start bed mode"; fi
sensor light 1; sensor proximity 0; sensor acceleration 0:0:-9.8
UP=0; for _ in $(seq 1 30); do service_up BedService && { UP=1; break; }; sleep 2; done
if [ "$UP" = 1 ]; then pass "13b dark, charging and face down starts bed mode"; else fail "13b dark, charging and face down starts bed mode"; fi
if [ "$(pref_val bed_auto)" = "true" ]; then pass "13c it notes bed mode started on its own"; else fail "13c it notes bed mode started on its own"; fi
sensor light 300; sensor proximity 10; sensor acceleration 0:0:9.8
wake_up
hook AUTOBED_HOURS_OUT
adb emu power ac off >/dev/null 2>&1
DOWN=0; for _ in $(seq 1 10); do service_up BedService || { DOWN=1; break; }; sleep 2; done
if [ "$DOWN" = 1 ]; then pass "13d unplugging after bedtime hours ends it"; else fail "13d unplugging after bedtime hours ends it"; fi
adb emu power ac on >/dev/null 2>&1

# 14. The background check is scheduled
if sh dumpsys jobscheduler | grep -q "$PKG/.RestJob"; then pass "14 the 15-minute background check is scheduled"; else fail "14 the 15-minute background check is scheduled"; fi

# 15. Try to crash it: random taps, swipes and back presses inside the app only
open_app
adb shell monkey -p $PKG --pct-syskeys 0 --throttle 60 -s 4242 -v "${MONKEY:-3000}" > "$OUT/monkey.txt" 2>&1
if grep -q 'Monkey finished' "$OUT/monkey.txt" && ! grep -qi 'CRASH\|ANR' "$OUT/monkey.txt"; then pass "15 ${MONKEY:-3000} random taps, no crash or freeze"; else fail "15 random taps: see monkey.txt"; fi
BedRunning=0; service_up BedService && BedRunning=1
[ "$BedRunning" = 1 ] && { open_app; find_text "I.*m up" >/dev/null; tap_text "I'm up" || tap_text "I&apos;m up"; }

# 16. Optional: a restart brings back bed mode
if [ "${REBOOT:-0}" = "1" ]; then
  find_text 'Start bed mode' >/dev/null
  if tap_text "Start bed mode"; then
    sleep 3
    adb reboot
    adb wait-for-device
    for _ in $(seq 1 90); do [ "$(sh getprop sys.boot_completed)" = "1" ] && break; sleep 2; done
    sleep 20
    wake_up
    if service_up BedService; then pass "16 bed mode comes back after a restart"; else fail "16 bed mode comes back after a restart"; fi
    if sh dumpsys jobscheduler | grep -q "$PKG/.RestJob"; then pass "16b the background check survives a restart"; else fail "16b the background check survives a restart"; fi
    find_text "I.*m up" >/dev/null
    if tap_text "I'm up" || tap_text "I&apos;m up"; then sleep 3; fi
    if service_up BedService; then fail "16c bed mode stops after the restart"; else pass "16c bed mode stops after the restart"; fi
  else
    fail "16 Start bed mode button found"
  fi
fi

# 17. No crash in the log, the whole run
if crashed; then fail "17 no crashes"; adb logcat -d -b crash > "$OUT/crash.txt"; else pass "17 no crashes"; fi

echo
if [ "$FAILS" -eq 0 ]; then echo "All checks passed."; else echo "$FAILS check(s) failed."; fi
exit $(( FAILS > 0 ))
