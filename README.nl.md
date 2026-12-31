[English](README.md) · **Nederlands** · [Deutsch](README.de.md) · [Français](README.fr.md) · [Español](README.es.md)

# RESSS – Android-app voor Victron met Cerbo GX

Android-app voor een Victron-installatie met Cerbo GX, thuisaccu en EV Charging Station. De app toont live gegevens van de Cerbo, statistieken en de planning, bedient de laadpaal en werkt samen met RESS, de eigen sturing op de Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **Niet van Victron:** RESS is een eigen project van RoboSoftNL. Het is geen product van Victron Energy en is er niet door goedgekeurd of ondersteund. Victron, Cerbo GX en VRM zijn namen van Victron Energy.

> **Let op:** deze README beschrijft build <!--build-->89<!--/build-->. De schermafdrukken komen uit de app zelf, met voorbeeldgegevens. De schermen van de app zijn in het Nederlands; de handleiding in de app is er in vijf talen.

### Laatste wijzigingen

| Build | Wijzigingen |
| --- | --- |
| 89 | Klaar voor RESS build 77. **Statistieken**: onder de grafiek met energie staat achter elk onderdeel het totaal, bij *Morgen* de verwachting, en achter de accu de stand. **Accugezondheid**: het rendement van de omvormers per maand, voor laden, ontladen en samen. **Instellingen van RESS**: drie velden die RESS niet meer gebruikt, zijn weg. De accucapaciteit is 1 tot en met 1000 kWh; staat hij op 0, dan zie je bij *Planning* waarom er geen planning is. Vegen gaat eerst langs de knoppen, van *Gisteren* tot en met *History*, en dan pas naar een andere pagina. **Demo**: bijgewerkt met de nieuwe onderdelen. |
| 88 | Klaar voor RESS build 73 tot en met 76. **Backup**: *Exporteren* heet nu *Backup*. Je bewaart backups op de Cerbo (hoogstens 5), op een USB-stick of SD-kaart, of op je telefoon, en zet ze terug, ook op een lege Cerbo. **SD-kaart** en **logboek** voor de beheerder, met een melding als er iets mis is. **Pincode vergeten**: herstellen met je geboortedatum en controlevraag, of met een tijdelijke pincode van de beheerder. Wijzigt je pincode ergens anders, dan vervallen de oude pincode en de vingerafdruk op de telefoon. **Statistieken**: bedragen per periode, onderdelen die je open en dicht tikt, vaste knoppen, en de geplande auto in de verwachting. **History**: alles begint dicht, met een grafiek van het laden. **Laadpaal**: je ziet waarom het laden stopte of doorgaat, een melding als Slim laden te vroeg stopt, en daarna staat de stand op *Uit*. In de planning van RESS is het laden van de auto roze. **Prijzen**: uitleg als ze ontbreken, formules met een ingangsdatum en bedragen herstellen. **Wekelijks vol laden** en automatisch bijstellen staan bij de instellingen van RESS. De **build van RESS** staat naast die van de app (het getal volgt vanaf RESS build 77). |
| 86 | **Eén exportbestand voor app en dashboard** (vanaf RESS build 70): wat je in de app exporteert, kun je op het dashboard importeren, en andersom. Het bestand is versleuteld met je eigen pincode; een apart wachtwoord en een einddatum zijn er niet meer. Je ziet eerst wat er wijzigt, en pas na *Overnemen* en de vraag *Ben je zeker?* verandert er iets. De app zet zijn eigen instellingen erbij; het dashboard slaat dat deel over. Bestanden uit een oudere build van de app werken niet meer. **Nieuwe telefoon**: op elk scherm tot en met de eerste inlog staat *Importeren uit een bestand*. Met een bestand uit de app is de verbinding meteen klaar. Bij een bestand van het dashboard vul je eerst het adres van de Cerbo in; na het inloggen als beheerder gaat het importeren verder. **Lege Cerbo** (vanaf RESS build 72): is er nog geen beheerder, dan zet de app de instellingen van RESS en de beheerder uit het bestand erop. **Slim laden**: *Start timer* wacht op de nieuwe berekening als je net iets hebt gewijzigd; is er dan te weinig tijd, dan opent de keuze vanzelf. **History**: een aangetikte balk schuift naar boven, en de datum en pijlen blijven staan. Zo blader je met hetzelfde onderdeel open door de dagen. **Demo**: de tabel met losse cellen bij JK-BMS is weg, omdat niet elke accu die doorgeeft. **Laadpaal**: je keuzes worden pas bij *Start timer* opgeslagen, zoals op het dashboard; start je niet, dan vervallen ze zodra je naar een andere pagina gaat (bij *Slim laden* vanaf RESS build 71). Staat er op het dashboard een planning klaar die nog niet gestart is, dan zie je dat. **Instellingen van RESS**: opslaan kan pas als de instellingen van de Cerbo binnen zijn, en wat je typt blijft staan als er intussen nieuwe gegevens komen. **Nieuwe toegangsmodule**: staat er een klaar, dan krijgt een beheerder een melding met de knop *Installeren* (vanaf RESS build 70). |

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
| Victron EV Charging Station | Laadpaal en Slim laden |
| Een VPN zoals Tailscale | onderweg bedienen |
| VRM-account met access token | onderweg kijken zonder VPN, en de planning van DESS |

