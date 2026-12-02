# Camera Studio — Android Kliens APK

Ez a natív Android (Kotlin) projekt közvetlenül a helyi Wi-Fi hálózaton futó **Camera Studio** szerverhez csatlakozik.

## Beállított alapértékek
- **Szerver URL:** `https://192.168.1.66:3443/phone`
- **Automatikus csatlakozás indításkor:** BE
- **Helyi Wi-Fi (/24) automatikus szerverkeresés:** BE
- **Teljes képernyős kamera mód:** BE
- **Fehér gomb-szövegek (#FFFFFF):** BE
- **Önaláírt helyi LAN HTTPS tanúsítvány elfogadása:** BE

## APK fordítása (2 módszer)

### 1. Android Studio / Gradle CLI (helyi gépen)
1. Nyisd meg ezt a mappát az **Android Studio** programban (vagy telepítsd a JDK 17 + Android SDK Platform 34 csomagokat).
2. Várd meg a Gradle szinkronizálást, majd válaszd a **Build → Build Bundle(s) / APK(s) → Build APK(s)** menüpontot.
3. Parancssorból: `gradle assembleDebug`
4. A kész APK helye: `app/build/outputs/apk/debug/app-debug.apk`.

### 2. Felhőben telepítés nélkül (GitHub Actions)
1. Töltsd fel a kicsomagolt mappát egy új GitHub repository-ba.
2. A mellékelt `.github/workflows/build-apk.yml` automatikusan lefordítja az APK-t.
3. Az **Actions** fül alatt töltsd le a `camera-studio-phone-debug` nevű kész `.apk` fájlt!
