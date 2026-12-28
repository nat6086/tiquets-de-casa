#!/bin/sh
# Publica les regles i els índexs al projecte tiquets-de-casa. Obre el navegador perquè inicieu la sessió amb Google.
cd "$(dirname "$0")" && npx --yes firebase-tools@13 login && npx --yes firebase-tools@13 deploy --only firestore --project tiquets-de-casa
