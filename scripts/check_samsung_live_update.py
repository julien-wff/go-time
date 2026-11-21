"""Read-only Samsung Now Bar check. Prints no notification text or captures.

Usage: python scripts/check_samsung_live_update.py SERIAL
Run while the native monitor has a fresh departure. Exit 1 means no Samsung card.
"""
import re
import subprocess
import sys

serial = sys.argv[1]
package = "com.julien_wff.tothehome"
notification_id = sys.argv[2] if len(sys.argv) > 2 else "1001"


def dump(*args):
    return subprocess.check_output(
        ["adb", "-s", serial, "shell", *args], encoding="utf-8", errors="replace"
    )


notifications = dump("dumpsys", "notification")
records = re.findall(r"NotificationRecord\([^\n]+", notifications)
own = next((r for r in records if f"pkg={package} " in r and f" id={notification_id} " in r), "")
system_ui = dump("dumpsys", "activity", "service", "com.android.systemui/.SystemUIService", "OngoingActivityController")
showing = re.search(r"Showing list(.*?)Hidden list", system_ui, re.S)
shown = bool(showing and f"{package}|{notification_id}|" in showing.group(1))
print("Notification posted:", bool(own))
print("Android promoted:", "PROMOTED_ONGOING" in own)
print("Samsung Showing list:", shown)
print("Samsung developer test switch:", dump("settings", "get", "secure", "enable_notification_nowbar_test").strip())
sys.exit(0 if shown else 1)
