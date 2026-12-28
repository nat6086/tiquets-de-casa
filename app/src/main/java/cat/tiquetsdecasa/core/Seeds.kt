package cat.tiquetsdecasa.core

/**
 * Dades inicials: categories, establiments, persones i les dues plantilles. Cap despesa ni cap preu.
 * Els identificadors són deterministes i el seu rellotge de sincronització és zero, de manera que qualsevol canvi
 * de l'usuari té prioritat i ni les actualitzacions ni unir-se a una casa no els dupliquen ni els sobreescriuen.
 */
object Seeds {
    const val WEEKLY = "tpl_setmanal"
    const val HOUSE = "tpl_casa"
    const val ACTIVE_LIST = "list_inicial"

    private const val CATEGORIES = """
alimentacio|Alimentació|restaurant_menu|2E7D32|0|carn=Carn;peix=Peix;fruita=Fruita;verdura=Verdura;lactis=Lactis;ous=Ous;pa=Pa;cereals=Cereals;llegums=Llegums;congelats=Congelats;begudes=Begudes;cafe=Cafè;dolcos=Dolços;snacks=Snacks;preparats=Aliments preparats;altres_aliments=Altres aliments
neteja|Neteja|cleaning_services|0288D1|0|neteja_llar=Neteja de la llar;cuina=Cuina;bugaderia=Bugaderia;paper=Paper;bosses=Bosses;esponges=Esponges;productes_neteja=Productes de neteja
higiene|Higiene i cura personal|spa|AB47BC|0|higiene_personal=Higiene personal;cosmetica=Cosmètica;perruqueria=Perruqueria;cura=Productes de cura
roba|Roba i calçat|checkroom|5C6BC0|0|roba=Roba;sabates=Sabates;complements=Complements;reparacions_roba=Reparacions de roba
cotxe|Cotxe i transport|directions_car|546E7A|0|combustible=Combustible;oli_motor=Oli de motor;filtres=Filtres;pneumatics=Pneumàtics;revisions=Revisions;reparacions_cotxe=Reparacions;itv=ITV;asseguranca_cotxe=Assegurança;impostos_cotxe=Impostos;aparcament=Aparcament;peatges=Peatges;rentat=Rentat del cotxe;aspirador=Aspirador;neteja_cotxe=Productes de neteja;transport_public=Transport públic
restaurants|Restaurants i cafeteries|local_cafe|EF6C00|0|restaurants=Restaurants;bars=Bars;cafeteries=Cafeteries;esmorzars=Esmorzars fora;emportar=Menjar per emportar;domicili=Menjar a domicili;gelateries=Gelateries
llar|Llar i organització|chair|8D6E63|0|decoracio=Decoració;organitzadors=Organitzadors;mobles=Mobles;estris_cuina=Estris de cuina;recipients=Recipients;textils=Tèxtils de la llar;utensilis=Utensilis
manteniment|Manteniment i reparacions|build|78909C|0|eines=Eines;ferreteria=Ferreteria;bricolatge=Bricolatge;electricitat=Electricitat;fontaneria=Fontaneria;reparacions=Reparacions
escola|Escola i educació|school|FBC02D|0|material_escolar=Material escolar;llibres=Llibres;papereria=Papereria;excursions=Excursions;extraescolars=Activitats extraescolars;menjador=Menjador;altres_escola=Altres despeses educatives
feina|Feina|work|455A64|0|oficina=Material d'oficina;papereria_feina=Papereria;accessoris_feina=Accessoris;eines_feina=Eines;altres_feina=Altres despeses laborals
mascotes|Mascotes|pets|A1887F|0|pinso=Pinso;crispies=Crispies;menjar_humit=Menjar humit;premis=Premis;sorra=Sorra;higiene_m=Higiene;medicaments_m=Medicaments!;antiparasitaris=Antiparasitaris!;vacunes=Vacunes!;veterinari=Veterinari!;proves=Proves!;operacions=Operacions!;llits=Llits;mantes=Mantes;joguines=Joguines;corretges=Corretges;menjadores=Menjadores;transportins=Transportins;accessoris_m=Accessoris;asseguranca_m=Assegurances;residencies=Residències
salut|Salut i farmàcia|medical_services|E53935|1|farmacia=Farmàcia;medicaments=Medicaments;dentista=Dentista;ulleres=Ulleres;visites=Visites mèdiques;tractaments=Tractaments
regals|Regals i celebracions|card_giftcard|EC407A|0|aniversaris=Aniversaris;nadal=Nadal;reis=Reis;regals_familiars=Regals per a familiars;regals_amics=Regals per a amics;aniversaris_infantils=Aniversaris infantils;casaments=Casaments;naixements=Naixements;comunions=Comunions;celebracions=Celebracions;embolcalls=Embolcalls
oci|Oci i entreteniment|local_activity|7E57C2|0|cinema=Cinema;espectacles=Espectacles;excursions_oci=Excursions;familiars=Activitats familiars;aficions=Aficions
tecnologia|Tecnologia i electrònica|devices|26A69A|0|dispositius=Dispositius;carregadors=Carregadors;cables=Cables;accessoris_t=Accessoris;ordinadors=Ordinadors;reparacions_t=Reparacions
subscripcions|Subscripcions|subscriptions|D81B60|0|audiovisuals=Plataformes audiovisuals;musica=Música;aplicacions=Aplicacions;serveis_digitals=Serveis digitals;altres_subs=Altres subscripcions
viatges|Viatges i vacances|flight|00ACC1|0|allotjament=Allotjament;transport_v=Transport;activitats_v=Activitats;despeses_v=Despeses de viatge
altres|Altres|category|9E9E9E|0|
"""

