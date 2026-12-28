# Progrés

## Fet
- [x] Fase 1. Arquitectura, base de dades, navegació, disseny, categories, pressupostos, despeses manuals
- [x] Fase 2. Compra, plantilles, compres pendents, preus
- [x] Fase 3. OCR, PDF, revisió, descomptes, duplicats
- [x] Fase 4. Nou gràfiques, comparador, detector
- [x] Fase 5. Autenticació, invitacions, sincronització, conflictes, regles
- [x] Fase 6 (part). Exportacions, còpies, 50 proves superades, documentació

## Falta
- [ ] **Compilar l'APK** (docs/COMPILAR.md) i arreglar el que surti a Gradle, KSP o els recursos
- [ ] Executar `RepoRoomTest` i `firebase/rules.test.js`
- [ ] Desar `app/schemas/…/1.json` al repositori
- [ ] Provar-la en un mòbil i amb dos (llista a docs/PROVES.md)
- [ ] Ajustar `ReceiptParser` amb tiquets reals

## Com continuar
1. La lògica és a `core/` i es prova sense mòbil: `./gradlew testDebugUnitTest`.
2. Per afegir un analitzador de tiquet: `profiles` a `core/Receipt.kt`, i un cas nou a `CoreTest.kt` amb el text d'un tiquet real sense dades personals.
3. Per afegir una entitat: `core/Model.kt`, `Types` a `core/Sync.kt`, `Snapshot`, DAO i migració a `data/Db.kt`, i `Repo.snapshot`.
4. Si Gradle falla, enganxeu l'error sencer a la conversa.
