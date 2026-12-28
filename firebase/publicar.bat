@echo off
rem Publica les regles i els indexs al projecte tiquets-de-casa.
cd /d "%~dp0"
call npx --yes firebase-tools@13 login && call npx --yes firebase-tools@13 deploy --only firestore --project tiquets-de-casa
pause