    /** clau|nom|supermercat|basar|categoria|textos al tiquet */
    private const val STORES = """
bonpreu|Bonpreu|1|0||bonpreu
esclat|Esclat|1|0||esclat
mercadona|Mercadona|1|0||mercadona
lidl|Lidl|1|0||lidl
aldi|Aldi|1|0||aldi
carrefour|Carrefour|1|0||carrefour
consum|Consum|1|0||consum
caprabo|Caprabo|1|0||caprabo
dia|Dia|1|0||dia retail;supermercados dia;maxi dia;dia market;dia %
basar|Basar|0|1||bazar;basar;hiper asia
gasolinera|Gasolinera|0|0|cat_cotxe|repsol;cepsa;galp;petroprix;ballenoil;estacion de servicio;bonarea energia;esclatoil;gasolinera
restaurant|Restaurant|0|0|cat_restaurants|restaurant;restaurante;pizzeria
cafeteria|Bar o cafeteria|0|0|cat_restaurants|cafeteria;granja;forn
farmacia|Farmàcia|0|0|cat_salut|farmacia
roba|Botiga de roba|0|0|cat_roba|zara;kiabi;h m hennes;decathlon;c a modas;lefties;primark
mascotes|Botiga de mascotes|0|0|cat_mascotes|kiwoko;tiendanimal;zooplus;mascotas;mascotes
"""

    /** secció|nom|quantitat|unitat|nota (0 = quantitat no indicada) */
    private const val WEEKLY_ITEMS = """
Fruita i verdura|Fruita variada|4.5|KG|
Fruita i verdura|Plàtan|120|G|
Fruita i verdura|Patates|3.25|KG|
Fruita i verdura|Bròquil|2|KG|
Fruita i verdura|Mongeta tendra|1.2|KG|
Fruita i verdura|Cogombres|1.125|KG|
Fruita i verdura|Tomàquets|950|G|
Fruita i verdura|Col blanca|525|G|
Fruita i verdura|Pastanagues|450|G|
Fruita i verdura|Xampinyons|250|G|
Fruita i verdura|Enciam|110|G|
Fruita i verdura|Ceba tendra|1|BUNCH|
Fruita i verdura|Julivert|1|BUNCH|
Fruita i verdura|Anet|1|BUNCH|
Fruita i verdura|All|1|U|1 cabeça
Carn, ous i xarcuteria|Filets de pollastre|2.08|KG|
Carn, ous i xarcuteria|Cuixes de pollastre|1.21|KG|
Carn, ous i xarcuteria|Cuixetes de pollastre|680|G|
Carn, ous i xarcuteria|Pollastre picat|520|G|
Carn, ous i xarcuteria|Llom de porc|1.2|KG|
Carn, ous i xarcuteria|Costelles de porc|730|G|
Carn, ous i xarcuteria|Carn picada de porc o vedella|880|G|
Carn, ous i xarcuteria|Pernil per als entrepans|90|G|
Carn, ous i xarcuteria|Bacó|50|G|
Carn, ous i xarcuteria|Ous|24|U|en calen 21
Pa i preparats|Pa integral tou|1.36|KG|
Pa i preparats|Pa d'hamburguesa tou|4|U|360 g en total
Pa i preparats|Sopa de carbassó Bonpreu en pot de vidre, ja preparada|250|ML|
Pa i preparats|Torradetes per a sopa Bonpreu|15|G|
Lactis i formatges|Mató|1.05|KG|
Lactis i formatges|Iogurt grec natural sense sucre|1.72|KG|
Lactis i formatges|Iogurt natural|2|U|de 125 g
Lactis i formatges|Nata per cuinar al 20%|80|ML|
Lactis i formatges|Gouda|180|G|
Lactis i formatges|Emmental|210|G|
Lactis i formatges|Mozzarella per gratinar|200|G|
Lactis i formatges|Cheddar|70|G|
Lactis i formatges|Parmesà ratllat|30|G|
Begudes i esmorzars|Llet normal|3|L|
Begudes i esmorzars|Llet d'ametlles sense sucre|1|L|
Begudes i esmorzars|Suc de Mercadona|14|U|de 200 ml
Begudes i esmorzars|ColaCao|7|U|racions
Begudes i esmorzars|Cafè|14|U|racions
Begudes i esmorzars|Nous pelades|250|G|
Begudes i esmorzars|Mel|20|G|
Begudes i esmorzars|Melmelada|45|G|
Rebost i llegums|Macarrons|320|G|
Rebost i llegums|Arròs|360|G|
Rebost i llegums|Cigrons cuits escorreguts|370|G|
Rebost i llegums|Llenties cuites escorregudes|370|G|
Rebost i llegums|Mongetes seques cuites i escorregudes|250|G|
Rebost i llegums|Tomàquet triturat|250|G|
Rebost i llegums|Oli d'oliva verge extra|470|ML|430 g, aproximadament 470 ml
Rebost i llegums|Eritritol o estèvia|0|U|al gust
Rebost i llegums|Sucre|0|U|al gust, per a l'arròs amb llet
Rebost i llegums|Canyella|0|U|al gust, per a l'arròs amb llet
Rebost i llegums|Sal|0|U|al gust
Rebost i llegums|Pebre|0|U|al gust
Productes opcionals keto|Formatge|30|G|per refrigeri
Productes opcionals keto|Mató|100|G|per refrigeri
Productes opcionals keto|Ous|1|U|per refrigeri
Productes opcionals keto|Fruits secs|15|G|10–15 g per refrigeri
"""

