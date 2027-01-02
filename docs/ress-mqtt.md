# RESS via MQTT: afspraak tussen app en Node-RED

De app leest de RESS-gegevens van de broker op de Cerbo (thuis via wifi of via VPN; de VRM-broker geeft eigen topics niet door).
De app abonneert zich op `robosoft/ress/#` en `robosoft/evtimer/#`. De ruwe berichten van externe apparaten (`robosoft/apparaat/#`) haalt hij niet op.
Alle statusberichten zijn **retained JSON**. Tijden in milliseconden sinds 1970 (UTC), tenzij anders vermeld.

## `robosoft/ress/status` (elke 30 s, ook als er niets verandert)

Vanaf RESS build 69 hangt het tempo af van de pagina die in de app open staat: 5 tot 30 s, en elke minuut als er niets open is.

```json
{
  "heartbeat": 1765800000000,
  "dess": false,
  "modus": "wacht",
  "modusTekst": "Wachtstand 05:00–19:15",
  "soc": 62.4, "kwhGemeten": 28.9,
  "setpoint": -50, "minSoc": 10,
  "zonuren": "09:00–16:15", "zonnebonus": true,
  "volgende": { "titel": "Ontladen vanaf 19:15", "tekst": "6 kwartieren, tot 20:45 · marge €0,142" },
  "handmatig": null,
  "standaardDuur": 60,
  "waarschuwingen": 2,
  "waarschuwingTekst": "prijzen morgen nog niet binnen, laatste laadblok 94% i.p.v. 100%"
}
```

- `dess`: `true` = DESS regelt (VRM), `false` = RESS met eigen blokken. Bij `false` heet het tabblad in de app **RESS**.
- `modus`: `laden`, `ontladen`, `wacht` of `handmatig`.
- `apparaten`: regels voor *Actieve modus*, per apparaat wat het nu doet. Zonder dit veld toont de app alleen `modusTekst`.
- `handmatig`: `null` of `{ "stand": "laden|ontladen|wacht", "tot": <ms> }`.
- `leersessie` (vanaf RESS build 69): `{ "loopt": true, "stap": "laden|ontladen|rust", "klaar": <ms>, "tekst": "LEERSESSIE: LADEN (stap 1/3, ...)" }`. Bij `loopt: true` is alle bediening in de app
  dicht; de uitleg toont `stap` met het stapnummer uit `tekst`, en `klaar`. Ontbreekt het veld, of is de status ouder dan 90 s, dan is er niets dicht.
- `aan` (vanaf RESS build 69): `false` = RESS staat uit met de hoofdschakelaar. De app toont dan *RESS staat uit*, start geen
  laadsessie, timer of Slim laden (ook niet met de widget) en stuurt geen opdrachten, behalve `ververs`. Stoppen kan wel. Ontbreekt het veld, dan staat RESS aan.
  `uitSinds`: moment van uitzetten in ms. `dessCerbo`: of Dynamic ESS op de Cerbo aan staat (`null` = onbekend). De statistieken lopen door.
  `setpoint` en `minSoc` zijn dan `null` (tot en met RESS build 69 nog de laatste waarden); de app toont ze niet.
- `installatie` (vanaf RESS build 70): `{ "nodig": true, "stap": "module|beheerder|omvormers", "module": { "versie", "nieuw", "oud", "klaargezet" } }`. Bij `nodig: true` is de eerste
  installatie nog niet af: RESS houdt de accu in de wachtstand en weigert opdrachten met `code: "installatie"`. De app toont *RESS is nog niet ingesteld* met de stap, en gedraagt zich verder
  als bij `aan: false`: niets starten, stoppen kan wel. De planning die RESS dan toch meestuurt, toont de app niet. Ontbreekt het veld, dan is het een oudere RESS.
- `sdKaart` (vanaf RESS build 73): toestand van de SD-kaart, `null` = geen kaart. Zie *Backups, SD-kaart en logboek*.
- `prijzen` (vanaf RESS build 74): `{ vandaag, morgen, zon }`, elk `{ ok: true }` of `{ ok: false, code, kop, reden, volgende, doet }`. De app toont die teksten waar anders de prijzen staan; bij `code: "vroeg"` (morgen, vóór 13:00) geen waarschuwing.
  Vanaf RESS build 77 ook `accu`: `ok: false` met `code: "capaciteit"` als de accucapaciteit op 0 staat. De app toont de teksten bovenaan RESS › Planning; er is dan geen planning.
