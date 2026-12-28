# Informe de proves (28/12/2026)

## Executat i superat
| Què | Resultat |
|---|---|
| Proves de lògica (`CoreTest`, `SyncTest`) | **44 de 44** |
| Repositori real `Repo.kt` amb una base de dades **en memòria** (`RepoCases`) | **6 de 6** |
| Comprovació de tipus de tot el codi Android | **0 errors** |
| Excel generat, obert amb LibreOffice i openpyxl | Correcte |
| QR d'invitació codificat i descodificat amb ZXing 3.5.3 | Correcte |

La comprovació de tipus s'ha fet amb el compilador Kotlin 2.0.21 i el connector de Compose, contra el codi font oficial de Compose 1.7, AndroidX, Firestore, ZXing i PDFBox, i les signatures públiques d'Android. ML Kit i Firebase Auth no publiquen el codi: les seves signatures s'han escrit a mà. No equival a compilar l'APK: no comprova Gradle, el codi que genera Room, els recursos ni l'execució.

## NO executat
- Compilació de l'APK i instal·lació. Google Maven i Maven Central estaven bloquejats.
- Room amb SQLite real (`RepoRoomTest`, 6 proves). Escrites; s'executen amb Gradle.
- Regles de Firestore (`firebase/rules.test.js`, 10 proves). Escrites; l'emulador no s'ha pogut descarregar.
- Cap pantalla no s'ha vist en marxa: disseny, càmera, OCR, veu, notificacions, PDF, TalkBack, lletra gran i tauletes.
- Sincronització entre dos mòbils reals.
- **Tiquets reals.** El lector s'ha provat amb textos escrits a mà que imiten el format de Mercadona, Lidl, Bonpreu, Consum, una gasolinera, un restaurant i un basar.

## Les 30 proves demanades
| Núm. | Estat | On |
|---|---|---|
| 1–6 despeses, tiquets, descomptes, devolucions, duplicats | Superades | CoreTest |
| 7–10 unitats, preus i reducció d'envasos | Superades | CoreTest |
| 11–14 pressupost, ritme, mesos i mitjanes | Superades | CoreTest |
| 15–17 despeses formiga | Superades | CoreTest |
| 18–21 plantilles, supermercats, productes sense preu | Superades | CoreTest |
| 22 sense internet | Lògica i cua superades; falta el mòbil | SyncTest, RepoCases |
| 23 tancar i reobrir | Superada en memòria; **pendent amb Room** | RepoCases |
| 24–26 dos usuaris, edicions simultànies, mateix tiquet | Superades amb servidor simulat; **pendent amb Firebase** | SyncTest, RepoCases |
| 27 restaurar còpia | Superada en memòria; pendent amb Room | SyncTest, RepoCases |
| 28 gràfiques i dades | Superada (430 despeses aleatòries) | CoreTest |
| 29 aïllament entre famílies | **Pendent**: escrita, no executada | rules.test.js |
| 30 actualitzar conserva les dades | Dades inicials i format superats; **pendent amb Room** (encara no hi ha cap migració perquè és la versió 1 de l'esquema) | RepoCases, SyncTest |

## Primera prova en un mòbil
1. Instal·lar, obrir en mode avió i crear una despesa. Tancar, reiniciar i comprovar que hi és.
2. Escanejar cinc tiquets reals de cada supermercat habitual i anotar què falla.
3. Carregar la plantilla setmanal, marcar productes i finalitzar.
4. Crear una còpia, eliminar una despesa i restaurar.
5. Provar el mode fosc i la lletra al màxim.
6. Vincular el segon mòbil; editar tots dos en mode avió i reconnectar.