Met een oudere RESS laat de app weg wat er nog niet is.

## Installeren

1. Download de nieuwste APK onder **Releases** (`RESS-App_…_build<build>_….apk`) en installeer hem. Sta installeren uit onbekende bron toe.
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

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="300" alt="Laadpaal met Slim laden">

- **Start laden** en **Stop laden**, met de laadstroom per ampère.
- **Start/stop** en **Stop**: een timer met begin- en eindtijd. Hij kan op de Cerbo lopen, dan hoeft je telefoon niet aan te staan. Vanaf RESS build 73 zit dat in RESS zelf; alleen met een oudere RESS heb je de losse flow in de map `nodered` nodig.
- **Laadvoorstel**: vul de kWh in en kies een van de goedkoopste perioden. In de prijsgrafiek kun je het laadblok verslepen.
- **Slim laden**: kies de auto, vul in hoe vol hij is en wanneer hij klaar moet zijn. RESS laadt op de goedkoopste kwartieren. Het is dezelfde planning als op het dashboard. De auto laadt aan één stuk; in de duurste kwartieren op 6 A.
- **Klaar of eerder gestopt**: onder de status staat waarom het laden stopte of nog doorgaat. Na afloop gaat de stand vanzelf naar *Uit*.
- **Kosten** per kwartier en in totaal.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="Status"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="RESS Bediening"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Planning"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Analyse">

- **Status**: wat RESS doet, waarom en wat er hierna komt, met een regel per apparaat.
- **Bediening**: Dynamic ESS en zonnebonus aan of uit, en handmatig laden, ontladen of wachten met een aftelklok.
- **Planning**: de prijzen van twee dagen met de blokken, de accu en de cycli. Het laden van de auto is roze.
- **Analyse**: de controles van RESS, het ontlaadplan en de laatste 25 meldingen.
- **Instellingen** (tandwiel, alleen beheerder): dezelfde velden als op het dashboard. Na *Opslaan* meldt de app of RESS de waarden heeft bewaard. Hier staan ook formules met een ingangsdatum, bedragen herstellen, wekelijks vol laden en het logboek.

Bedienen werkt met *Lokaal* en *VPN*. Via *VRM* zie je de laatst bekende gegevens.

## 7. Instellingen

<img src="app/src/main/assets/handleiding/beeld/set.png" width="300" alt="Instellingen van ESS"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="300" alt="Instellingen van RESS">

| Blok | Wat je er regelt |
| --- | --- |
| Profiel | eigen pincode, vingerafdruk of gezicht, naam op het inlogscherm |
| Verbinding | Lokaal, VPN en VRM, en de laadtimer op de Cerbo |
| Accounts | aanvragen goedkeuren, gebruikers beheren |
| App-opties | hoe lang de app open blijft, bevestiging bij belangrijke knoppen |
| Dashboard-tegels en Widget | indeling van het dashboard en de widgets |
| Backup | backups maken en terugzetten: op de Cerbo, een USB-stick, SD-kaart of deze telefoon; uitwisselbaar met het dashboard |
| SD-kaart | toestand van de kaart in de Cerbo, afmelden en ontbrekende geschiedenis terugzetten |
| App resetten | alles op deze telefoon wissen |

Onderaan staan **Handleiding**, **Vergrendelen**, **Afmelden** en de build van de app en van RESS. Een gebruiker of gast ziet alleen Profiel.

## 8. Verbinding

De app probeert eerst *Lokaal*, dan *VPN* en dan *VRM*. Een VPN geldt als een directe verbinding: alles werkt dan zoals thuis.

