# Gen5W 테마 런처 — 쏘렌토 MQ4 하이브리드 수정판

현대·기아 Gen5W 와이드 내비(1920×720)용 홈 화면 런처 **Gen5WLauncher**를 쏘렌토 MQ4 하이브리드에 맞게 고친 버전입니다.
개인 작업 보관용 **비공개 저장소**입니다.

- 기반: Gen5WLauncher v0.4.9 공식 릴리스 (MIT 라이선스, 원본 저작권 표시는 `Gen5W/Gen5WLauncher/LICENSE`)
- 현재 모드 버전: 0.4.15 (`Gen5W/Gen5WLauncher/mod/mod.json`)
- 필요 환경: 차량에 [NEMESIS](https://github.com/xwtk/hmg_nemesis) + HMG-API 1.0.2 이상 설치

## 이 수정판에서 바뀐 것

1. **하이브리드 정보 표시** — 테마에서 `hev.mode`, `hev.mode_text`(대기/전기 주행/하이브리드 주행/엔진 주행/충전 중/엔진 브레이크), `hev.battery_level`, `hev.ev_usage`, `hev.avg_fuel` 값을 쓸 수 있습니다.
2. **재생 중인 곡 정보** — `media.now`, `media.title`, `media.artist`, `media.album`, `media.station`, `media.freq`, `media.source`
3. **버튼 소리 "삐삑" 두 번 울리던 문제 수정** — 테마의 `soundMode`를 `system`으로 두면 한 번만 울립니다.

자세한 설명은 [`Gen5W/README_KO.txt`](Gen5W/README_KO.txt)에 있습니다.

## 폴더 구성

PC의 작업 폴더(`Desktop\Aiwork\nemesis`)와 같은 구조입니다.

```
BUILD_GEN5W.bat            원클릭 빌드 (키트 압축 해제 → 서명 키 복사 → 빌드)
Gen5W/
  README_KO.txt            빌드·설치 안내 (한국어)
  1_setup-tools.bat        빌드 도구(JDK, Android SDK) 내려받기
  2_build.bat              빌드 실행
  Gen5WLauncher/
    app/                   런처 앱 (화면, 테마 렌더러, 테마 스토어)
    svc/                   차량 데이터를 읽는 백그라운드 서비스
    shared/                앱과 서비스가 같이 쓰는 코드
    mod/                   HMG-API 모드 설정 (mod.json)
    studio/                윈도우용 테마 편집기 (Gen5W Studio)
    scripts/, tools/       빌드 스크립트
    tests/                 테스트
```

## 저장소에 일부러 넣지 않은 것

| 빠진 것 | 이유 | 어디에 보관 |
|---|---|---|
| `keys/` 서명 키 | 유출되면 다른 사람이 내 런처인 척 업데이트를 만들 수 있음. 잃어버리면 기존 설치 위에 업데이트 불가 | PC의 `nemesis\keys` 폴더 + 별도 USB 백업 |
| `oem/framework-res.apk` | 차에서 가져온 순정 파일 (현대·기아 저작물) | PC 작업 폴더 |
| `Gen5W/HMG-API/` | 다른 프로젝트 원본. 빌드 때만 참조 | [Open-HMG/HMG-API](https://github.com/Open-HMG/HMG-API) 커밋 `e5e999b` |
| `build/`, `dist/`, `*.zip` | 빌드하면 다시 생기는 결과물 | 필요하면 GitHub Releases에 따로 올리기 |
| `.build-tools/` | 내려받는 빌드 도구 (약 300MB) | `1_setup-tools.bat`로 다시 설치 |

## 새 PC에서 다시 빌드하려면

1. 이 저장소를 내려받습니다. (GitHub 화면의 **Code → Download ZIP**)
2. `Gen5W/HMG-API/`에 HMG-API 커밋 `e5e999b`를 넣습니다.
3. `Gen5W/Gen5WLauncher/oem/framework-res.apk`를 넣습니다.
4. 백업해 둔 서명 키를 `keys/`에 넣습니다.
5. `Gen5W/1_setup-tools.bat` → `Gen5W/2_build.bat` 순서로 실행합니다.

> 경로에 한글이나 공백이 있으면 빌드 도구가 실패할 수 있어서, 빌드 스크립트가 빈 드라이브 문자(W: 등)로 연결해서 빌드합니다.

## 주의

원본 Gen5WLauncher는 AI로 만든 프로젝트이고 보증이 없습니다. 차에 설치하기 전에 비상 복구 USB(`REVERT_LAUNCHER.txt`만 들어 있는 USB)를 꼭 준비하세요.
