[English](README.md) · **Nederlands** · [Deutsch](README.de.md) · [Français](README.fr.md) · [Español](README.es.md)

# RESS-app – Android-app voor Victron met Cerbo GX

Android-app voor een Victron-installatie met Cerbo GX, thuisaccu en EV Charging Station. De app toont live gegevens van de Cerbo, statistieken en de planning, bedient de laadpaal en werkt samen met RESS, de eigen sturing op de Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **Niet van Victron:** RESS is een eigen project van RoboSoftNL. Het is geen product van Victron Energy en is er niet door goedgekeurd of ondersteund. Victron, Cerbo GX en VRM zijn namen van Victron Energy.

*RESSS* in het logo staat voor RoboSoftNL Energy Storage System Solution.

> **Let op:** deze README beschrijft Pre-release 1.0.0 · Build <!--build-->93<!--/build-->. De schermafdrukken komen uit de app zelf, met voorbeeldgegevens. De schermen van de app zijn in het Nederlands; de handleiding in de app is er in vijf talen.

### Laatste wijzigingen

| Build | Wijzigingen |
| --- | --- |
| 93 | Klaar voor RESS build 82 en 83. **Laden zonder net**: valt de stroom van het net uit, dan laadt de auto niet en zegt de app waarom. Met *Toch laden uit de accu* kies je zelf tot hoever de accu leeg mag. **Snel instellen** bij *Omvormers*: kies je omvormers, zekeringen en accu's, dan rekent RESS de vermogens uit. **Jouw opstelling**: zien hoe huis en auto zijn aangesloten, en de grens per fase en de ingangsstroom wijzigen, altijd met een bevestiging. De *Laadpaal max* komt nu van RESS. **Externe apparaten**: zelf toevoegen, de eigen webpagina openen, en het wifi-signaal en de batterij bovenaan. **VRM**: wanneer de geschiedenis het laatst is opgehaald. **Minimum SoC** is 5 tot en met 100% (dit alles vanaf RESS build 82). **Verbruik van de laatste uren meewegen**: de planning let op wat je huis nu verbruikt; bij *Status* staat *Verbruik nu* (vanaf RESS build 83). De laadtoestand heet nu overal *SoC*. Handleiding en readme hebben afbeeldingen van de nieuwe schermen. |
| 92 | Klaar voor RESS build 82. **Verloop** bij *Planning*: per dag en per kwartier wat er echt gebeurde naast wat gepland was, met de reden als het anders ging. **Waarschuwing**: laadt of ontlaadt de accu niet zoals gepland, dan meldt de app dat op elke pagina en bij *Status* (beide vanaf RESS build 80). **Starttijd aanpassen vanaf** bij *Cyclusmarges*: zo verschuift de planning niet meer voor een paar tienden van een cent. Bij handmatig laden rekent de app met het vermogen dat de accu echt haalt (beide vanaf RESS build 81). **Node-RED herstarten** bij *Instellingen*, alleen voor een beheerder (vanaf RESS build 82). **Logboek**: kies een dag en tik op *Tonen* of *Opslaan*; de regels staan nu in een eigen venster. |
| 91 | Klaar voor RESS build 79. **Externe apparaten** (alleen beheerder): eigen apparaten, zoals bij een warmtepomp, koppelen en zien wat ze meten. **Accustand van de auto**: met een OBD2-dongle vult *Accu bij aanvang* zichzelf in, en *Gegevens uit de auto* toont de rest. **Zonnebonus**: een maximum per jaar, met bij *Status* hoeveel er al meetelt. **SD-kaart**: de oudste maand en wanneer de kaart bijna vol is. Deze vier werken vanaf RESS build 78. **Verbinding**: komt wifi of VPN terug, dan stapt de app vanzelf over van VRM, en een melding zegt wat je kunt doen. **Backup**: je kiest altijd zelf waar hij komt. **Widgets**: de laadpaalwidget hoort nu vanzelf bij wie als eerste inlogt en mag bedienen, ook bij een beheerder en na het terugzetten van een backup. Hoort hij nog bij niemand, dan staat er *Geen account*. De cijfers op beide widgets worden altijd elk kwartier ververst. |

