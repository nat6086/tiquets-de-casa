# Funcionalitats i limitacions

"Implementada" vol dir que el codi hi és i cap botó és decoratiu, **no** que s'hagi provat en un mòbil (vegeu PROVES.md).

**Implementades:** les cinc seccions, la despesa ràpida, les 18 categories editables, els pressupostos amb avisos al 70, 85 i 100%, la compra activa (veu, porta-retalls, envasos, desfer, WhatsApp, PDF), les dues plantilles, les compres pendents amb espera, el catàleg i historial de preus, l'escàner (diverses fotografies, retall, perspectiva, PDF, revisió), les nou gràfiques, el detector de despeses formiga, la casa compartida, les còpies, les exportacions i el mode de demostració separat.

**Plantilles a partir d'una llista (2.2).** *Compra → Plantilles → Crear plantilla*: a mà, enganxant text, amb un TXT o amb un PDF (amb text o escanejat). Detecta productes, quantitats, unitats, seccions i dies, i ho mostra tot per revisar abans de desar. *Combinar plantilles* suma les que trieu en una sola llista.
- Un producte sense quantitat es marca; no se n'inventa cap.
- El bloc «Comprova el rebost» s'importa desmarcat.
- Les línies que no semblen productes es mostren a part i es poden afegir.
- No se sumen unitats incompatibles (1 enciam i 110 g): surten totes dues.
- Un disseny de PDF molt diferent pot necessitar correccions a la revisió.

**Limitacions reals**
- **Lector de tiquets:** només Mercadona i Lidl tenen analitzador propi; la resta fa servir el genèric. Cap no s'ha validat amb tiquets autèntics. Espereu haver de corregir línies al principi; les correccions s'aprenen.
- **Cantonades del tiquet:** s'ajusten a mà, no es detecten soles.
- **Preu per kg o litre:** cal que el tiquet indiqui el contingut ("1KG") o que l'introduïu a la línia. Mercadona, per exemple, sovint no l'imprimeix.
- **Paquet suggerit** (320 g → 1 × 500 g): només quan el format surt d'un tiquet o l'heu indicat. No se n'inventa cap.
- **Fotografies:** no se sincronitzen; cada mòbil té les seves.
- **Sincronització:** al moment amb l'aplicació oberta; tancada, en segon pla quan hi ha connexió o cada 6 hores.
- **Mateix camp editat alhora:** guanya l'últim canvi, sense avís.
- **Rellotge:** si un mòbil té l'hora molt avançada, els seus canvis guanyen.
- **Reconeixement de veu:** depèn del mòbil i pot necessitar connexió.
- **Moneda:** només euros.
- **Filtres de l'historial:** l'import filtra pel total de la despesa, no per línia.

**Plantilla setmanal:** s'ha contrastat amb `Compra_setmanal_familiar.pdf`. Hi coincideixen totes les quantitats. S'hi han afegit com a notes els 21 ous necessaris (comprar-ne 24), els 430 g d'oli i les racions keto. No s'hi han inclòs els textos sobre menús, perquè la planificació d'àpats queda fora de l'aplicació.
