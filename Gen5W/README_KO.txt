Gen5W 런처 MQ4 하이브리드 수정판 - 빌드 키트
==============================================

기반: Gen5WLauncher v0.4.9 (공식 릴리스, MIT 라이선스)
      HMG-API 참조 소스 e5e999b (v0.4.9 릴리스 당시 버전, 빌드에만 사용)

[수정 내용]
 1. 하이브리드 값 추가 (테마 데이터 키)
      hev.mode           에너지 흐름 모드 번호 (1, 2, 5, 6, 8, 9, 10 등)
      hev.mode_text      모드 이름 (대기 모드 / 전기 모터 주행 / 하이브리드 주행 /
                         엔진 주행 / 충전 중 / 엔진 브레이크, 순정 화면과 같은 문구)
      hev.mode_name      모드 영문 이름 (idle / ev / hybrid / engine / charging / engine_brake)
      hev.battery_level  하이브리드 배터리 칸 수 (순정 분할화면과 같은 값)
      hev.ev_usage       EV 사용 비율
      hev.avg_fuel       평균 연비 (예: 8.2)
 2. 재생 중인 미디어 정보 (순정 앱의 홈 위젯 방송을 수신)
      media.now          지금 재생 중 (곡 제목, 라디오는 방송국 이름)
      media.title / media.artist / media.album
      media.station / media.freq   라디오 방송국, 주파수
      media.source       bt / usb / radio
 3. 버튼 누를 때 "삐삑" 두 번 울리던 문제 수정
      -> 테마의 soundMode 를 "system" 으로 바꾸면 "삑" 한 번 울립니다.
         ("off" 로 두면 이제 소리가 나지 않습니다.)
 변경된 코드는 patches 폴더에서 확인할 수 있습니다.

[준비물]
 - 윈도우 PC, 인터넷 연결, 여유 공간 약 1GB
 - framework-res.apk: 차에서 가져온 파일이 Gen5WLauncher\oem 에 이미 들어 있습니다.
 - 비상 복구 USB (빈 REVERT_LAUNCHER.txt 파일만 들어 있는 USB)

[빌드 순서]
 1. 이 폴더를 C:\Gen5W 에 풉니다.
    -> C:\Gen5W\Gen5WLauncher, C:\Gen5W\HMG-API, C:\Gen5W\2_build.bat ...
    (경로에 한글이나 공백이 없어야 빌드 도구가 문제없이 동작합니다.)

 2. 1_setup-tools.bat 을 더블클릭합니다.
    - Android SDK 라이선스 동의 질문에 y 를 입력합니다.
    - JDK 11 과 Android 빌드 도구(약 300MB)를 내려받아
      C:\Gen5W\Gen5WLauncher\.build-tools 에만 설치합니다. (시스템 설치 없음)
    - 마지막에 "SETUP OK" 가 나오면 성공입니다.

 3. (이미 완료) Gen5WLauncher\oem\framework-res.apk 가 들어 있는지만 확인합니다.

 4. 2_build.bat 을 더블클릭합니다.
    - 마지막에 "BUILD SUCCEEDED" 가 나오면 성공입니다.
    - 결과: C:\Gen5W\Gen5WLauncher\dist\gen5w-launcher-0.4.9-nemesis.zip
    - 오류가 나면 창의 마지막 30줄 정도를 사진이나 복사로 Claude 에게 보내 주세요.

 5. C:\Gen5W\Gen5WLauncher\keys 폴더를 따로 백업합니다. (중요)
    - 이 빌드의 서명 키입니다. 나중에 수정판을 업데이트할 때 같은 키가 있어야
      기존 설치 위에 덮어쓸 수 있습니다.

[차에 설치]
 * 직접 빌드한 런처는 원래 개발자 것과 서명이 달라서, 원래 런처를 먼저 지워야 합니다.
   설치했던 테마와 런처 설정은 초기화됩니다. (테마는 USB에서 다시 넣으면 됩니다.)
 1. 비상 복구 USB를 준비해 둡니다.
 2. NEMESIS Manager > My Packages 에서 Gen5W Theme Launcher (gen5w-launcher) 를
    삭제(Uninstall)합니다.
 3. gen5w-launcher-0.4.9-nemesis.zip 을 빈 USB 맨 위 폴더에 압축을 풉니다.
    (NEMESIS.data 와 packages 폴더가 USB 맨 위에 있어야 합니다.)
 4. P단에서 USB를 꽂고 NEMESIS 설치 팝업에서 Yes 를 누릅니다.
    - HMG-API 가 "신뢰 목록에 없는 제작자" 경고를 보여줄 수 있습니다.
      직접 빌드한 것이라 정상이며, 설치를 계속하면 됩니다.
 5. 홈 버튼을 눌러 Gen5W Home 을 선택합니다.
 6. 테마 USB(Gen5WLauncher\pack)로 테마를 다시 넣습니다.

[문제가 생기면]
 - REVERT_LAUNCHER.txt USB를 꽂으면 순정 홈으로 돌아갑니다.
 - 원래 공식 런처로 돌아가려면: 이 수정판을 NEMESIS Manager에서 삭제한 뒤
   공식 Gen5WLauncher-v0.4.9-Car-USB-Installer.zip 으로 다시 설치합니다.
