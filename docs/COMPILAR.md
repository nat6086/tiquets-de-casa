# Obtenir l'APK

## Opció A. GitHub, sense instal·lar res

1. Creeu un repositori **privat** a github.com i pugeu-hi el contingut d'aquesta carpeta, inclosa la carpeta oculta `.github`. Amb git: `git init && git add . && git commit -m "2.0" && git branch -M main && git remote add origin URL && git push -u origin main`.
   Si el repositori és públic, *Crear la clau* no s'executa, perquè qualsevol la podria baixar.
2. **Feu això abans d'instal·lar res:** a la pestanya *Actions*, executeu una vegada **Crear la clau de signatura**. Descarregueu l'arxiu `clau-PRIVADA` i deseu-lo en un lloc segur.
3. A *Settings → Secrets and variables → Actions*, creeu dos secrets amb el contingut dels dos fitxers de text: `TDC_KEYSTORE_BASE64` i `TDC_STORE_PASSWORD`.
4. A *Actions → APK i proves → Run workflow*. En acabar, baixeu `TiquetsDeCasa-APK` i copieu l'`.apk` al mòbil.
5. Obriu-la al mòbil i accepteu la instal·lació des d'aquesta font.

**Per què cal la clau?** Android només actualitza una aplicació si la nova versió està signada amb la mateixa clau. Sense clau pròpia, cada compilació en tindria una de diferent i hauríeu de desinstal·lar (i perdre les dades) per actualitzar.

## Opció B. Android Studio

1. Instal·leu Android Studio i obriu aquesta carpeta (*Open*). La primera sincronització descarrega Gradle 8.10.2, l'SDK 35 i les biblioteques.
2. Proves: `./gradlew testDebugUnitTest` (a Windows, `gradlew.bat`).
3. *Build → Generate Signed App Bundle / APK → APK*. Creeu una clau, deseu-la i feu servir **sempre la mateixa**.
4. Per a una prova ràpida, connecteu el mòbil amb la depuració USB i premeu *Run*.

La primera compilació crea `app/schemas/…/1.json`. Afegiu-lo al repositori: cal per provar futures migracions.

Requisits: JDK 17, `minSdk` 26 (Android 8.0), `targetSdk` 35.