- `build` (getal, vanaf RESS build 77): het buildnummer van RESS, voor *RESS build N* op het inlogscherm en onderin Instellingen. De app onthoudt het laatste getal. Ontbreekt het veld, dan staat er *RESS build onbekend*.
- `versie` (vanaf RESS build 78): `{ nummer, pre, tekst }`. De app toont `tekst` voor het buildnummer, zoals *RESS Pre-release 1.0.0 · Build 78*. Vergelijken gaat altijd op `build`. Ontbreekt het of is het `null`, dan staat er alleen het buildnummer.
- `zonnebonusMax` (vanaf RESS build 78): `null` of `{ max, gebruikt, bereikt, zonderDagen, tekst }`, het maximum van de zonnebonus in kWh per kalenderjaar. De app toont *Zonnebonus dit jaar* bij Status, oranje als `bereikt` gevuld is, en `tekst` onder het veld *Maximum zonnebonus per jaar (kWh)* (`zonMaxKwh` in de instellingen; leeg = geen maximum, anders 100 t/m 1.000.000). Ontbreekt `zonMaxKwh`, dan staat het veld er niet.
- `laadvermogen` (vanaf RESS build 81): `{ dag, nacht }` in W, wat de accu bij laden uit het net echt haalde. `null` = te weinig gemeten of geen verschil. Is het lager dan *Laden dag max* of *Laden nacht max*, dan rekent de app er de kWh en de kosten van handmatig laden mee, en staat dat erbij.
- `nodeRed` (vanaf RESS build 82): `{ gestart, herstart }`, `null` in de eerste seconden na de start. Zie *Node-RED herstarten*. Ontbreekt het veld, dan staat het blok *Node-RED* er niet.
- `verbruikNu` (vanaf RESS build 83): `{ pct, gemetenKwh, normaalKwh, uren }` of `null`, het verbruik van de laatste uren tegenover normaal (100 = normaal). De app toont *Verbruik nu* bij Status vanaf 10% verschil.
- Na 90 s zonder nieuwe `heartbeat` toont de app "Geen flow".

## `robosoft/ress/schema`

```json
{ "dagen": [ {
  "datum": "2026-12-15",
  "melding": null,
  "kwartieren": [ { "t": 1765753200000, "modus": "laden", "inkoop": 0.140, "verkoop": 0.030, "soc": 58.8, "kwh": 0.62, "gemeten": 57.9, "prognose": null, "zon": 0 } ],
  "cycli": [ {
    "nr": 1, "marge": 0.142,
    "laden":    { "van": "02:00", "tot": "05:00", "doel": 100 },
    "wacht":    { "van": "05:00", "tot": "19:15", "min": 40 },
    "ontladen": { "van": "19:15", "tot": "20:45", "kwartieren": 6 },
    "dal": 0.140, "piek": 0.316
  } ]
} ] }
```

- 96 kwartieren per dag. `kwh` is positief, ook bij ontladen; `modus` zegt de richting. Van een voorbij kwartier is het vanaf RESS build 79 de gemeten energie in of uit de accu; daarvoor stond er bij een los laadkwartier 0.
- Prijzen in €/kWh inclusief btw en opslagen.
- `zon`: verwachte zonopbrengst in dat kwartier in kWh (bruto, uurvermogen in W / 4000). `0` = geen zon, `null` of afwezig = geen voorspelling.
  De werkelijke opbrengst haalt de app uit `robosoft/ress/statistieken/kwartieren` (`Pc + Pb + Pg`).
- `zonAccu` (vanaf RESS build 68): kWh zon die in dat kwartier naar de accu ging of gaat, `null` bij ontladen of onbekend. Vanaf 0,1 kWh is het kwartier half geel.
  Zonder dit veld kleurt de app alleen de voorbije kwartieren van vandaag, uit `statistieken/kwartieren` (`Pb`).
- `autoLaden` (vanaf RESS build 75): `{ kwh, gepland }` of `null`, het laden van de auto in dat kwartier. Roze in RESS › Planning, gearceerd bij `gepland: true`.
- `voorlopig`, naast `dagen` (vanaf RESS build 69): `[{ "van": <ms>, "tot": <ms>, "modus": "laden", "soc": 71 }]`, de planning na de laatste bekende prijs op
  gemiddelde prijzen, tot 48 uur vooruit. De app toont daarvan de laadtijden als *Daarna voorlopig*.
- Geen blokken (bijvoorbeeld morgen nog geen prijzen): `kwartieren` leeg en een `melding`.

## `robosoft/ress/analyse`

```json
{
  "regels": [ { "label": "SoC-uitlezing", "waarde": "OK · 62,4%", "niveau": "ok" } ],
  "ontlaadplan": {
    "tekst": "Berekend 19:05 bij 62% SoC: …",
    "rijen": [ { "t": "19:15", "prijs": 0.305, "w": -8000, "kwh": 2.0 } ]
  }
}
```

`niveau`: `ok` (groen), `warn` (oranje), `err` (rood). Een rij met `w` = 0 toont de app als "wacht".

## `robosoft/ress/meldingen`

```json
{ "items": [ { "tekst": "Prijzen morgen ophalen mislukt (HTTP 503)", "tijd": 1765738800000, "niveau": "warn" } ] }
```

## `robosoft/ress/instellingen`

Eén plat object met alle instellingen (sleutels hieronder). De app toont ze per blok en stuurt een blok terug bij Opslaan. Velden die RESS niet stuurt, toont de app niet.
Het VRM-token mag de flow weglaten of afkorten; de app toont alleen de laatste 4 tekens.

