# Actualitzar sense perdre dades

1. Feu una còpia de seguretat.
2. Instal·leu la nova APK **a sobre** de l'antiga, sense desinstal·lar. Ha d'estar signada amb la mateixa clau (vegeu COMPILAR.md).
3. Si Android diu que la signatura no coincideix, atureu-vos: feu una còpia, desinstal·leu, instal·leu i restaureu.

Actualitzeu tots dos mòbils: un de desactualitzat continua sincronitzant, però ignora els camps nous.

## Per a qui programi
- Pugeu `versionCode` a cada versió.
- Si canvia una entitat, pugeu `version` a `Db.kt` i afegiu una `Migration` a `MIGRATIONS`. No hi ha migració destructiva: si en falta una, l'aplicació no obre, però no esborra res.
- Els camps nous han de tenir valor per defecte: així es poden llegir còpies antigues i registres d'altres mòbils.
- Si canvia el format de còpia, pugeu `Backup.VERSION` i afegiu el pas a `migrations`.
- Les dades inicials (`Seeds.kt`) només s'insereixen si no han existit mai. No sobreescriuen plantilles editades ni recuperen les eliminades.
