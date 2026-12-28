# Informe de proves (28/12/2026)

## Executat i superat
| Què | Resultat |
|---|---|
| Compilació de l'APK (GitHub Actions, execució 52322414785) | Correcta |
| Proves de lògica (`CoreTest`, `SyncTest`) | 44 de 44 |
| Repositori amb Room i SQLite (`RepoRoomTest`, Robolectric) | 6 de 6 |
| Regles de Firestore a l'emulador (`rules.test.js`) | 10 de 10 |
| Excel obert amb LibreOffice i openpyxl; QR d'invitació codificat i descodificat | Correcte |

## NO provat
- Cap pantalla en un mòbil: disseny, càmera, OCR, veu, notificacions, PDF, TalkBack, lletra gran i tauletes.
- Sincronització entre dos mòbils reals amb Firebase.
- **Tiquets reals.** El lector s'ha provat amb textos escrits a mà que imiten el format de diversos establiments.

## Les 30 proves demanades
| Núm. | Estat | On |
|---|---|---|
| 1–6 despeses, tiquets, descomptes, devolucions, duplicats | Superades | CoreTest |
| 7–10 unitats, preus i reducció d'envasos | Superades | CoreTest |
| 11–14 pressupost, ritme, mesos i mitjanes | Superades | CoreTest |
| 15–17 despeses formiga | Superades | CoreTest |
| 18–21 plantilles, supermercats, productes sense preu | Superades | CoreTest |
| 22 sense internet | Superada; falta el mòbil | SyncTest, RepoCases |
| 23 tancar i reobrir | Superada amb Room | RepoCases |
| 24–26 dos usuaris, edicions simultànies, mateix tiquet | Superades amb servidor simulat; pendent amb dos mòbils | SyncTest, RepoCases |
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