| Blok | Sleutels |
|---|---|
| Omvormer en SoC | `dessMinSoc`, `ladenMinSoc`, `ontladenMinSoc`, `wachtMinSoc`, `dagStart`, `nachtStart`, `ladenDag`, `ontladenDag`, `ladenNacht`, `ontladenNacht`, `wachtSetpoint`, `aansluitlimietNet` (kW); `nachtverbruikKw`; vanaf RESS build 75 ook `nachtverbruikAuto`, alleen lezen `nachtverbruikGemetenKw`; vanaf RESS build 82 alleen lezen `laadpaalMaxKw`; vanaf RESS build 83 `verbruikLaatsteUren` (aan of uit) |
| Cyclusmarges | `slijtage`, `minCyclus`, `minBlok`, `maxOntlaadKwartieren`, `maxLaadKwartieren` (alleen tot en met RESS build 76; de app toont ze alleen als RESS ze stuurt), `wisselVoordeel` (€, 0 t/m 5, vanaf RESS build 81: *Starttijd aanpassen vanaf*) |
| Tarieven en formules | `btw`, `energiebelasting`, `inkoopOpslag`, `terugOpslag`, `zonFactor`, `formuleInkoop`, `formuleVerkoop`, `formuleVerkoopZon` |
| Locatie | `adres`, `lat`, `lon`, `tijdzone` (alleen lezen) |
| VRM | `vrmSite`, `vrmToken` (verkoopschema gaat altijd naar VRM; `verkoopschemaNaarVrm` is altijd true) |
| Accu en veiligheid | `maxSoc`, `naladenMax` (min), `capaciteit` (kWh, 1 tot en met 1000), `rendement`, `maxWachtSetpoint`, `veiligSetpoint`, `veiligMinSoc`, `neutraalSetpoint`; alleen lezen: `cvlBulk` (V, JK-BMS); vanaf RESS build 75 ook `naladenVanaf` (80-100 %), `naladenAuto`, `autoDoorladenMax` (0-240 min), alleen lezen `naladenAdviesMin` |
| Handmatige stand | `standaardDuur`, `minDuur`, `maxDuur`, `stap` |
| Prijsbron en GX-limieten | `prijsUrl`, `gxMaxLaad`, `gxMaxOmvormer` (plafonds buiten laad-/ontlaadblokken), `gxMaxTerug` |

`standaardDuur` moet tussen `minDuur` en `maxDuur` liggen. De opslagen `inkoopOpslag` en `terugOpslag` zijn inclusief btw. Tijdens naladen tot de CVL is `status.modus` `laden` en `modusTekst` bijv. `Naladen tot 57,00 V (12/60 min)`.

## `robosoft/ress/statistieken/kwartieren` (elke minuut) en `robosoft/ress/statistieken/dagen` (elk kwartier; vanaf RESS build 69 elke 5 minuten)

Eigen metingen van de Cerbo (tabblad 3.0), zodat de app geen VRM-statistieken nodig heeft. Compacte rijen; energie in Wh,
SoC in %, `null` = niet gemeten.

```json
{ "ts": 1765800000000, "bron": "cerbo",
  "kwartieren": [[t, Gc, Gb, Pc, Pb, Pg, Bc, Bg, laadpaal, soc]] }
{ "ts": 1765800000000, "bron": "cerbo",
  "dagen": [[t, aantal, eigen, Gc, Gb, Pc, Pb, Pg, Bc, Bg, laadpaal, soc]] }
```

- Verdeling zoals VRM: `G` = net, `P` = zon, `B` = accu; `c` = verbruik, `b` = naar de accu, `g` = naar het net.
- `kwartieren`: gisteren en vandaag, met het lopende kwartier als laatste rij. `dagen`: de laatste 29 afgesloten dagen, `t` = middernacht.
- `eigen`: aantal kwartieren met een eigen meting (met SoC). Uit VRM aangevulde kwartieren hebben geen SoC en geen laadpaal en tellen niet mee;
  mist een dag meer dan 4 eigen kwartieren, dan haalt de app die dag uit VRM.
- `bron`: keuze in het RESS-dashboard (Instellingen, 7. Gegevens). Bij `vrm` gebruikt de app ook VRM.
- Ouder dan 10 minuten: voor vandaag gebruikt de app dan VRM. Zonder deze onderwerpen (oudere flow) komt alles uit VRM.

## `robosoft/ress/statistieken/verwachting` (vanaf RESS build 68)

`{ v: 1, ts, socNu, uren: [{ t, c, s, bi, bo, gi, go, soc }], morgen: { ok, tekst }, metZon, metVerbruik, let: [] }`

- Per uur van nu tot het einde van morgen in kWh: `c` verbruik (zonder laadpaal), `s` zon, `bi`/`bo` accu laden/ontladen, `gi`/`go` afname/teruglevering, `soc` aan het einde van het uur.
- `ev` per uur en `laadpaal` bovenaan (vanaf RESS build 74): het geplande laden van de auto in kWh; `gi` en `go` rekenen de auto dan mee.
- `metVerbruik: false`: nog geen eigen metingen, `metZon: false`: geen zonvoorspelling. De app toont dan een streepje in de legenda. Ook bij accu laden en ontladen zolang RESS de planning voor morgen nog maakt.
- `planMorgen` (vanaf RESS build 78): `klaar`, `geen` (geen rendabele cyclus), `maken`, `wacht` (nog geen prijzen) of `null`. Ontbreekt het veld, dan leest de app de melding *De planning voor morgen wordt nog gemaakt* in `let`.
- `morgen.ok: false`: de knop *Morgen* is grijs en toont `tekst`. Zonder dit bericht geen *Morgen* en geen verwachting bij *Vandaag*.

## `robosoft/ress/statistieken/kosten` (vanaf RESS build 73)

`{ v, ts, ok, tekst, perioden: { gisteren, vandaag, morgen, week, maand } }`, per periode `ok`, `tekst`, `saldo`, `saldoTekst`, `let`, `zonderPrijs`, `achteraf` en `delen` (`netIn`, `netUit`, `verbruik`, `accuIn`, `accuUit`, `laadpaal`, `zon`, elk `{ kwh, eur, gem, soort, echt }`).

