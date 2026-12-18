#!/system/bin/sh
# Standalone NEMESIS preinstall hook for HomeLauncher (digilog.home-launcher).
umask 077

# Stop any lingering HomeSwitcher daemon process before upgrade/install
ps 2>/dev/null | while read u pid ppid vsize rss wchan pc st name; do
    case "$name" in
        *home-switcher*|*HomeSwitcher*)
            kill "$pid" >/dev/null 2>&1 || true
            ;;
    esac
done

echo "HomeLauncher 설치 준비 완료 (NEMESIS 단독 실행)"
exit 0
