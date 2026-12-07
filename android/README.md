# Galaga - 안드로이드 앱 (자바)

웹 버전(`static/game.js`)과 같은 규칙을 자바로 옮긴 안드로이드 앱입니다.

- `app/src/main/java/com/galaga/GameLogic.java` : 게임 규칙 (안드로이드 의존 없음)
- `app/src/main/java/com/galaga/GameView.java` : 화면 그리기와 터치 조작
- `app/src/main/java/com/galaga/MainActivity.java` : 실행 화면
- `test/run-tests.sh` : 게임 규칙 테스트 (안드로이드 SDK 없이 실행)

## 조작
- 왼쪽 **조이스틱**으로 이동. 탄은 자동 발사.
- 오른쪽 아래 **🚀 미사일**(누르고 있는 동안), **💣 폭탄**(누를 때 1회).
- 게임 오버 후 **다시하기**, **점수 등록**(최고 점수 서버에 저장).

## APK 받기
이 저장소에 push하면 GitHub Actions(`.github/workflows/android.yml`)가 APK를 만듭니다.
GitHub 저장소의 **Actions** 탭 → 최근 실행 → **Artifacts**의 `galaga-debug-apk`를 내려받아 설치하세요.
(휴대폰에서 "알 수 없는 앱 설치"를 허용해야 합니다.)

## 로컬에서 빌드하기 (Android Studio)
Android Studio에서 `android/` 폴더를 열고 ▶ Run을 누르면 됩니다.

## 규칙 테스트
```bash
./android/test/run-tests.sh
```