- `echt: true` staat bij *Bedragen*, `false` bij *Verdeling*. De app rekent zelf geen bedragen of gemiddelden uit.
- Ontbreekt het bericht of is het ouder dan 15 minuten, dan toont de app alleen de kWh.

## Vraag en antwoord: History, Slim laden en Accugezondheid (vanaf RESS build 68)

Deze berichten zijn niet retained. De app stuurt altijd `id` en `ts` mee en verwerkt alleen het antwoord met zijn eigen `id`.
Een antwoord is `{ id, ok, code, fout, ts, ... }`. Blijft het 10 seconden uit, dan meldt de app dat en stuurt hij **niet** vanzelf opnieuw.

| Onderdeel | Gegevens (retained) | Opdracht of vraag | Antwoord |
|---|---|---|---|
| History | - | `robosoft/ress/statistieken/history/vraag`: `dag`, `kal` | `robosoft/ress/statistieken/history` |
| Slim laden | `robosoft/ress/laden` | `robosoft/ress/laden/cmd`: `actie` | `robosoft/ress/laden/antwoord` |
| Laadgrafiek van de auto (vanaf RESS build 75) | - | `robosoft/ress/statistieken/laden/vraag`: `dag` | `robosoft/ress/statistieken/laden` |
| Accugezondheid | `robosoft/ress/accugezondheid` | `robosoft/ress/accugezondheid/cmd`: `actie` | `robosoft/ress/accugezondheid/antwoord` |

- Ontbreekt een retained bericht, of is het ouder dan 15 minuten terwijl RESS wel leeft, dan toont de app het onderdeel niet.
- **Slim laden**, `actie`: `stand` (0 t/m 3), `start` (met `tochTot`), `stopTimer`, `stop`, `slimKies`, `slimAuto`, `slimAutoWeg`, `slimAanvang`, `slimDoel`, `slimKlaar`,
  `slimKeuze`, `slimInzet`, `slimBereikt`. Een autoprofiel staat in `auto` (`slimKies`, `slimAutoWeg`, `slimAuto`), nooit in `id`: dat is het nummer van de opdracht.
  `slimAuto` zonder `auto` maakt een nieuw profiel. Slim laden zet de app hier aan (`stand: 3`) en uit (`stand: 0`). *Start/stop* en *Stop* zet de app altijd zelf in `robosoft/evtimer/set`:
  RESS bewaart die vanaf build 71 pas bij *Start timer* van het dashboard. Om dezelfde reden schuift de app zelf de stoptijd mee (`duurDoel`) na een wijziging van de aanvang of het doel.
  Verlaat de gebruiker de pagina Laadpaal zonder te starten, dan stuurt de app `standaard` (vanaf RESS build 71, herkenbaar aan het veld `concept`), maar alleen als er op deze telefoon iets gekozen is,
  er niets loopt, er op het dashboard geen planning klaarstaat en de keuzes nog dezelfde zijn. `concept`: `{ stand, start, stop }` = op het dashboard gekozen, nog niet gestart; de app toont dat.
- `redenen` (vanaf RESS build 75): `[{ id, kleur, tekst }]`, zinnen onder de status van de laadpaal: waarom de stroom lager is, dat de auto doorlaadt, of hoe de sessie eindigde. `doorladen`: `{ sinds, tot }` zolang de auto na 100% doorlaadt.
  Eindigt een sessie voor het doel, dan meldt de app *Slim laden is gestopt voordat het doel gehaald was*.
- **Accustand uit de auto** (OBD2, vanaf RESS build 78 met toegangsmodule 1.5.0): `slim.obd` (`{ lezer, nieuw, types }`), per auto `dongle`, `opnieuw`, `type`, `volgen`, `leren`, `vin`, `meting` en `details`, en verder `slim.aanvangVan`, `slim.aanvangTekst` en `slim.volgt`.
  Ontbreekt `slim.obd`, dan toont de app niets van de dongle. Opdrachten, elk met `auto`: `dongleKoppel` (`dongle`), `dongleLos`, `autoType` (`type`, `null` = niet gekozen) en `autoVolgen` (`volgen` of `leren`).
  Bij `code: "vin"` vraagt de app *Andere auto?* en stuurt hij na de bevestiging `toch: true` mee.
- **Laadtimer**: vanaf RESS build 73 voert RESS `robosoft/evtimer/set` zelf uit (`robosoft/evtimer/state` heeft dan `van: "ress"`). Alleen met een oudere RESS is de losse flow uit de map `nodered` nodig.
  Vanaf RESS build 76 gaat `timer.mode` na afloop terug naar 0 (Uit).
- **Laadgrafiek**: `sessies: [{ start, stop, loopt, kwh, piekW, stukken: [{ t, w: [] }], stroom: [[ts, A]], fase: [[ts, "l"]] }]`, één meting per `stap` seconden. De app vraagt dit pas als de gebruiker een laadsessie opent.
- **Accugezondheid**, `actie`: `plan` (`keuze`, `start`, `eind`), `nu` (`start`, `eind`), `stop` (`sessie`), `rendement` en `capaciteit` (`waarde`), `instellingen` (`w`, `leegV`, `herinnerMnd`),
  `grafiek` (`wat`: `snel`, `voor`, `nu`, `loopt`, `gepland` of een sessie-id). Grafieken staan niet in het retained bericht.
