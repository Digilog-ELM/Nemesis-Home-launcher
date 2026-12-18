==============================================================
  홈런처 (HomeLauncher v0.9.1) 설치 및 사용 안내
  지원 환경: 현대·기아·제네시스 NEMESIS Gen5W 헤드유닛
  제작: Digilog-ELM | https://blog.naver.com/wing0315
==============================================================

[지원 환경]
- 현대·기아·제네시스 Gen5W 헤드유닛 (Android 4.4.2, NEMESIS 설치 차량)
- HMG-API 없이 NEMESIS 단독으로 구동됩니다.
- 내연기관(ICE), 하이브리드(HEV/PHEV), 전기차(EV) 전 차종 대응

[설치 전 주의사항]
- 기존 HMG-API 버전의 홈런처(gen5w-launcher / home-launcher)가 설치되어 있다면
  NEMESIS Manager -> My Packages 에서 기존 버전을 먼저 삭제한 뒤 설치하세요.
- 비상 복구용으로 함께 제공되는 recovery USB 또는 빈 USB 루트에
  `REVERT_LAUNCHER.txt` 파일을 두면 언제든 순정 홈으로 복구할 수 있습니다.

[USB 설치 방법]
1. FAT32 또는 exFAT로 포맷된 USB 최상위(루트)에
   NEMESIS.data 파일과 packages 폴더를 그대로 복사합니다.
   (USB에는 한 번에 하나의 NEMESIS 패키지만 넣어 주세요.)
2. 차량 시동 후 부팅이 완료되면 USB를 꽂고
   화면에 뜨는 NEMESIS 설치 확인을 눌러 설치합니다.
3. 설치 완료 후 헤드유닛을 1회 재부팅한 뒤 물리 HOME 버튼을 누르면
   홈 앱 선택 창에서 홈런처(HomeLauncher)를 기본 홈으로 선택할 수 있습니다.

[주요 기능 (v0.9.1 단독판)]
- NEMESIS 단독 구동 (HMG-API 불필요, 테마 스토어 제거)
- 중앙 계기판 4종 (스포티 링 / 듀얼 아크 HUD / 클래식 니들 / 빅 디지털):
    * 좌/우 스와이프: 디자인 전환
    * 짧은 탭: 속도 -> RPM -> 속도+RPM 전환
    * 길게 누르기: 5색 팔레트 및 주행모드 색 자동 연동
- 하단 HEV / 연료 게이지 카드 (탭으로 전환, 5종 HEV 상태 국/영문 통일)
- 미디어 재생 정보, 실시간 EQ(CarPlay/BT/USB), 차량 제어 숏컷
- 다국어(한국어/영어) OS 언어 자동 감지 + 우측 상단 언어 버튼 길게 눌러 전환
- 5단계 안전 복구 내장 (USB 킬스위치, 부팅 스트라이크, 크래시 감시 등)

[제거 방법]
- NEMESIS Manager -> My Packages -> HomeLauncher 선택 -> 제거(Uninstall)
- 제거 시 자동으로 순정 홈 화면으로 복구됩니다.
- 개발자 블로그: https://blog.naver.com/wing0315