Oudere builds staan in [docs/wijzigingen.md](docs/wijzigingen.md) (Nederlands).

## Inhoud

- [De app in het kort](#de-app-in-het-kort)
- [Wat heb je nodig](#wat-heb-je-nodig)
- [Installeren](#installeren)
- [1. Dashboard](#1-dashboard)
- [2. Statistieken](#2-statistieken)
- [3. DESS en RESS-planning](#3-dess-en-ress-planning)
- [4. JK-BMS en Accugezondheid](#4-jk-bms-en-accugezondheid)
- [5. Laadpaal](#5-laadpaal)
- [6. RESS](#6-ress)
- [7. Instellingen](#7-instellingen)
- [8. Verbinding](#8-verbinding)
- [9. Inloggen en rollen](#9-inloggen-en-rollen)
- [10. Widgets](#10-widgets)
- [Veiligheid](#veiligheid)
- [Voor ontwikkelaars](#voor-ontwikkelaars)
- [Licentie](#licentie)

---

## De app in het kort

De app heeft twee delen. Met de knop linksboven wissel je tussen **ESS** (groen) en **RESS** (oranje).

| Deel | Pagina | Waarvoor |
| --- | --- | --- |
| ESS | Dashboard | Net, verbruik, zon, accu, laadpaal en omvormers, live in tegels |
| ESS | Statistieken | Energie en net per kwartier, uur of dag, de verwachting en *History* |
| ESS | DESS / RESS | Wat de accu wanneer gaat doen en wat stroom dan kost |
| ESS | JK-BMS | Cellen, limieten, alarmen en de gezondheid van de accu |
| ESS | Laadpaal | Laden met de hand, met een timer of slim |
| RESS | Status, Bediening, Planning, Analyse | Zien en bedienen wat RESS doet |

- **Verbinding** (midden bovenin): *Lokaal*, *VPN* of *VRM*. Tik erop om opnieuw te verbinden.
- Het **tandwiel** opent *Instellingen*. De **?** rechts ernaast opent de uitleg van de pagina die open staat; ook op het inlogscherm.
- **Vegen** wisselt van pagina, **omlaag trekken** ververst, **2 seconden vasthouden** vergrendelt.

<img src="app/src/main/assets/handleiding/beeld/app.png" width="280" alt="Uitleg bij de pagina"> <img src="docs/readme/handleiding.png" width="280" alt="De hele handleiding">

Achter de **?** staat korte uitleg in tekst; met een veeg zie je die van de andere pagina's. De hele handleiding open je onderin *Instellingen*. Die heeft afbeeldingen, links tussen de onderwerpen en links naar de pagina in de app, als jouw rol die mag openen. Er zijn drie tabbladen: *Pagina's*, *Zo doe je dat* (stappenplannen) en *Meldingen*. Zoeken gaat door alles heen. De taal kies je bovenin; de app begint met de taal van je telefoon.

## Wat heb je nodig

| Onderdeel | Nodig voor |
| --- | --- |
| Android 8 of nieuwer | de app |
| Victron Cerbo GX met **MQTT on LAN** aan | alles |
| **RESS** op de Cerbo met de toegangsmodule (build 56 of nieuwer) | inloggen met naam en pincode, en alles van RESS |
| RESS build 60 of nieuwer | statistieken van de Cerbo zelf in plaats van VRM |
| RESS build 68 of nieuwer | Slim laden, Accugezondheid, History, Morgen en de verwachting |
| RESS build 69 of nieuwer | blokkade tijdens een leersessie, *RESS staat uit*, de voorlopige planning en het ingestelde tempo van verversen |
| RESS build 70 of nieuwer | het systeemrendement en de omvormers bij Instellingen, de uitkomst na herberekenen, een backup maken en terugzetten, en de melding *RESS is nog niet ingesteld* |
| RESS build 71 of nieuwer | bij de thuisaccu het volgende laad- of ontlaadmoment tijdens het wachten |
| RESS build 72 of nieuwer | een backup terugzetten op een lege Cerbo, en elk verschil apart in de lijst |
| RESS build 73 of nieuwer | backups op de Cerbo, een USB-stick of SD-kaart, de bedragen bij Statistieken, en de laadtimer in RESS zelf |
| RESS build 75 of nieuwer | de geplande auto in Statistieken en de planning, uitleg bij ontbrekende prijzen, de laadgrafiek, het logboek, wekelijks vol laden, formules met een ingangsdatum en bedragen herstellen |
| RESS build 76 of nieuwer | pincode vergeten, de tijdelijke pincode en Slim laden aan één stuk |
| RESS build 77 of nieuwer | het buildnummer van RESS naast dat van de app |
| RESS build 78 of nieuwer | de versienaam van RESS naast het buildnummer, externe apparaten, de accustand uit de auto, een maximum voor de zonnebonus en de oudste maand op de SD-kaart |
| RESS build 80 of nieuwer | het verloop van een dag (werkelijk naast gepland) en de waarschuwing als de accu de planning niet volgt |
| RESS build 81 of nieuwer | *Starttijd aanpassen vanaf*, en rekenen met het laadvermogen dat de accu echt haalt |
| RESS build 82 of nieuwer | Node-RED herstarten vanuit de app, laden zonder net, *Snel instellen*, *Jouw opstelling*, en externe apparaten zelf toevoegen |
| RESS build 83 of nieuwer | *Verbruik van de laatste uren meewegen*, en de ingangsstroom van de omvormers zien en wijzigen |
| Victron EV Charging Station | Laadpaal en Slim laden |
| Een VPN zoals Tailscale | onderweg bedienen |
| VRM-account met access token | onderweg kijken zonder VPN, en de planning van DESS |

Met een oudere RESS laat de app weg wat er nog niet is.

## Installeren

1. Download de nieuwste APK onder **Releases** (`RESS-App_…_build<nr>_….apk`) en installeer hem. Sta installeren uit onbekende bron toe.
2. Zet op de Cerbo bij *Instellingen > Services > MQTT* de optie *MQTT on LAN* aan.
3. Open de app thuis op wifi en tik op **Verbinding instellen**. Vul het adres van de Cerbo in, met gebruikersnaam en wachtwoord. Heb je een backup uit de app of van het dashboard? Tik dan op **Backup terugzetten**.
4. Tik op je naam en vul je pincode in. Staat je naam er niet, zoals bij een beheerder? Houd dan het scherm 5 seconden vast.
5. VPN, VRM en de rest vult de beheerder in bij *Instellingen > Verbinding*. Elk onderdeel heeft een knop **Test**.

Alleen de app bekijken? Tik na het installeren op **Demo bekijken**. Daar is geen Cerbo, VRM of account voor nodig.

Een nieuwe build installeer je gewoon over de oude heen; je instellingen blijven staan.

---

## 1. Dashboard

<img src="app/src/main/assets/handleiding/beeld/dash.png" width="300" alt="Dashboard">

- **Net**: vermogen per fase, met *Van* en *Naar* van vandaag en het bedrag tegen de kwartierprijzen. Een minteken is opbrengst.
- **Verbruik** en **Zon**: nu en vandaag.
- **Accu**: laadtoestand, spanning, stroom en temperatuur. Rood is laden, groen is ontladen, oranje is niets doen. Onderaan staat wanneer de accu zijn doel of minimum bereikt.
- **Laadpaal**: vermogen, status, en de kWh en kosten van de sessie.
- **ESS / Inverter**: wat de omvormers aan de accukant doen.

Welke tegels je ziet, hoe breed en in welke volgorde, kiest de beheerder bij *Instellingen > Dashboard-tegels*.

## 2. Statistieken

<img src="app/src/main/assets/handleiding/beeld/stats.png" width="300" alt="Statistieken"> <img src="app/src/main/assets/handleiding/beeld/stats2.png" width="300" alt="History">

Kies *Gisteren*, *Vandaag*, *Morgen*, *Week* of *Maand*. De pagina begint altijd op Vandaag. De knoppen blijven staan als je schuift; de onderdelen eronder tik je open en dicht. Bij *Statistieken* veeg je eerst langs de knoppen, van *Gisteren* tot en met *History*.

- **Energie**: verbruik (paars), laadpaal (geel), zon (oranje), accu laden (rood) en ontladen (groen). De blauwe lijn is de accu. Onder de grafiek staat van elk onderdeel het totaal.
- **Net**: afname boven de nullijn (rood), teruglevering eronder (groen).
- **Verwachting**: gearceerde balken en stippellijnen komen van RESS. *Morgen* is grijs tot de tarieven bekend zijn. Onderin de pagina staan de bron en de uitleg.
- **Bedragen**: wat je betaalde en ontving, en wat verbruik, laadpaal, zon en accu daarvan kostten of opbrachten.
- **12u/24u**: de hele dag, of 6 uur voor tot 6 uur na nu.
- **History**: een dag terugkijken met wat je betaalde en ontving, en het voordeel van zon en accu. Bij een laadsessie staat een grafiek van het laadvermogen.

| Gegeven | Thuis of via VPN | Onderweg zonder VPN |
| --- | --- | --- |
| Statistieken, bedragen, laadtoestand | Cerbo, elke minuut | laatst ontvangen van de Cerbo, de rest VRM |
| Kwartierprijzen | Cerbo | laatst ontvangen van de Cerbo, anders VRM |
| DESS-planning | VRM, alleen als DESS stuurt | VRM, alleen als DESS stuurt |

## 3. DESS en RESS-planning

<img src="app/src/main/assets/handleiding/beeld/dess.png" width="300" alt="Planning">

Het middelste tabblad heet **DESS** (groen, Victron stuurt via VRM) of **RESS** (oranje, de eigen planning), naar wat er actief is.

- **Laadplanning en accu-prognose**: laden, ontladen, laadpaal en zon per kwartier. Volle balken zijn gemeten, lichte zijn gepland. De blauwe lijn is de accu, met de minimale laadtoestand als stippellijn.
- **Energieprijzen**: inkoop (rood) en verkoop (groen), met het tarief van nu. Laadblokken zijn licht rood, ontlaadblokken licht groen.
- **Morgen** komt zodra de prijzen bekend zijn, meestal na 13:00. Ontbreken de prijzen, dan staat er waarom en wanneer RESS het weer probeert.

## 4. JK-BMS en Accugezondheid

<img src="app/src/main/assets/handleiding/beeld/jk.png" width="300" alt="JK-BMS"> <img src="app/src/main/assets/handleiding/beeld/gez.png" width="300" alt="Accugezondheid">

**JK-BMS** toont wat de Cerbo van de accu doorgeeft: cellen, limieten, laadsturing, alarmen en historie. Dit is alleen om te kijken.

**Accugezondheid** meet hoeveel er nog in de accu past. Daarvoor is er een *leersessie*: de accu gaat een keer helemaal vol, leeg en weer vol.

- Kies *Snelste*, *Voordeligste* of *Nu starten*. Je ziet vooraf de tijden, de kosten en het verloop.
- Let op **Geen reserve**: in die tijd is er bij stroomuitval bijna geen stroom.
- Met *Overnemen* zet je het gemeten rendement en de capaciteit in RESS.
- *Rendement omvormers* laat per maand zien hoeveel er bij laden en ontladen overblijft (vanaf RESS build 77).
- Zolang een leersessie loopt zijn alle knoppen in de app grijs. Kijken en de leersessie stoppen kan wel.
- Bedienen kan alleen de beheerder, thuis of via VPN.

## 5. Laadpaal

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="210" alt="Laadpaal met Slim laden"> <img src="app/src/main/assets/handleiding/beeld/ev2.png" width="210" alt="Geen net: de auto laadt niet"> <img src="app/src/main/assets/handleiding/beeld/ev3.png" width="210" alt="Laden uit de accu">

- **Start laden** en **Stop laden**, met de laadstroom per ampère.
- **Start/stop** en **Stop**: een timer met begin- en eindtijd. Hij kan op de Cerbo lopen, dan hoeft je telefoon niet aan te staan. Vanaf RESS build 73 zit dat in RESS zelf; alleen met een oudere RESS heb je de losse flow in de map `nodered` nodig.
- **Laadvoorstel**: vul de kWh in en kies een van de goedkoopste perioden. In de prijsgrafiek kun je het laadblok verslepen.
- **Slim laden**: kies de auto, vul in hoe vol hij is en wanneer hij klaar moet zijn. RESS laadt op de goedkoopste kwartieren. Het is dezelfde planning als op het dashboard. De auto laadt aan één stuk; in de duurste kwartieren op 6 A. Met een OBD2-dongle in de auto en een lezer bij de laadpaal komt de accustand vanzelf uit de auto (vanaf RESS build 78).
- **Laden zonder net**: valt de stroom van het net uit, dan draait het huis op de accu en laadt de auto niet. Moet hij toch laden, tik dan op *Toch laden uit de accu* en kies tot hoever de accu leeg mag. Je ziet vooraf hoeveel de auto krijgt en hoe lang het huis daarna nog stroom heeft (vanaf RESS build 82).
- **Klaar of eerder gestopt**: onder de status staat waarom het laden stopte of nog doorgaat. Na afloop gaat de stand vanzelf naar *Uit*.
- **Kosten** per kwartier en in totaal.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="Status"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="RESS Bediening"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Planning"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Analyse"> <img src="app/src/main/assets/handleiding/beeld/rplan2.png" width="210" alt="Verloop">

- **Status**: wat RESS doet, waarom en wat er hierna komt, met een regel per apparaat. Ook hoeveel zonnebonus er dit jaar al meetelt, als er een maximum is. Volgt de accu de planning niet, dan staat dat bovenaan in een rood kader. Verbruikt je huis veel meer of minder dan normaal, dan staat dat bij *Verbruik nu* (vanaf RESS build 83).
- **Bediening**: Dynamic ESS en zonnebonus aan of uit, en handmatig laden, ontladen of wachten met een aftelklok.
- **Planning**: de prijzen van twee dagen met de blokken, de accu en de cycli. Het laden van de auto is roze. Met **Verloop** zie je per dag en per kwartier wat er echt gebeurde naast wat gepland was.
- **Analyse**: de controles van RESS, het ontlaadplan en de laatste 25 meldingen.
- **Instellingen** (tandwiel, alleen beheerder): dezelfde velden als op het dashboard. Na *Opslaan* meldt de app of RESS de waarden heeft bewaard. Hier staan ook formules met een ingangsdatum, bedragen herstellen, wekelijks vol laden, een maximum voor de zonnebonus, externe apparaten en het logboek. Met **Snel instellen** kies je omvormers, zekeringen en accu's en rekent RESS de vermogens uit; bij **Jouw opstelling** zie je hoe alles is aangesloten en wijzig je de grens per fase (vanaf RESS build 82).

Bedienen werkt met *Lokaal* en *VPN*. Via *VRM* zie je de laatst bekende gegevens.

## 7. Instellingen

<img src="app/src/main/assets/handleiding/beeld/set.png" width="210" alt="Instellingen van ESS"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="210" alt="Instellingen van RESS"> <img src="app/src/main/assets/handleiding/beeld/rset2.png" width="210" alt="Externe apparaten"> <img src="app/src/main/assets/handleiding/beeld/rset3.png" width="210" alt="Snel instellen"> <img src="app/src/main/assets/handleiding/beeld/rset4.png" width="210" alt="Jouw opstelling">

| Blok | Wat je er regelt |
| --- | --- |
| Profiel | eigen pincode, vingerafdruk of gezicht, naam op het inlogscherm |
| Verbinding | Lokaal, VPN en VRM, en de laadtimer op de Cerbo |
| Accounts | aanvragen goedkeuren, gebruikers beheren |
| App-opties | hoe lang de app open blijft, bevestiging bij belangrijke knoppen |
| Dashboard-tegels en Widget | indeling van het dashboard en de widgets |
| Backup | backups maken en terugzetten: op de Cerbo, een USB-stick, SD-kaart of deze telefoon; uitwisselbaar met het dashboard |
| SD-kaart | toestand van de kaart in de Cerbo, oudste maand, wanneer hij bijna vol is, afmelden en ontbrekende geschiedenis terugzetten |
| App resetten | alles op deze telefoon wissen |
| Node-RED | RESS op de Cerbo opnieuw starten als het niet goed meer reageert |

Onderaan staan **Handleiding**, **Vergrendelen**, **Afmelden** en de build van de app en van RESS. Een gebruiker of gast ziet alleen Profiel.

## 8. Verbinding

De app probeert eerst *Lokaal*, dan *VPN* en dan *VRM*. Een VPN geldt als een directe verbinding: alles werkt dan zoals thuis. Komt wifi of VPN terug, dan stapt de app vanzelf over van *VRM*.

- **Poort**: standaard 1883, met TLS 8883.
- **Tailscale op de Cerbo** (niet van Victron, op eigen verantwoording):
  1. Maak een account bij Tailscale en log in met de Tailscale-app op je telefoon.
  2. Zet [SetupHelper](https://github.com/kwindrem/SetupHelper) op de Cerbo: plaats `venus-data-SetupHelperInstall.tgz`, niet uitgepakt, in de hoofdmap van een lege USB-stick, steek die in de Cerbo en start hem opnieuw op.
  3. Open op de Cerbo, in de oude weergave (*Classic UI*), *Settings > Package manager* en installeer [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Zet daarna *Settings > General > Remote access via tailscale > Allow remote connections* aan.
  4. Open de link op het scherm en verbind de Cerbo met hetzelfde account. Zet bij Tailscale voor de Cerbo *Disable key expiry* aan, anders moet je hem na 180 dagen opnieuw aanmelden.
  5. Vul het Tailscale-adres van de Cerbo in bij *VPN* en tik op **Test**. Poorten openzetten in je router is niet nodig; doe dat ook niet.
- **Andere app**: gegevens tot 5 minuten oud blijven staan als je terugkomt; de verbinding herstelt op de achtergrond.
- **Tempo**: hoe vaak gegevens verversen stel je op het dashboard in (*Instellingen > 8. Dataverbruik*).

## 9. Inloggen en rollen

<img src="app/src/main/assets/handleiding/beeld/inloggen.png" width="300" alt="Inlogscherm"> <img src="docs/readme/rollen.png" width="300" alt="Rollen en rechten">

De app gebruikt de accounts van de Cerbo, dezelfde als het dashboard. Inloggen kan alleen thuis of via VPN.

| Rol | Wat mag het |
| --- | --- |
| Beheerder | alles, met Authenticator-code en pincode |
| Gebruiker | kijken en alles bedienen, ook de timer, Slim laden en RESS |
| Gast | alles zien, niets bedienen |

- Wat een rol mag, staat vast en is gelijk aan het dashboard. Een andere rol geeft de beheerder bij *Accounts*. In de app staat het bij elke pagina met bediening achter de **?**, en als overzicht in de handleiding bij *Rollen en rechten*.
- Staat RESS uit op de Cerbo, dan toont de app *RESS staat uit* in plaats van oude gegevens. Laden starten kan dan niet, stoppen wel; de statistieken lopen door.
- Instellingen, accounts, externe apparaten en leersessies zijn alleen voor de beheerder. Bij een gast zijn alle knoppen grijs; een tik legt uit waarom.
- De app vergrendelt na 5, 15 of 30 minuten zonder aanraking. Daarna is alleen de pincode nodig, en na 1 uur ook weer de Authenticator-code.
- Een nieuw account vraag je aan op het startscherm van het dashboard; de beheerder keurt het goed.
- **Pincode vergeten?** (vanaf RESS build 76): herstel hem met je geboortedatum en je controlevraag. Lukt dat niet, dan stuurt de app een melding en geeft een beheerder je een tijdelijke pincode, die 24 uur werkt.
- Beheerders staan standaard niet op het inlogscherm; 5 seconden vasthouden toont alle namen. Bij *Profiel* kiest ieder dit voor zichzelf, per telefoon. Er blijft altijd minstens één naam zichtbaar.
- **Demo bekijken** toont de app met verzonnen gegevens, zonder account of verbinding. Handig om de app aan anderen te laten zien: de knoppen werken, maar er wordt niets echt bediend.

## 10. Widgets

- **Laadpaal**: status met knoppen om te starten en te stoppen, met de rechten van een account. Dat is vanzelf het account dat als eerste inlogt en mag bedienen; een beheerder kan een ander kiezen. Is er geen stroom van het net, dan gaat starten en stoppen alleen op de pagina Laadpaal.
- **Accu**: laadtoestand, vermogen, spanning en stroom.

---

## Veiligheid

- De Cerbo controleert elke pincode; na 5 foute pogingen is een account 15 minuten geblokkeerd.
- Wachtwoorden en tokens staan versleuteld op de telefoon, met een sleutel uit de Android Keystore.
- Zonder inloggen is van een ingestelde verbinding niets te zien of te kopiëren.
- Een opdracht die RESS weigert, wordt als geweigerd gemeld en niet vanzelf herhaald.

## Voor ontwikkelaars

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (widgets) en WorkManager.

- De workflow *Testversie bouwen* start je met de hand op een branch. Hij maakt een ondertekende APK als concept bij de releases, dus nog niet openbaar.
- Een push naar `main` bouwt niets, maar zet de geteste versie van dezelfde commit openbaar als release `build-N`.
- De workflow *Oude downloads wissen* laat alleen de nieuwste 10 builds bij de releases staan. Hij draait nooit vanzelf; je start hem met de hand.
- De APK is ondertekend met een eigen sleutel, zodat een update over de vorige versie heen past. Die sleutel staat niet in de repository, maar in de afgeschermde *Actions secrets* `RELEASE_KEYSTORE_BASE64` en `RELEASE_KEYSTORE_PASSWORD`. Bouw je de app zelf, dan onderteken je met je eigen sleutel.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) beschrijft de MQTT-berichten tussen de app en RESS.
- De handleiding staat in `app/src/main/assets/handleiding`, met een bestand per taal en de afbeeldingen in `beeld`. Nederlands is de basis. Links schrijf je als `[tekst](pagina.onderdeel)` of `[tekst](app:pagina)`.
- `python3 tools/documentatie.py` controleert of de handleiding en de readme's in alle talen gelijk lopen; `--build N` zet het buildnummer; `tools/pdf.py` maakt pdf's van de readme en de handleiding.
- Bij elke build worden de vijf readme's en de handleiding in vijf talen bijgewerkt, in dezelfde commit.

## Licentie

RESS valt onder de [MIT-licentie](LICENSE): je mag de code gebruiken, aanpassen en delen, als je de licentietekst erbij laat staan. De licenties van gebruikte onderdelen staan in [licenties.txt](app/src/main/assets/licenties.txt), en in de app onderin *Instellingen* bij *Licenties*.