- `omvormers` (vanaf RESS build 77): `null` of `{ maanden: [{ m, n, rijen: [{ n, laden, ontladen, samen }], let }], voet }`, het rendement van de omvormers per maand in procenten, de nieuwste eerst. `null` in een rij = te weinig gemeten, de app toont een streepje.
- Bij `pincode: true` in het bericht van Accugezondheid stuurt de app `beheerder: { naam, pincode }` mee bij `plan`, `nu`, `rendement`, `capaciteit` en `instellingen`.
- De volledige afspraak staat in `docs/app-koppeling.md` van RESS-Node_Red-Dashboard. `robosoft/ress/verversen` (tempo van de berichten) gebruikt de app niet; dat is alleen op het dashboard in te stellen.
- `let` in een antwoord is een lijst met opmerkingen; de app toont ze als melding.

## Backups, SD-kaart en logboek: `robosoft/ress/installatie/cmd` (vanaf RESS build 70, app build 86)

Op het scherm heet dit *Backup* (tot app build 86: exporteren en importeren); de namen in de berichten zijn gelijk gebleven.
De Cerbo maakt, controleert en leest het bestand, dus een bestand van de app en een van het dashboard zijn uitwisselbaar. De app gebruikt `exporteer`, `importeer` en `overnemen`,
steeds met `beheerder: { naam, pincode }`. `code: "pincode"` zonder `fout`, of met `over`: vraag de pincode van het bestand (`bestandPincode`). Met `fout` en zonder `over`: de pincode van de beheerder klopt niet.

De app voegt bovenaan in het bestand één veld toe, `app`: `{ v: 1, salt, iv, data }`, de instellingen van de app zelf, apart versleuteld met dezelfde pincode (AES-256-GCM, PBKDF2-SHA256, 600.000 rondes).
RESS leest alleen `ress`, `v`, `iv`, `tag` en `data` en slaat `app` over; dat moet zo blijven. De app stuurt `app` nooit naar de Cerbo. Een bestand zonder `app` (van het dashboard) werkt in de app gewoon.
Op een nieuwe telefoon, tot de eerste inlog, leest de app alleen het deel `app`; de Cerbo speelt dan geen rol. Heeft het bestand dat deel niet, dan wacht het in het geheugen tot een beheerder inlogt en gaat het daarna langs de Cerbo.

**Lege Cerbo** (vanaf RESS build 72, toegangsmodule 1.2.7): zolang er geen actieve Beheerder is (`status.installatie.stap` = "beheerder"), stuurt de app `importeer` met `bestand` en `bestandPincode`
en daarna `overnemen` met `token` en `metAccount: true`, allebei zonder `beheerder`. Een oudere module antwoordt "Er is geen actieve Beheerder"; de app verwijst dan naar het dashboard. Is er intussen wel een Beheerder, dan komt `code: "beheerder"`.

**Backups op de Cerbo, stick of kaart** (vanaf RESS build 73): `backups` (de lijst, `max: 5`), `backupMaken` (`plek`, `app`), `backupOphalen`, `backupToevoegen` (een backup van de telefoon), `backupKopieren` en `backupWissen`, en `importeer` met `backup: { plek, naam }`.
De naam van een backup is vanaf RESS build 79 (toegangsmodule 1.5.1) `RESS-Backup_Pre-release-1.0.0_build79_JJJJ-MM-DD_UUMM.json`, daarvoor `ress-backup_build73_…`. De app toont de naam en stuurt hem ongewijzigd terug, en leest er niets uit. Het deel van de app komt bij `importeer` terug in `app`. `code: "vol"` = er staan er al 5 op de Cerbo; er wordt nooit vanzelf een gewist. Zolang er geen Beheerder is, werken `backups` en `importeer` met `backup` zonder `beheerder`.

**SD-kaart** (vanaf RESS build 73): de app toont `status.sdKaart` en stuurt `kaartGezien`, `kaartAfmelden`, `kaartGebruiken`, `kaartVergeten` en `geschiedenisTerug`. Vanaf RESS build 78 ook `oudste` (`JJJJ-MM`) en `bijnaVol` (`{ soort, maand }`, met `soort` `datum`, `lang`, `termijn`, `nu` of `onbekend`), voor *Oudste maand op de kaart* en *Bijna vol*. De pop-up komt na het inloggen als Beheerder als `probleem` gevuld is en `gezien` niet `true`.

**Logboek** (vanaf RESS build 74): `logDagen` geeft de dagen, `logDag` (`dag`, `deel`) een dag in delen van hooguit 64 kB, een stuk JSON per regel.

**Toegangsmodule**: bij `installatie.module.oud: true` met een `versie` toont de app een beheerder een melding. *Installeren* stuurt `actie: "module"` met `beheerder`; het antwoord kan 60 seconden duren.
Daarna moet Node-RED op de GX een keer uit en aan (`klaargezet: true`). Vanaf RESS build 82 kan dat met `herstart`, zie hieronder. Vanaf RESS build 75 zijn backups alleen dicht bij `module.backup: false`, niet meer bij `oud: true`.

Vanaf RESS build 72 staat elk verschil apart in `regels`, en in `account.regels` wat er wijzigt als het account meegaat. Zijn beide leeg, dan toont de app "Geen verschillen". Vóór `overnemen` vraagt de app "Ben je zeker?".

`start` in `robosoft/ress/laden/cmd`: vanaf RESS build 72 kan het antwoord na een nieuwe berekening komen; de app wacht 25 seconden. Bij `code: "tekort"` leest hij `slim.popup` uit het volgende bericht `laden`.

## Externe apparaten: `robosoft/ress/apparaten` (vanaf RESS build 78, app build 91)

