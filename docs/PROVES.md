# Informe de proves (28/12/2026)

## Executat i superat (versió 2.2.1)
| Què | Resultat |
|---|---|
| Proves de lògica (`CoreTest`, `SyncTest`) | 47 de 47 |
| Lectura de llistes, dies i combinació (`TemplateImportTest`) | 12 de 12 |
| Repositori amb Room i SQLite (`RepoRoomTest`, Robolectric) | 6 de 6 |
| Regles de Firestore a l'emulador (`rules.test.js`) | 13 de 13 |
| Dos mòbils contra l'emulador de Firebase (`SyncDeviceTest`) | 4 de 4 |
| Aplicació oberta en un emulador d'Android 14 (`AppSmokeTest`) | 2 de 2 |
| PDF per dies, amb text i escanejat, llegits a l'emulador (`ImportDeviceTest`) | 2 de 2 |

`SyncDeviceTest` fa servir el codi real de l'aplicació, dues bases de dades Room, dos comptes, les regles reals i el mode avió de l'emulador. Comprova: invitació amb QR generat i llegit, confirmació, un sol ús, revocació, edicions simultànies, tiquet duplicat, feina sense connexió, desvinculació i revocació sense connexió, aïllament entre cases, bloqueig de còpies d'una altra casa i retorn de la creadora.

`AppSmokeTest` passa per les cinc seccions i tots els apartats de configuració, desa una despesa i comprova que hi és després de recrear la pantalla.

A més, s'ha llegit el PDF real de set dies (203 productes): la suma dels dies dona exactament la quantitat setmanal en 44 dels 56 productes, i la resta difereix perquè els dos documents ho expressen diferent (21 ous necessaris i 24 per comprar, 1 manat i 15 g…).

Un tiquet real de Mercadona (66,07 €, 26 línies, paper arrugat) transcrit de la fotografia surt quadrat i sense línies dubtoses. La fotografia no s'ha tornat a llegir amb l'OCR del mòbil després de la correcció.

## NO provat
- El projecte real `tiquets-de-casa`: les proves fan servir l'emulador oficial, no els vostres servidors.
- Dos telèfons físics: les proves simulen els dos mòbils dins d'un mateix emulador.
- La càmera (tiquets i QR), l'OCR, la veu, les notificacions, TalkBack, la lletra gran i les tauletes. Ningú no ha revisat visualment les pantalles.
- **Tiquets reals** d'altres establiments.
- L'enviament en segon pla amb l'aplicació tancada (WorkManager).

## Les 30 proves demanades
| Núm. | Estat | On |
|---|---|---|
| 1–6 despeses, tiquets, descomptes, devolucions, duplicats | Superades | CoreTest |
| 7–10 unitats, preus i reducció d'envasos | Superades | CoreTest |
| 11–14 pressupost, ritme, mesos i mitjanes | Superades | CoreTest |
| 15–17 despeses formiga | Superades | CoreTest |
| 18–21 plantilles, supermercats, productes sense preu | Superades | CoreTest |
| 22 sense internet | Superada en mode avió, a l'emulador | SyncTest, RepoCases |
| 23 tancar i reobrir | Superada amb Room | RepoCases |
| 24–26 dos usuaris, edicions simultànies, mateix tiquet | Superades contra l'emulador de Firebase | SyncTest, SyncDeviceTest |
| 27 restaurar còpia | Superada amb Room | SyncTest, RepoCases |
| 28 gràfiques i dades | Superada (430 despeses aleatòries) | CoreTest |
| 29 aïllament entre famílies | Superada a l'emulador | rules.test.js |
| 30 actualitzar conserva les dades | Superada per a les dades inicials i el format; encara no hi ha cap migració per provar (versió 1 de l'esquema) | RepoCases, SyncTest |

## Primera prova en un mòbil
1. Instal·lar, obrir en mode avió i crear una despesa. Tancar, reiniciar i comprovar que hi és.
2. Escanejar cinc tiquets reals de cada supermercat habitual i anotar què falla.
3. Carregar la plantilla setmanal, marcar productes i finalitzar.
4. Crear una còpia, eliminar una despesa i restaurar.
5. Provar el mode fosc i la lletra al màxim.
6. Vincular el segon mòbil; editar tots dos en mode avió i reconnectar.
