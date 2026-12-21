#!/usr/bin/env bash
# Installs the debug build on the emulator, turns its permissions on, posts a test chat
# notification, and screenshots the screens this change touches.
set -u
PKG=com.haloapps.reco
mkdir -p shots
adb install -r app/build/outputs/apk/debug/app-debug.apk

shot() { sleep 1.5; adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1; }
tap_text() { dump; local xy; xy=$(python3 .github/screens/find.py ui.xml "$1") || { echo "not found: $1"; return 1; }; adb shell input tap $xy; }
tap_switch() { dump; local xy; xy=$(python3 .github/screens/find.py ui.xml --switch "$1") || { echo "switch not found: $1"; return 1; }; adb shell input tap $xy; }
# Scrolls More down until the text is on screen, then a little more so it isn't under the tab bar.
scroll_to() {
  for i in $(seq 1 12); do
    dump
    if python3 .github/screens/find.py ui.xml "$1" >/dev/null; then
      read -r _ y < <(python3 .github/screens/find.py ui.xml "$1")
      if [ "$y" -gt 600 ] && [ "$y" -lt 1700 ]; then return 0; fi
      if [ "$y" -ge 1700 ]; then adb shell input swipe 540 1700 540 1200 400; else adb shell input swipe 540 900 540 1400 400; fi
    else
      adb shell input swipe 540 1800 540 700 400
    fi
    sleep 0.6
  done
  return 1
}

# Permissions on, as on Akilesh's phone.
for p in android.permission.READ_SMS android.permission.RECEIVE_SMS android.permission.READ_CONTACTS android.permission.POST_NOTIFICATIONS; do
  adb shell pm grant $PKG $p || true
done
adb shell cmd notification allow_listener $PKG/$PKG.capture.WhatsAppNotificationListener || true
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.capture.ScreenReaderService
adb shell settings put secure accessibility_enabled 1

adb shell am start -W -n $PKG/.ui.MainActivity
sleep 3

# A chat notification, to check saving end to end (posted by the shell, in MessagingStyle).
# adb shell joins its arguments into one command line, so the quotes go inside one string.
adb shell 'cmd notification post -S messaging --conversation "Test chat" --message "Asha:Saved from a notification" reco_test "Saved from a notification"' || true
sleep 3
shot 01-chats-after-test-notification

echo "::group::diagnostics"
adb shell dumpsys notification | grep -iE "Live notification listeners|haloapps|reco_test" | head -20
adb logcat -d -s Reco:D Reco:W AndroidRuntime:E | tail -40
adb shell dumpsys notification --noredact | grep -A40 "pkg=com.android.shell" | grep -iE "android.messages|android.template|android.selfDisplayName|android.messagingUser|android.conversationTitle|android.isGroupConversation|  extras" | head -20
for f in reco.db reco.db-wal reco.db-shm; do adb exec-out run-as $PKG cat databases/$f > "/tmp/$f" 2>/dev/null; done
python3 - <<'PY'
import sqlite3
try:
    c = sqlite3.connect("/tmp/reco.db")
    print("saved messages:", c.execute("select count(*) from messages").fetchone()[0])
    for r in c.execute("select app, chat, sender, text, source, pkg from messages order by id desc limit 10"):
        print(r)
except Exception as e:
    print("db read failed:", e)
PY
echo "::endgroup::"

tap_text "More"; sleep 1
shot 02-more-top
scroll_to "Read open chats"; shot 03-chats-on-screen-all-on

tap_switch "Record app layouts"; sleep 1
shot 04-recording-on
tap_switch "Record app layouts"; sleep 1
shot 05-recording-stopped

tap_switch "Read open chats"; sleep 2
shot 06-read-open-chats-switched-off

scroll_to "Notification access"; shot 07-setup-all-on
tap_switch "Notification access"; sleep 2
shot 08-notification-access-off-opens-settings
adb shell input keyevent KEYCODE_BACK; sleep 1
scroll_to "Run in background"; shot 09-setup-bottom
# ---------- phone-to-phone sync ----------
adb shell input swipe 540 700 540 2000 300; adb shell input swipe 540 700 540 2000 300
if [ -f app/google-services.json ]; then
  scroll_to "Create a link code"; shot 10-phone-to-phone-not-linked
  tap_text "Create a link code"; sleep 1
  dump
  CODE=$(python3 -c "import re,sys; t=open('ui.xml').read(); m=re.search(r'((?:[A-Z2-9]{4}-){3}[A-Z2-9]{4})(?:&#10;|\\n|\n)((?:[A-Z2-9]{4}-){3}[A-Z2-9]{4})', t); print(m.group(1)+'-'+m.group(2) if m else '')")
  echo "link code made: ${CODE:0:4}…"
  tap_text "This phone's name"; sleep 1
  adb shell input text "India%sphone"; sleep 0.5
  tap_text "Save"; sleep 1
  tap_switch "Send this phone's texts"; sleep 1
  tap_switch "Receive on this phone"; sleep 3
  scroll_to "Link code"; shot 11-phone-to-phone-linked
  scroll_to "Unlink"; shot 11b-phone-to-phone-linked-bottom
  # A text arrives on the emulator; Reco saves it and sends it on.
  adb emu sms send 5551234 "Your Reco test code is 482913"
  sleep 15
  python3 .github/screens/sync_e2e.py read "$CODE"
  # Another phone sends a text to this one.
  python3 .github/screens/sync_e2e.py send "$CODE"
  sleep 15
  python3 .github/screens/sync_e2e.py count "$CODE"
  adb shell am start -W -n $PKG/.ui.MainActivity >/dev/null
  tap_text "Chats"; sleep 2
  shot 12-chats-with-linked-phone-text
  adb logcat -d -s Reco:D | tail -15
else
  scroll_to "Not set up in this build"; shot 10-phone-to-phone-not-set-up
  echo "No Reco Sync settings in this build; skipping the sync test."
fi
echo done