    private const val HOUSE_ITEMS = """
Neteja de la llar|Lleixiu|0|U|
Neteja de la llar|Fregaterres|0|U|
Neteja de la llar|Desgreixant|0|U|
Neteja de la llar|Netejavidres|0|U|
Neteja de la llar|Netejador multiús|0|U|
Neteja de la llar|Desinfectant|0|U|
Neteja de la llar|Netejador del lavabo|0|U|
Neteja de la llar|Anticalç|0|U|
Neteja de la llar|Baietes|0|U|
Neteja de la llar|Guants|0|U|
Neteja de la llar|Bosses d'escombraries|0|U|
Bugaderia|Detergent|0|U|
Bugaderia|Suavitzant|0|U|
Bugaderia|Llevataques|0|U|
Bugaderia|Productes per a roba blanca|0|U|
Cuina|Rentaplats manual|0|U|
Cuina|Pastilles del rentaplats|0|U|
Cuina|Sal del rentaplats|0|U|
Cuina|Abrillantador|0|U|
Cuina|Esponges|0|U|
Cuina|Fregalls|0|U|
Cuina|Paper d'alumini|0|U|
Cuina|Film transparent|0|U|
Cuina|Paper de forn|0|U|
Cuina|Bosses de congelació|0|U|
Paper|Paper higiènic|0|U|
Paper|Paper de cuina|0|U|
Paper|Tovallons|0|U|
Paper|Mocadors|0|U|
Higiene personal|Gel de dutxa|0|U|
Higiene personal|Xampú|0|U|
Higiene personal|Condicionador|0|U|
Higiene personal|Desodorant|0|U|
Higiene personal|Pasta de dents|0|U|
Higiene personal|Raspalls de dents|0|U|
Higiene personal|Sabó de mans|0|U|
Higiene personal|Cremes|0|U|
Higiene personal|Compreses|0|U|
Higiene personal|Maquinetes d'afaitar|0|U|
Higiene personal|Discos de cotó|0|U|
Higiene personal|Bastonets|0|U|
Llar|Piles|0|U|
Llar|Bombetes|0|U|
Llar|Recipients|0|U|
Llar|Carmanyoles|0|U|
Llar|Ambientadors|0|U|
Mascotes|Pinso|0|U|
Mascotes|Crispies|0|U|
Mascotes|Menjar humit|0|U|
Mascotes|Premis|0|U|
Mascotes|Sorra|0|U|
Mascotes|Productes d'higiene|0|U|
Mascotes|Antiparasitaris|0|U|
Cotxe|Líquid de parabrisa|0|U|
Cotxe|Oli de motor|0|U|
Cotxe|Productes de neteja|0|U|
Cotxe|Baietes per al cotxe|0|U|
"""

    private fun rows(s: String) = s.trim().lines()

