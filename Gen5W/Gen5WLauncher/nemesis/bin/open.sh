#!/system/bin/sh
# Opens HomeLauncher (runs as root).
[ "$(getprop sys.boot_completed)" = 1 ] || { echo "안드로이드 부팅이 완료된 뒤 다시 시도해 주세요."; exit 1; }
PKG="com.gen5w.launcher"
case "$(pm path "$PKG" 2>/dev/null)" in
    package:*) ;;
    *)
        echo "HomeLauncher 앱이 아직 설치되지 않았습니다."
        exit 1 ;;
esac
out="$(am start -a android.intent.action.MAIN -n "$PKG/.MainActivity" 2>&1)" || {
    echo "HomeLauncher 실행 실패: $out"
    exit 1
}
case "$out" in
    *Error:*|*Exception*)
        echo "HomeLauncher 실행 실패: $out"
        exit 1 ;;
esac
echo "HomeLauncher를 실행했습니다."
exit 0