Retained: `{ v, ts, apparaten, nieuw, auto }`. De app toont dit alleen aan een beheerder, in het blok *Externe apparaten* bij de instellingen van RESS, en meldt dan de pagina `apparaten` als open. Het bericht komt op elke telefoon binnen; daarom bewaart de app het niet op de telefoon.

- `apparaten`: `{ id, naam, merk, firmware, online, vers, ts, leeg, viaWeg, teNieuw, velden }`. Van `velden` gebruikt de app `naam`, `groep`, `tekst` (`null` = onbekend), `hoofd` (ook ingeklapt in beeld) en `let` (oranje). `ts` is het moment van de meting.
- `nieuw`: gevonden, nog niet gekoppeld: `{ id, naam, merk, aantal, teNieuw }`.
- `auto`: `{ kan, sleutel, online, geldigUur, nieuw, autos: [{ naam, soc, ts }] }`. Alleen in beeld als `kan` en `sleutel` allebei `true` zijn.
- Opdrachten op `robosoft/ress/apparaten/cmd`, altijd met `beheerder: { naam, pincode }`: `koppel` en `ontkoppel` (`apparaat`), `naam` (`apparaat`, `naam` tot en met 40 tekens, vanaf RESS build 82 ook `web`), `toevoegen` (`naam`, `basis`, vanaf RESS build 82) en `opslaan` (`geldigUur`, 1 t/m 48). Antwoord op `robosoft/ress/apparaten/antwoord`, met `tekst`; de app wacht 25 seconden.

Vanaf RESS build 82 (app build 93) ook:
- `basis`: het basistopic van een zelf toegevoegd apparaat. `web`: de eigen pagina van het apparaat (`http://…`); de app opent hem in de browser van de telefoon. `webZelf`: het deel dat de beheerder zelf invulde. Zonder het veld `web` toont de app geen webadres.
- `boven: true` bij een veld: het gaat over het apparaat zelf, zoals wifi en batterij. De app zet die velden in een eigen vak bovenaan; `tekst: null` laat ze weg.
- `wacht: true` bij `nieuw`: verbonden, maar er is nog niets gemeten. Dan staat er geen knop *Koppelen*.

Ontbreekt het bericht, dan is het een oudere RESS en staat het blok er niet.

## Opstelling en Snel instellen: `robosoft/ress/installatie/cmd` (vanaf RESS build 82, app build 93)

`instellingen.opstelling` is wat RESS van de Cerbo las, `instellingen.ingangsstroom` is `{ a, min, max, vast, reden }` of `null`. Ontbreekt `opstelling`, dan toont de app *Jouw opstelling* en *Snel instellen* niet.
In RESS build 82 is `ingangsstroom` altijd `null`; de app zegt dan *onbekend* en heeft geen knop. Vanaf RESS build 83 staat de waarde erin.

| `actie` | Velden | Wat |
|---|---|---|
| `opstelling` | `waar`, `inA`, `laadpaalA` | de eigen keuze bewaren |
| `netgrens` | `soort` (`afname` of `terug`), `a`, `was` | de grens per fase op de Cerbo, nooit hoger dan `opstelling.zekA` |
| `ingang` | `a`, `was` | de ingangsstroom van de omvormers, tussen `min` en `max`; `vast` gevuld = niet te wijzigen |
| `lijst`, `herken`, `reken` | bij `reken`: `invoer` | keuzes voor *Snel instellen*, omvormers zoeken en het voorstel; zonder pincode |
| `bewaar` | `invoer` | het voorstel bewaren |

- De eerste drie en `bewaar` gaan altijd met `beheerder: { naam, pincode }`, na een bevestiging waarin de oude en de nieuwe waarde staan. `was` is de waarde die op het scherm stond; is die intussen anders, dan weigert RESS.
- De app toont een bevestigde waarde meteen, en neemt daarna over wat RESS stuurt (vanaf build 83 meestal binnen 5 seconden, daarvoor tot een minuut).
- De app rekent zelf geen vermogens uit. *Laadpaal max* is `laadpaalMaxKw`; alleen zolang een wijziging nog niet is opgeslagen, rekent de app hem mee.

## Laden zonder net: `robosoft/ress/laden` (vanaf RESS build 82, app build 93)

Staat er geen net op de omvormers, dan heeft `laden` het veld `nood`: `{ kop, tekst, kleur, fase, a, soc, kan, laag, onder, top, voor, cap, huisW, fasen, aangesloten }`, anders `null`. RESS stopt dan elk laden van de auto, wie het ook startte. De app toont `kop` en `tekst`.

- *Start laden* en de laadstroom zijn dicht, ook op de widget. Starten gaat alleen met `noodStart` en `tot` (accustand in %, van `onder` tot en met `top`, voorstel `voor`), stoppen met `stop`, allebei op `robosoft/ress/laden/cmd`.
- Hoeveel de auto ongeveer krijgt en hoe lang het huis daarna nog stroom heeft, rekent de app uit met `cap`, `soc` en `huisW`.

## Geschiedenis uit VRM (vanaf RESS build 82, app build 93)

`vrmLaatst` in `robosoft/ress/statistieken/dagen`: `{ ts, dagen, gekozen, van, tot }`, de laatste keer dat RESS dagen uit VRM haalde. De app toont dit in het blok *VRM*. Ontbreekt het, dan staat het er niet.

## Verloop: `robosoft/ress/verloop/vraag` en `robosoft/ress/verloop` (vanaf RESS build 80, app build 92)