- **Poort**: standaard 1883, met TLS 8883.
- **Tailscale op de Cerbo** (niet van Victron, op eigen verantwoording):
  1. Maak een account bij Tailscale en log in met de Tailscale-app op je telefoon.
  2. Zet [SetupHelper](https://github.com/kwindrem/SetupHelper) op de Cerbo: plaats `venus-data-SetupHelperInstall.tgz`, niet uitgepakt, in de hoofdmap van een lege USB-stick, steek die in de Cerbo en start hem opnieuw op.
  3. Open op de Cerbo, in de oude weergave (*Classic UI*), *Settings > Package manager* en installeer [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Zet daarna *Settings > General > Remote access via tailscale > Allow remote connections* aan.
  4. Open de link op het scherm en verbind de Cerbo met hetzelfde account. Zet bij Tailscale voor de Cerbo *Disable key expiry* aan, anders moet je hem na 180 dagen opnieuw aanmelden.
  5. Vul het Tailscale-adres van de Cerbo in bij *VPN* en tik op **Test**. Poorten openzetten in je router is niet nodig; doe dat ook niet.
- **Andere app**: gegevens tot 5 minuten oud blijven staan als je terugkomt; de verbinding herstelt op de achtergrond.
- **Tempo**: hoe vaak gegevens verversen stel je op het dashboard in (*Instellingen > 8. Verversen*).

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
- Instellingen, accounts en leersessies zijn alleen voor de beheerder. Bij een gast zijn alle knoppen grijs; een tik legt uit waarom.
- De app vergrendelt na 5, 15 of 30 minuten zonder aanraking. Daarna is alleen de pincode nodig, en na 1 uur ook weer de Authenticator-code.
- Een nieuw account vraag je aan op het startscherm van het dashboard; de beheerder keurt het goed.
- **Pincode vergeten?** (vanaf RESS build 76): herstel hem met je geboortedatum en je controlevraag. Lukt dat niet, dan stuurt de app een melding en geeft een beheerder je een tijdelijke pincode, die 24 uur werkt.
- Beheerders staan standaard niet op het inlogscherm; 5 seconden vasthouden toont alle namen. Bij *Profiel* kiest ieder dit voor zichzelf, per telefoon. Er blijft altijd minstens één naam zichtbaar.
- **Demo bekijken** toont de app met verzonnen gegevens, zonder account of verbinding. Handig om de app aan anderen te laten zien: de knoppen werken, maar er wordt niets echt bediend.

## 10. Widgets

- **Laadpaal**: status met knoppen om te starten en te stoppen, gekoppeld aan een account.
- **Accu**: laadtoestand, vermogen, spanning en stroom.

---

## Veiligheid

- De Cerbo controleert elke pincode; na 5 foute pogingen is een account 15 minuten geblokkeerd.
- Wachtwoorden en tokens staan versleuteld op de telefoon, met een sleutel uit de Android Keystore.
- Zonder inloggen is van een ingestelde verbinding niets te zien of te kopiëren.
- Een opdracht die RESS weigert, wordt als geweigerd gemeld en niet vanzelf herhaald.

## Voor ontwikkelaars

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (widgets) en WorkManager.

- Elke push naar `main` bouwt via GitHub Actions een APK en een release `build-N`. Alleen `.md` wijzigen start geen build.
- De workflow *Oude downloads wissen* laat alleen de nieuwste 10 builds bij de releases staan. Hij draait nooit vanzelf; je start hem met de hand.
- De APK is ondertekend met een eigen sleutel, zodat een update over de vorige versie heen past. Die sleutel staat niet in de repository, maar in de afgeschermde *Actions secrets* `RELEASE_KEYSTORE_BASE64` en `RELEASE_KEYSTORE_PASSWORD`. Bouw je de app zelf, dan onderteken je met je eigen sleutel.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) beschrijft de MQTT-berichten tussen de app en RESS.
- De handleiding staat in `app/src/main/assets/handleiding`, met een bestand per taal en de afbeeldingen in `beeld`. Nederlands is de basis. Links schrijf je als `[tekst](pagina.onderdeel)` of `[tekst](app:pagina)`.
- `python3 tools/documentatie.py` controleert of de handleiding en de readme's in alle talen gelijk lopen; `--build N` zet het buildnummer.
- Bij elke build worden de vijf readme's en de handleiding in vijf talen bijgewerkt, in dezelfde commit.

## Licentie

RESS valt onder de [MIT-licentie](LICENSE): je mag de code gebruiken, aanpassen en delen, als je de licentietekst erbij laat staan. De licenties van gebruikte onderdelen staan in [licenties.txt](app/src/main/assets/licenties.txt), en in de app onderin *Instellingen* bij *Licenties*.
