# Clau de signatura permanent

Android només instal·la una actualització a sobre si està signada amb la mateixa clau que la versió instal·lada. Per això n'hi ha una de sola per a tota la vida de l'aplicació. L'empremta pública és a `app/certificat.sha256` i cada compilació la comprova; la clau privada **no és ni ha de ser mai** al repositori.

## Posar-la a GitHub (una vegada)
*Settings → Secrets and variables → Actions → New repository secret*:

| Nom | Contingut |
|---|---|
| `TDC_KEYSTORE_BASE64` | tot el fitxer `TDC_KEYSTORE_BASE64.txt` |
| `TDC_STORE_PASSWORD` | tot el fitxer `TDC_STORE_PASSWORD.txt` |

GitHub els desa xifrats i no els torna a mostrar. Funciona igual amb el repositori públic: qui el visita no els pot llegir. Sí que els podria fer servir qualsevol persona amb permís d'escriptura, així que no convideu ningú en qui no confieu i activeu la verificació en dos passos.

Després: *Actions → APK i proves → Run workflow*. Si acaba bé, l'artefacte es diu `TiquetsDeCasa-APK` i el registre diu «SIGNADA AMB LA CLAU PERMANENT». Sense els secrets es diu `TEMPORAL-no-installar`.

## Guardar-la
- `tdc.jks`: dues còpies en llocs diferents.
- La contrasenya: en un gestor de contrasenyes, a part del fitxer.
- Els secrets de GitHub **no són una còpia**: no es poden recuperar.
- Una vegada l'any, comproveu que encara la podeu obrir: `keytool -list -keystore tdc.jks`.

**Si es perd**, no es pot actualitzar mai més a sobre: caldrà una còpia de dades, desinstal·lar i una clau nova. **Si algú la roba**, creeu-ne una altra, actualitzeu `certificat.sha256` i els secrets, i torneu a instal·lar.

## Versions següents
Pugeu sempre `versionCode` a `app/build.gradle.kts`. Android rebutja una versió amb un número més baix.

## Android Studio
Copieu la clau a `keystore/tdc.jks` (Git la ignora) i definiu la variable d'entorn `TDC_STORE_PASSWORD` abans de compilar.
