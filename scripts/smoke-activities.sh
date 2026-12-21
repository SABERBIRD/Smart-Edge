#!/usr/bin/env bash
# Starts each settings screen of the debug build in English and Ukrainian and
# reports any FATAL EXCEPTION from logcat. Used by .github/workflows/smoke-test.yml.
set -u
PKG=com.imi.smartedge.sidebar.panel.gridtest
NS=com.imi.smartedge.sidebar.panel
ACTS="SettingsMainActivity AppearanceSettingsActivity InteractionSettingsActivity HandleSettingsActivity ToolsSettingsActivity SettingsActivity SupportActivity MiscellaneousSettingsActivity IconPackActivity AppPickerActivity PermissionsActivity MainActivity"
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
fail=0
run_pass() {
  local tag=$1
  for a in $ACTS; do
    adb logcat -c
    adb shell am start -W -n "$PKG/$NS.$a" >/dev/null 2>&1
    sleep 4
    adb logcat -d -b crash > "smoke-$tag-$a.txt"
    if grep -q "FATAL EXCEPTION" "smoke-$tag-$a.txt"; then
      echo "::error::CRASH [$tag] $a"; sed -n 1,60p "smoke-$tag-$a.txt"; fail=1
    else
      echo "OK [$tag] $a"; rm -f "smoke-$tag-$a.txt"
    fi
    adb shell am force-stop "$PKG"
  done
}
run_pass en
adb shell "setprop persist.sys.locale uk-UA; setprop ctl.restart zygote"
sleep 25; adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done
sleep 5
run_pass uk
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
  python3 scripts/smoke-keyboard.py || fail=1
fi
exit $fail