    fun categories(): List<Category> = rows(CATEGORIES).flatMapIndexed { i, r ->
        val (key, name, icon, color, ess, subs) = r.split("|", limit = 6).let { Six(it[0], it[1], it[2], it[3], it[4], it[5]) }
        val c = Category("cat_$key", name, null, icon, ("FF$color").toLong(16), i, essential = ess == "1")
        listOf(c) + subs.split(";").filter { it.isNotBlank() }.mapIndexed { j, x ->
            Category("sub_" + x.substringBefore("="), x.substringAfter("=").removeSuffix("!"), c.id, icon, c.color, j, essential = x.endsWith("!"))
        }
    }
    private data class Six(val a: String, val b: String, val c: String, val d: String, val e: String, val f: String)

    fun stores(): List<Store> = rows(STORES).map { r -> r.split("|").let { Store("store_" + it[0], it[1], it[2] == "1", it[3] == "1", it[5].replace(";", "|"), it[4].ifBlank { null }) } }

    fun persons(): List<Person> = listOf(
        Person("per_dona", "Dona", PersonKind.ADULT, payer = true, sort = 0), Person("per_home", "Home", PersonKind.ADULT, payer = true, sort = 1),
        Person("per_comu", "Compte comú", PersonKind.GROUP, payer = true, beneficiary = false, sort = 2), Person("per_familia", "Família", PersonKind.GROUP, sort = 3),
        Person("per_nena", "Nena", PersonKind.CHILD, sort = 4), Person("per_casa", "Casa", PersonKind.THING, sort = 5), Person("per_cotxe", "Cotxe", PersonKind.THING, sort = 6),
        Person("per_mascota", "Mascota", PersonKind.PET, sort = 7),
    )

    fun templates() = listOf(Template(WEEKLY, "Compra setmanal familiar", 0), Template(HOUSE, "Compra general de casa", 1))

    fun templateItems(): List<TemplateItem> = parse(WEEKLY, WEEKLY_ITEMS) + parse(HOUSE, HOUSE_ITEMS)
    private fun parse(tpl: String, s: String) = rows(s).mapIndexed { i, r ->
        val p = r.split("|"); val opt = p[0].contains("opcional", true)
        // Els opcionals keto entren desactivats i mai no s'afegeixen sols.
        TemplateItem("${tpl}_$i", tpl, p[1], p[0], p[2].toDouble(), MeasureUnit.valueOf(p[3]), p[4], enabled = !opt, optional = opt, sort = i)
    }

    /** Productes de la cistella de referència; el catàleg també serveix per a l'autocompletat. */
    private val basketSpec = listOf("Pollastre" to 2.0, "Llom de porc" to 1.2, "Ous" to 24.0, "Llet" to 3.0, "Mató" to 1.0, "Iogurt grec" to 1.0, "Patates" to 3.0, "Bròquil" to 1.0, "Mongeta tendra" to 1.0,
        "Tomàquets" to 1.0, "Cogombre" to 1.0, "Pa integral" to 1.0, "Arròs" to 1.0, "Macarrons" to 1.0, "Oli d'oliva" to 1.0, "Cigrons" to 1.0, "Llenties" to 1.0, "Formatge gouda" to 0.2)

    fun products(): List<Product> = basketSpec.map { (n, _) ->
        val sec = Sections.guess(n); val c = Sections.category(sec)
        Product(productId(n), n, section = sec, categoryId = c.first, subcategoryId = when (n) { "Ous" -> "sub_ous"; "Llet" -> "sub_lactis"; "Cigrons", "Llenties" -> "sub_llegums"; "Arròs", "Macarrons" -> "sub_cereals"; else -> c.second })
    }
    fun productId(name: String) = "prod_" + TextMatch.norm(name).replace(' ', '_')

    fun basket(): List<BasketItem> = basketSpec.map { (n, q) ->
        BasketItem("bas_" + productId(n), productId(n), q, when (n) { "Ous" -> MeasureUnit.U; "Llet", "Oli d'oliva" -> MeasureUnit.L; else -> MeasureUnit.KG })
    }

    fun budgets() = listOf(Budget(Stats.FAMILY_BUDGET, "Pressupost mensual familiar"))
    fun lists() = listOf(ShoppingList(ACTIVE_LIST, "Compra de casa"))

    fun snapshot() = Snapshot(persons = persons(), stores = stores(), categories = categories(), products = products(), templates = templates(), templateItems = templateItems(), basket = basket(), budgets = budgets(), lists = lists())
    fun all(): List<Synced> = snapshot().let { it.persons + it.stores + it.categories + it.products + it.templates + it.templateItems + it.basket + it.budgets + it.lists }
}
