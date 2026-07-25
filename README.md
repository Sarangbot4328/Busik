# CJ 식자재 주문 — Android 앱 (APK)

웹 HTML 주문 목록(`씨제이프레시웨이_주문목록.html`)을 Android WebView 앱으로 감싼 프로젝트입니다.

- 패키지명: `com.victualing.cjorder`
- 앱 이름: **CJ식자재 주문**
- minSdk 24 / targetSdk 34

## 기능

| 웹 기능 | 앱 동작 |
|--------|--------|
| 품목 체크 / 수량 / 합계 | 동일 |
| 임시저장(localStorage) | 앱 데이터에 자동 저장 |
| CSV / 작업 JSON 내보내기 | **다운로드** 폴더에 저장 + 토스트 알림 |
| 작업 불러오기 | 시스템 파일 선택기 |
| 인쇄 | 기기 인쇄/공유에 따라 제한될 수 있음 |

## GitHub에 올려 APK 만들기 (권장)

### A. 전체 폴더(부식 단가표)를 저장소로 올리는 경우

1. 이 폴더 전체를 GitHub 저장소에 push  
2. **Actions** 탭에서 `Build APK` 워크플로 실행 (push 시 자동 또는 `Run workflow`)  
3. 완료 후 **Artifacts** 에서 `CJ식자재주문-debug` APK 다운로드  

워크플로 파일: `/.github/workflows/build-apk.yml`

### B. `APK` 폴더만 저장소 루트로 올리는 경우

1. `APK` 내용만 새 저장소에 push  
2. 반드시 `app/src/main/assets/www/index.html` 이 포함되어 있어야 함  
   (아래 sync 후 commit)  
3. `APK/.github/workflows/build-apk.yml` 이 동작  

```bash
# 웹 HTML을 앱 자산으로 복사
python sync_web.py
git add app/src/main/assets/www/index.html
git commit -m "Update web assets"
git push
```

## 로컬 빌드 (PC에 Android Studio / JDK 있을 때)

1. [Android Studio](https://developer.android.com/studio) 설치  
2. `APK` 폴더를 Open  
3. HTML 갱신 시:

```bash
python sync_web.py
```

4. Build → Build Bundle(s) / APK(s) → Build APK(s)  
   또는

```bash
./gradlew assembleDebug
```

출력 위치:

```
app/build/outputs/apk/debug/app-debug.apk
```

## 웹 페이지 수정 후 앱 반영

상위 폴더의 `씨제이프레시웨이_주문목록.html` 을 수정했다면:

```bash
cd APK
python sync_web.py
```

그 다음 GitHub에 push 하면 Actions가 새 APK를 만듭니다.

## 서명된 배포(Release) APK

현재 워크플로는 **디버그 APK**를 만듭니다 (설치·테스트용).  
스토어/정식 배포용 서명 APK는 keystore를 GitHub Secrets에 넣고 `assembleRelease` 로 확장하면 됩니다.

## 폴더 구조

```
APK/
  app/src/main/
    assets/www/index.html   ← 실제 주문 UI
    java/.../MainActivity.kt
    AndroidManifest.xml
  .github/workflows/build-apk.yml
  sync_web.py
  README.md
```
