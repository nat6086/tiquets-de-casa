# Arquitectura

```
ui/     Compose i ViewModels. Cap càlcul econòmic.
core/   Kotlin pur, sense Android: model, càlculs, lector de tiquets, detector, fusió, còpies.
data/   Room (font principal), DataStore, fitxers i exportacions.
scan/   ML Kit, PDF i correcció de perspectiva.
sync/   Firestore. work/ WorkManager.
```

**Flux:** Room → `Repo.snapshot` (una foto immutable de totes les dades) → funcions pures de `core` → pantalla. Qualsevol edició torna a calcular-ho tot; no es desa cap total derivat.

**Decisions**
- **Imports en cèntims** (`Long`). Una despesa és una capçalera i unes línies; la suma de línies, descomptes i ajust és sempre el total. Una despesa manual té una sola línia.
- **Els preus no es dupliquen:** l'historial es dedueix de les línies dels tiquets. Només es desen a part els introduïts a mà.
- **Mascotes, beneficiaris i destinataris** són la mateixa entitat `Person` amb un tipus.
- **Eliminació lògica:** permet desfer i sincronitzar.
- **Fusionar categories** no reescriu l'historial: la categoria apunta a la nova.

**Sincronització.** Cada registre és un document (`houses/{casa}/records/{tipus:id}`) i cada camp porta un rellotge híbrid (hora, comptador, dispositiu). La fusió és camp per camp, commutativa i idempotent: si un canvia la quantitat i l'altre marca el producte, es conserven tots dos canvis. Si tots dos canvien el mateix camp, guanya l'últim. Una edició posterior a una eliminació recupera el registre. La cua és a la taula `sync_meta` i WorkManager la reprèn quan hi ha connexió.

**Lector de tiquets.** Paraules amb posició → files → analitzador (Mercadona, Lidl o genèric) → relació amb productes i llista → revisió. L'ordre de classificació és: regla apresa, producte conegut, vocabulari català-castellà, establiment, Altres.

**Taules:** person, store, category, product, product_alias, product_format, expense, expense_line, manual_price, shopping_list, shopping_item, template, template_item, wish, budget, ant_decision, class_rule, basket_item, setting, sync_meta.

**Incompatibilitats detectades als requisits i com s'han resolt**
- *Fotografies al núvol:* Cloud Storage ja no entra al pla gratuït de Firebase. Les fotografies es queden al mòbil i a les còpies.
- *PDF amb text:* Android només en sap extreure text a partir de la versió 15. S'usa PDFBox i, si el PDF no té text, OCR.
- *Firebase opcional:* el connector habitual falla sense `google-services.json`. La configuració es carrega des de l'aplicació.
