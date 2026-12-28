# Obtenir l'APK

## Opció A. GitHub, sense instal·lar res

1. Creeu un repositori a github.com i pugeu-hi el contingut d'aquesta carpeta, inclosa la carpeta oculta `.github`, però **no** `app/google-services.json` si és públic.
2. Afegiu-hi els dos secrets de la clau: [SIGNATURA.md](SIGNATURA.md).
3. *Actions → APK i proves → Run workflow*. En acabar, baixeu `TiquetsDeCasa-APK`.
4. Opcional: *Actions → Publicar la versio → Run workflow* la deixa amb un enllaç directe a l'`.apk`.

## Opció B. Android Studio

1. Instal·leu Android Studio i obriu aquesta carpeta (*Open*). La primera sincronització descarrega Gradle 8.10.2, l'SDK 35 i les biblioteques.
2. Proves: `./gradlew testDebugUnitTest` (a Windows, `gradlew.bat`).
3. *Build → Generate Signed App Bundle / APK → APK*, amb la clau permanent `tdc.jks` (àlies `tdc`).
4. Per a una prova ràpida, connecteu el mòbil amb la depuració USB i premeu *Run*.

La primera compilació crea `app/schemas/…/1.json`. Afegiu-lo al repositori: cal per provar futures migracions.

Requisits: JDK 17, `minSdk` 26 (Android 8.0), `targetSdk` 35.
