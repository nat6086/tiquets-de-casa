# Firebase: posar-ho en marxa

Projecte: `tiquets-de-casa`. Paquet: `cat.tiquetsdecasa`. Tot funciona amb el pla gratuït **Spark**: només es fan servir Authentication (correu i contrasenya) i Firestore. Sense Storage, sense Cloud Functions i sense targeta. Si se superés la quota gratuïta, la sincronització s'aturaria fins que es renovés, però l'aplicació continuaria funcionant al mòbil.

## 1. Publicar les regles (obligatori, una vegada)

Sense aquest pas la sincronització no funciona. Trieu una opció:

**A. Des del navegador**
1. Obriu https://console.firebase.google.com/project/tiquets-de-casa/firestore/rules
2. Esborreu-ho tot i enganxeu-hi el contingut de `firebase/firestore.rules`.
3. Premeu *Publicar*.

**B. Amb un script** (cal Node.js 20 o posterior): obriu `firebase/publicar.bat` a Windows, o `firebase/publicar.sh` a Mac i Linux. S'obre el navegador, inicieu la sessió i publica les regles i els índexs.

**Índexs:** no cal crear-ne cap; Firestore ja fa sol els que necessiten les consultes. `firestore.indexes.json` només evita indexar camps que no es consulten mai i estalvia espai. És opcional i només es publica amb l'opció B.

## 2. Configuració dins de l'aplicació

- Si l'APK s'ha compilat amb el vostre `google-services.json`, ja està: aneu al pas 3.
- Si no, al **primer mòbil**: *Configuració → Casa compartida → Importar la configuració* i trieu el fitxer. El segon la rep amb el QR.

Perquè l'APK la porti incorporada:
- **Android Studio:** el fitxer ha de ser a `app/google-services.json`.
- **GitHub:** *Settings → Secrets and variables → Actions → New repository secret*, amb el nom `TDC_GOOGLE_SERVICES` i tot el contingut del fitxer. Després, torneu a executar *APK i proves*.

El fitxer no conté contrasenyes ni claus privades: identifica el projecte, i qui protegeix les dades són les regles. Tot i així, no el pugeu a un repositori públic, perquè qualsevol podria crear comptes al vostre projecte i gastar-ne la quota.

## 3. Vincular els dos mòbils

1. **Primer mòbil:** *Casa compartida* → crear un compte → *Crear la casa*. Trieu si voleu compartir les dades que ja hi ha.
2. *Convidar → Crear una invitació*.
3. **Segon mòbil**, amb la mateixa APK: *Escanejar el QR* → crear **un altre** compte → *Demanar l'entrada*.
4. **Primer mòbil:** *Actualitzar → Confirmar*.

La invitació caduca en 24 hores, és d'un sol ús i es pot revocar. El codi curt escrit a mà només serveix si el segon mòbil ja té la configuració.

## Canviar de casa o desvincular-se

- **Desvincular** funciona sense connexió. El mòbil deixa de sincronitzar a l'instant i la baixa s'envia sola quan torna la xarxa, encara que es reiniciï.
- **Revocar un membre sense connexió** queda pendent i es mostra com a *Baixa pendent*. Fins que no s'enviï, aquella persona encara hi té accés.
- **La persona creadora** no es dona de baixa: pot tornar amb *Tornar a vincular*.
- **Dades d'una casa anterior:** en entrar en una altra, l'aplicació pregunta què fer-ne. Per defecte no passen: es treuen del mòbil i queden en una còpia automàtica. Una còpia d'una casa no es pot restaurar mentre s'està vinculat a una altra.

## Missatges habituals

| Missatge | Què vol dir |
|---|---|
| Firebase ha denegat l'accés | Les regles no estan publicades, o la invitació ja no és vigent |
| Ja no teniu accés a aquesta casa | Us han revocat; les dades del mòbil es conserven |
| Sense connexió | Tot queda desat i s'enviarà més tard |

## Proves

`cd firebase && npm install && npm test` (Java 21 i Node 20 o posterior). A GitHub s'executen soles, juntament amb la prova de dos mòbils.
