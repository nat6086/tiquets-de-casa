# Configurar Firebase i vincular dos mòbils

L'aplicació funciona sencera sense això. Només cal per compartir dades entre dos mòbils.
El pla Spark no demana cap mètode de pagament i inclou una quota gratuïta de Firestore (consulteu els límits vigents a https://firebase.google.com/pricing). Ho fa **una sola persona**.

## 1. Crear el projecte
1. A https://console.firebase.google.com, *Afegir projecte*. Desactiveu Analytics: no es fa servir.
2. *Authentication → Començar → Correu electrònic/contrasenya → Activar*.
3. *Firestore Database → Crear base de dades*, mode **producció**. Regió recomanada: `europe-southwest1` (Madrid).
4. A la pestanya *Regles*, substituïu-ho tot pel contingut de `firebase/firestore.rules` i premeu *Publicar*.
5. *Configuració del projecte → Afegir aplicació → Android*, amb el paquet `cat.tiquetsdecasa`. Baixeu `google-services.json`.

Recomanat (menys emmagatzematge): `cd firebase && npm install && npx firebase login && npx firebase deploy --only firestore --project EL_VOSTRE_PROJECTE`. Publica les regles i els índexs.

No cal tornar a compilar: el fitxer s'importa des de l'aplicació. No conté cap contrasenya; la protecció la donen les regles.

## 2. Primer mòbil: crear la casa
1. Passeu-hi `google-services.json`.
2. *Configuració → Casa compartida → Importar la configuració*.
3. Creeu un compte amb correu i contrasenya, i premeu *Crear la casa*.
4. *Convidar → Crear una invitació*. Surt un QR i un codi.

## 3. Segon mòbil: unir-s'hi
1. Instal·leu la **mateixa APK**.
2. *Configuració → Perfil*: trieu qui fa servir aquest mòbil.
3. *Casa compartida → Escanejar el QR*. El QR ja porta la configuració. Creeu un altre compte i premeu *Demanar l'entrada*.
4. Al primer mòbil, premeu *Actualitzar* i *Confirmar*.

Abans d'unir les dades, cada mòbil fa una còpia automàtica.

## Servei d'invitacions
No cal cap servidor ni Cloud Functions: ho garanteixen les regles de Firestore. La invitació caduca en 24 hores, es pot revocar, només la pot reclamar una persona i no dona accés fins que la creadora confirma. El codi curt escrit a mà només serveix si el segon mòbil ja té importat `google-services.json`; amb el QR no cal.

## Provar les regles
`cd firebase && npm install && npm test` (cal Java 21 i Node 22). També s'executen soles a GitHub Actions.
