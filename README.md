# CJ 식자재 주문 — Android 앱 (APK)

웹 HTML 주문 목록(`씨제이프레시웨이_주문목록.html`)을 Android WebView 앱으로 감싼 프로젝트입니다.

- 패키지명: `com.victualing.cjorder`
- 앱 이름: **식자재·면세품 주문**
- minSdk 24 / targetSdk 34

## 포함 품목

| 공급사 | 출처 시트 |
|--------|-----------|
| 씨제이프레시웨이 | 식자재_씨제이프레시웨이 |
| 이스턴마린 | 면세품_이스턴마린 (DUTY 1) |
| 케이엠에스 | 면세품_케이엠에스 (DUTY 2) |
| 한스트레이딩 | 면세품_한스트레이딩 (DUTY 3) |

## 기능

| 웹 기능 | 앱 동작 |
|--------|--------|
| 공급사 칩 필터 | 전체 / 각 회사별 |
| 품목 체크 / 수량 / 합계 | 동일 (USD는 기준환율로 원화 환산 합계) |
| 임시저장(localStorage) | 앱 데이터에 자동 저장 |
| **내보내기** | ① 엑셀(CSV) / 이미지(PNG) 선택 → ② 공유·폴더저장·기본저장 |
| 메신저 공유 | 카카오톡·텔레그램·문자 등 시스템 공유 시트 |
| 원하는 폴더에 저장 | Android 문서 선택기로 위치·파일명 지정 |
| 작업 불러오기 | 시스템 파일 선택기 |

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