De app vraagt een dag op met `{ id, ts, dag: "JJJJ-MM-DD" }`, pas als iemand *Verloop* opent, en vandaag opnieuw een minuut na elk kwartier. Alleen thuis of via VPN.

- `totaal`: `n` (kwartieren met een planning) en per `laden`, `ontladen`, `zon` en `huis` `[gepland, gemeten]` in kWh. Bij `n: 0` toont de app geen verschil.
- `week`: per onderdeel `{ pct, kant, aantal }` over de laatste 7 dagen; een regel in beeld als `kant` niet 0 is.
- `panelen`: `{ nu, jaarEerder }` in procenten, `null` = te weinig gemeten.
- `kwartieren`: `{ ts, gepland, gemeten, oordeel, reden }`, met in `gepland` en `gemeten` `{ stand, accu, zon, verbruik, soc }`. `gepland: null` = niet bewaard. `accu` is + bij laden. `oordeel` is `goed`, `rood`, `oranje`, `reden` of `null`. De app maakt zelf groepen van 3 of meer goede kwartieren achter elkaar, net als het dashboard.
- Bij `ok: false` toont de app `fout`. De knop staat er alleen als `status.build` 80 of hoger is.

## Waarschuwingen: `robosoft/ress/waarschuwingen` (vanaf RESS build 80, app build 92)

Retained: `{ v, ts, controleTs, aan, items }`. Een item loopt nog als `eind` `null` is; `voor: "beheerder"` ziet alleen een beheerder.

- De app toont een pop-up op elke pagina en een kaart bij *Status*. *Gezien* geldt per telefoon voor `id` met `gegevens.gemist`: komt er een gemist kwartier bij, dan komt de pop-up terug.
- Is `ts` of (bij `aan: true`) `controleTs` ouder dan 30 minuten, of is `aan` `false`, dan toont de app niets: dan is niet bekend of het nog speelt. Het bericht wordt niet op de telefoon bewaard.
- Een onbekende `soort` toont de app met `titel` en `tekst`.

## Node-RED herstarten: `robosoft/ress/installatie/cmd` (vanaf RESS build 82, app build 92)

`actie: "herstart"` met `beheerder: { naam, pincode }`. Het eerste antwoord is `ok: false`, `code: "bevestig"`, met in `loopt` wat er nu loopt. Na *Herstarten* stuurt de app hetzelfde met `bevestigd: true`; het antwoord is `ok: true` met `start`. Laadt de auto zonder net uit de accu (noodladen, RESS build 82), dan weigert RESS met `code: "nood"`; de app toont de tekst uit `fout`. In het verloop kan dan de reden *Geen net op de omvormers* staan.

- Klaar: `status.nodeRed.gestart` is anders dan `start` en `herstart` is `false`. Niet gelukt: RESS meldt zich na 2 minuten nog met dezelfde `gestart`. Na 5 minuten zonder antwoord zegt de app dat het langer duurt dan normaal.
- Tot die tijd stuurt de app geen opdrachten aan RESS.
- Ontbreekt `status.nodeRed`, dan staat het blok er niet. `nodeRed: null` is vlak na de start: het blok staat er dan wel.

## `robosoft/ress/app/open` (van de app naar de flow, niet retained, vanaf app build 81)

`{ v: 1, toestel, pagina, ts }`: welke pagina in de app open staat, zodat RESS (vanaf build 69) die pagina ververst op het tempo van *Instellingen › 8. Dataverbruik* (t/m RESS build 81: *8. Verversen*).

- Bij openen, wisselen en opnieuw verbinden, en daarna elke 60 s. `pagina: null` op de achtergrond, na vergrendelen en in Instellingen van ESS. Alleen thuis of via VPN.
- `toestel`: willekeurig nummer per telefoon. Een afgesloten app stuurt geen `null` meer: na 150 s zonder melding telt het toestel niet mee.
- `pagina`: `dashboard`, `statistieken`, `ress` (DESS/RESS-planning), `jkbms`, `accugezondheid`, `laadpaal`, `energie` (RESS Status en Bediening), `analyse` of `instellingen` (RESS).

## `robosoft/ress/cmd` (van de app naar de flow, niet retained)

Altijd `{ "cmd": "...", "sentAt": <ms>, ... }`:

| cmd | extra velden | knop in de app |
|---|---|---|
| `dess` | `aan`: true/false | Bediening · Dynamic ESS |
| `zonnebonus` | `aan`: true/false | Bediening · Zonnebonus |
| `handmatig` | `stand`: `laden`/`ontladen`/`wacht` | Bediening · Laden, Ontladen, Wachtstand |
| `tijd` | `min`: +stap of −stap | Bediening · +/− min |
| `stop` | | Bediening · Stop handmatig |
| `herbereken` | | Bediening · Prijzen & blokken herberekenen |
| `instellingen` | `blok`, `waarden` (object; `null` = leeg) | Instellingen · Opslaan |
| `volladen` | `aan`, `dag` (0 = zondag), `maxDagen` (7 t/m 14) | Instellingen · Wekelijks vol laden (vanaf RESS build 74) |
| `formules` | `actie`: `opslaan` (`vanaf`, `inkoop`, `verkoop`, `verkoopZon`), `wis` of `overnemen` | Instellingen · Formules vanaf een datum (vanaf RESS build 75) |
| `herstel` | `actie`: `bekijk` (`van`, `tot`), `herstel` of `stop` | Instellingen · Bedragen herstellen (vanaf RESS build 75) |
| `rendement` | `pct`: 50 t/m 100, `auto`: true/false; alleen wat gewijzigd is | Instellingen · Zonnepanelen · Opslaan (vanaf RESS build 70) |

