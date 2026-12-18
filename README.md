# HomeLauncher (`digilog.home-launcher`)

Standalone custom homescreen launcher for Hyundai / Kia / Genesis **NEMESIS Gen5W** head units (Android 4.4.2 KitKat, **HMG-API not required**).  
**Author: `Digilog-ELM`** | https://blog.naver.com/wing0315

현대·기아·제네시스 **NEMESIS Gen5W** 헤드유닛용 커스텀 홈 화면 런처입니다. **HMG-API 없이 NEMESIS 단독으로 구동**됩니다. (**제작: `Digilog-ELM`**)

---

## Features / 주요 기능 (`v0.9.1`)

- **NEMESIS Standalone (No HMG-API)**: Runs directly via NEMESIS `[app.0]` (`Gen5WLauncher.apk`) + `[service.0]` (`home-switcher` root Dalvik daemon with integrated `EqLiveKeeper`) and direct runtime-resolved OEM Binder calls.
- **Multi-Vehicle Compatibility**: Supports ICE, HEV/PHEV, and EV vehicles on Gen5W head units.
- **Center Cluster Gauge (4 Styles × 3 Modes × 5 Accent Colors)**:
  - Swipe Left/Right: Sporty Ring / Dual Arc HUD / Classic Needle / Big Digital
  - Short Tap: Speed → RPM → Speed+RPM
  - Long-press: 5-color palette & Drive Mode color sync
- **HEV / Fuel Level Card**: Tap to switch between HEV energy/battery status and Fuel Level gauge (unified 5-state KR/EN labels).
- **Media, Live EQ & Vehicle Shortcuts**: Live media info, CarPlay/BT/USB EQ visualizer, app drawer, and quick vehicle controls.
- **KO / EN Localization**: Automatic OS language detection + long-press top-right language button to switch.
- **5-Layer Failsafe Recovery**: USB kill-switch (`REVERT_LAUNCHER.txt`), boot-strike breaker, cold-boot grace window, crash watchdog, deadman timer, and automatic stock home restoration on uninstall.

---

## Build (Linux)

Place your existing signing keystore at `Gen5W/Gen5WLauncher/keys/digilog-elm-app.p12` and pass `APPKS_PASS` (or `keys/keystore.pass`), then run:

```bash
cd Gen5W/Gen5WLauncher
bash scripts/build_linux.sh
```

> `keys/` and signing credentials are never committed to Git.

---

## 설치 파일 (`dist/`)

| 파일 | 용도 |
|---|---|
| `HomeLauncher-0.9.1-nemesis-usb.zip` | 설치용 USB |
| `HomeLauncher-0.9.1-nemesis-package.zip` | NEMESIS 패키지 스토어 등록용 (USB에 풀지 않음) |
| `HomeLauncher-0.9.1-recovery-usb.zip` | 비상 제거 및 순정 홈 복구용 USB |

- 기존 HMG-API 버전 홈런처(`gen5w-launcher` / `home-launcher`)가 설치되어 있다면 먼저 제거한 뒤 설치하세요.
- USB용 zip 2개는 압축을 풀어 FAT32/exFAT USB 최상위(루트)에 넣습니다. (두 zip은 `NEMESIS.data` 파일 이름이 겹치므로 같은 USB에 함께 넣지 마세요.)

## 업로드 기록

### 2026-12-18 — v0.9.1

- NEMESIS 단독 구동 (HMG-API 불필요, `home-switcher` + `EqLiveKeeper` 단일 서비스 통합)
- 온라인 테마 스토어 제거 및 앱 아이콘 적용
- 중앙 4종 계기판, HEV/연료 카드, 미디어·실시간 EQ, 차량 제어 숏컷, 한국어/영어 자동·수동 전환
- 기존 HMG-API 버전 동시 설치 차단(`depends="!hmgapi.gen5w-launcher,!hmgapi.home-launcher"`)

| 파일 | 크기 | SHA-256 |
|---|---|---|
| `HomeLauncher-0.9.1-nemesis-package.zip` | 496,650 B | `31d095c12cfaab085c5f2a90dcc9f627186f14b4b8e1bd4aae1f2218b3fcedd8` |
| `HomeLauncher-0.9.1-nemesis-usb.zip` | 498,966 B | `726c5c12759dcac499b1edda0485dd4a60a0d6a150f5d955a5f26b7239d4d94b` |
| `HomeLauncher-0.9.1-recovery-usb.zip` | 1,793 B | `76d9fb214d44374069b1a967b6fb70ca7745d90503663d4d030867d7c9db3fbc` |
