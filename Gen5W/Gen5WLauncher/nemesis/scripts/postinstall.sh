#!/system/bin/sh
# Standalone NEMESIS postinstall hook for HomeLauncher (digilog.home-launcher).
umask 077

PKG="com.gen5w.launcher"
DIR="/data/nemesis/apps/digilog.home-launcher"
[ -d "$DIR" ] || DIR="$PWD"
APK="$DIR/app/Gen5WLauncher.apk"

chmod 0755 "$DIR/bin/run-svc.sh" 2>/dev/null || true
chmod 0755 "$DIR/bin/open.sh" 2>/dev/null || true

toast() {
    [ "$(getprop sys.boot_completed)" = 1 ] || return 0
    am broadcast -a com.hkmc.intent.action.TOAST \
        -e com.hkmc.intent.extra.TOAST_MESSAGE "$1" \
        --ez com.hkmc.intent.extra.TOAST_POPUPSHOWING true >/dev/null 2>&1 || true
}

# Fallback APK install if NEMESIS [app.0] did not already install it
case "$(pm path "$PKG" 2>/dev/null)" in
    package:*) ;;
    *)
        if [ -f "$APK" ]; then
            TMP="/data/local/tmp/home-launcher-install.apk"
            cp "$APK" "$TMP" 2>/dev/null && chmod 0644 "$TMP" 2>/dev/null
            WAS_BOOT="$(getprop sys.boot_completed)"
            [ "$WAS_BOOT" = 1 ] && setprop sys.boot_completed 0
            pm install -r "$TMP" >/dev/null 2>&1 || true
            [ "$WAS_BOOT" = 1 ] && setprop sys.boot_completed 1
            rm -f "$TMP" 2>/dev/null || true
        fi
        ;;
esac

echo "HomeLauncher v0.9.1 설치 완료"
echo "백그라운드 서비스(home-switcher) 등록 완료"
echo "헤드유닛 재부팅 후 물리 HOME 버튼을 눌러 HomeLauncher를 기본 홈으로 선택하세요."
toast "HomeLauncher 설치 완료 — 재부팅 후 HOME 버튼으로 홈 앱을 선택하세요"
exit 0