Na een opdracht publiceert de flow de nieuwe `status` (en zo nodig `schema`/`instellingen`).

### `robosoft/ress/antwoord` (niet retained)

`{ "cmd": "instellingen", "sentAt": <ms van de opdracht>, "ok": false, "melding": "Niet opgeslagen. Marge huisverbruik: 99 valt buiten 0 t/m 50", "tijd": <ms> }`

De app wacht na *Opslaan* tot 10 s op het antwoord met dezelfde `sentAt` en toont de uitkomst. `nachtverbruikKw` gaat alleen mee als de gebruiker het heeft aangepast,
want RESS meet het elke ochtend opnieuw.

**`herbereken`** (vanaf RESS build 70): het antwoord komt pas als het klaar is, na enkele seconden tot 90 seconden. De app wacht 100 s, toont intussen *Bezig met herberekenen…* en daarna `melding`,
elke zin op een eigen regel. `code: "bezig"`: er loopt al een herberekening. Vanaf RESS build 71 horen `cmd` en `sentAt` altijd bij de opdracht zelf. In build 70 staan daar
die van een andere opdracht als die er intussen bijkwam; de app herkent de uitkomst dan aan het veld `herbereken` of aan `code: "mislukt"`, en ziet zo'n bericht nooit als antwoord op *Opslaan*. Een RESS zonder `status.installatie` (tot en met build 69) antwoordt niet; de app wacht dan ook niet.

**Zonnepanelen en omvormers** (vanaf RESS build 70): `instellingen.zonRendement` `{ pct, auto, berekend, dagen }` en `instellingen.omvormers` (keuzes van *Snel instellen*, `null` = nog niets gekozen; alleen lezen).
Ontbreken ze, dan toont de app die blokken niet.

**Vol laden, formules en herstellen**: de stand staat in `instellingen.volLaden`, `instellingen.formulesVanaf` en `instellingen.herstel`, met kant-en-klare zinnen in `regels`. Zonder die velden toont de app de blokken niet.
De app vult zelf nooit formules in zonder dat de gebruiker erom vraagt. *Formules opnieuw opbouwen* geeft vanaf 2027 bij verkoop `p` en met zonnebonus `(p+0.02)*1.10`: de kale marktprijs, zoals Zonneplan die aan particulieren betaalt. De terugleveropslag telt alleen mee bij de zonnebonus. Gelijk aan het voorstel van RESS build 78.

Tijdens een leersessie stuurt de app alleen `ververs`; op `accugezondheid/cmd` alleen `stop` en `grafiek`.

### Accu-lijn per kwartier

- `soc`: doel of ondergrens van het blok (laden: doel, ontladen: einddoel, wachten: minimum).
- `gemeten`: gemeten SoC in dat kwartier (alleen verleden, door de flow bewaard), anders `null`.
- `prognose`: verwachte SoC vanaf nu, berekend vanaf de actuele SoC. Laden stijgt tot het doel, ontladen daalt tot het doel,
  wachten blijft gelijk en komt niet onder het minimum. Morgen gaat verder vanaf de stand om middernacht.
- De app tekent `gemeten` doorgetrokken en `prognose` gestreept, met `status.minSoc` als gele stippellijn.
  Zonder deze velden (oudere flow) tekent de app geen accu-lijn.

## Rollen in `robosoft/ress/accounts/lijst`

- `rol` per account (`beheerder`, `gebruiker` of `gast`) bepaalt wat iemand in de app mag. Dat staat vast en is vanaf app build 84 gelijk aan het dashboard:
  een gast ziet alles en bedient niets, een gebruiker bedient alles behalve instellingen, accounts en de accutest, een beheerder mag alles.
- Het veld `rechten` en de opdracht `recht` (app build 83) zijn vervallen. RESS heeft ze nooit gestuurd; de app leest ze niet meer.
- De app dwingt dit af. Opdrachten aan RESS en aan de laadpaal vermelden niet wie ze geeft.

## Pincode vergeten: `robosoft/ress/accounts/herstel` en `/antwoord` (vanaf RESS build 76, toegangsmodule 1.4.0)

- De knop staat er alleen als `accounts/lijst` `herstel: true` heeft. Vraag: `{ stap, id, apparaat, ref, ... }` met `stap` `vraag`, `controleren`, `kiezen` of `hulp`; de app verwerkt alleen het antwoord met zijn eigen `ref`.
- `instellen` in het antwoord op het inloggen (`soort`: `eerste`, `bestaand` of `tijdelijk`): de app vraagt een eigen pincode en herstelgegevens en stuurt die met `stap: "kiezen"`. Bij `tijdelijk` ben je pas daarna ingelogd.
- `accounts/lijst`: `vergeten` zijn de open meldingen voor beheerders. Is `pinTs` van een account later dan het moment waarop de app de pincode bewaarde, dan wist de app de bewaarde pincode en de vingerafdruk.
- Beheerders sturen `oppakken`, `vergetenAfwijzen` of `tijdelijk` naar `accounts/opdracht`. De tijdelijke pincode staat alleen in dat antwoord; de app toont hem één keer.
- De app bewaart geboortedatum, antwoord en tijdelijke pincode nooit.
