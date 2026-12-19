# Emulator UI helpers for manual testing: source tools/ui.sh, set D=emulator-5556, then texts / tap "Label" / shot name.
A=/mnt/c/Users/Nope/AppData/Local/Android/Sdk/platform-tools/adb.exe
D=${D:-emulator-5554}
dump(){ $A -s $D shell rm -f /sdcard/u.xml; $A -s $D shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; $A -s $D exec-out cat /sdcard/u.xml; }
texts(){ dump | grep -o 'text="[^"]\+"\|content-desc="[^"]\+"' | sed 's/^[a-z-]*=//' | tr '\n' '|'; echo; }
tap(){ b=$(dump | tr '>' '\n' | grep -F "\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+'); set -- $b; [ -z "$1" ] && { echo "NOT FOUND"; return 1; }; $A -s $D shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 1.5; }
shot(){ $A -s $D exec-out screencap -p > $1.png; }
