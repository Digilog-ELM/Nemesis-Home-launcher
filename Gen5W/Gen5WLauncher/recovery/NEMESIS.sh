#!/system/bin/sh
# Emergency one-click recovery script for HomeLauncher (digilog.home-launcher).
# Removes ONLY HomeLauncher and its APK and restores stock home; never modifies /system or other packages.
umask 077

PKG="com.gen5w.launcher"
NPKG="digilog.home-launcher"

LOG=""
for d in /storage/usb0 /storage/usb1 /storage/usb2 /mnt/media_rw/usb0 /mnt/media_rw/usb1 /mnt/media_rw/usb2 /mnt/usb0 /mnt/usb1; do
    if [ -f "$d/NEMESIS.sh" ] && [ -f "$d/NEMESIS.data" ]; then
        LOG="$d/home-launcher-recovery.log"
        break
    fi
done

say() {
    echo "[home-launcher-recovery] $1"
    if [ -n "$LOG" ]; then
        echo "[$(date 2>/dev/null)] $1" >> "$LOG" 2>/dev/null || true
    fi
}

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

say "Starting HomeLauncher recovery"

am force-stop "$PKG" >/dev/null 2>&1 || true
say "Stopped $PKG"

ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *home-switcher*|*HomeSwitcher*)
            kill "$pid" >/dev/null 2>&1 || true
            say "Stopped daemon pid=$pid"
            ;;
    esac
done

case "$(pm path "$PKG" 2>/dev/null)" in
    package:*)
        pm clear "$PKG" >/dev/null 2>&1 || true
        pm uninstall "$PKG" >/dev/null 2>&1 || true
        say "Uninstalled APK $PKG"
        ;;
    *)
        say "APK $PKG already absent"
        ;;
esac

if [ -d "/data/nemesis/apps/$NPKG" ]; then
    rm -rf "/data/nemesis/apps/$NPKG"
    say "Removed /data/nemesis/apps/$NPKG"
fi

rm -f /data/local/tmp/home-launcher-install.apk /data/local/tmp/home-launcher-update.apk 2>/dev/null || true

if [ "$(getprop sys.boot_completed)" = 1 ]; then
    am start -a android.intent.action.MAIN -c android.intent.category.HOME \
        -n com.android.launcher3/com.android.launcher3.view.Launcher >/dev/null 2>&1 || true
    say "Restored stock home"
fi

sync
say "Recovery finished"
toast "HomeLauncher 제거 및 순정 홈 복구 완료"
exit 0
