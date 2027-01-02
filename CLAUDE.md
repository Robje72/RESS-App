# Afspraken voor deze repository

- Communicatie met RoboSoftNL in het Nederlands.
- **Eerst testen, dan pas openbaar** (RoboSoftNL, 2 jan. 2027). Twee aparte opdrachten, elk alleen door RoboSoftNL zelf:
  - "Bouw N": start de workflow *Testversie bouwen* op de voorbereidingsbranch. Dat maakt een concept bij de releases, niet openbaar. RoboSoftNL krijgt de apk als bestand en test hem over de huidige versie heen. Is er iets mis, dan een nieuwe testversie.
  - "Openbaar N": push precies de geteste commit naar `main`. Alleen dan komt die versie openbaar. "Bouw N" is nooit toestemming om openbaar te zetten; een testversie nooit delen via een openbare plek.
  - Voorbereiden op een branch en mockups mogen zonder opdracht. Alles wat in deze repository op een branch staat, is wel voor iedereen te lezen.
- **Bij elke app-update** werk je in dezelfde commit bij, in alle vijf talen (nl, en, de, fr, es):
  - de readme's: `README.md` (Engels), `README.nl.md`, `README.de.md`, `README.fr.md` en `README.es.md`. Zet het buildnummer met
    `python3 tools/documentatie.py --build N`, werk *Laatste wijzigingen* bij (de laatste drie builds) en pas de hoofdstukken aan die veranderen.
    Zet de nieuwe build ook in `docs/wijzigingen.md` (Nederlands, alle builds);
  - de handleiding in de app: `app/src/main/assets/handleiding/<taal>.txt`. Nieuwe pagina, knop of melding = nieuwe regel; veranderde werking = tekst aanpassen;
    verandert wat een rol mag, dan ook `ui/ManualRoles.kt`. Achter de ? staat alleen tekst; de volledige handleiding heeft ook afbeeldingen en links;
  - de schermafbeeldingen in `app/src/main/assets/handleiding/beeld/` (een per pagina, ook gebruikt in de readme's) en `docs/readme/` als een scherm zichtbaar verandert. Alleen voorbeeldgegevens, nooit van de echte installatie.
- **Elke wijziging direct overal** (RoboSoftNL, 28 dec. 2026): verwerk elke wijziging meteen in alle andere bestanden die erbij horen, in dezelfde commit en in alle vijf talen:
  readme's, help en handleiding, `docs/wijzigingen.md`, `docs/ress-mqtt.md`, de schermafbeeldingen en `ui/ManualRoles.kt`. Stel dit niet uit tot de build.
- Schrijf eerst het Nederlands en daarna dezelfde wijziging in de andere vier talen. Vet is in de handleiding een woord dat op het scherm staat; de app is
  Nederlands, dus dat woord blijft in elke taal Nederlands, met de betekenis erachter.
- Controleren: `python3 tools/documentatie.py`. GitHub Actions doet dit ook vóór elke build en stopt als er iets ontbreekt.
- Schrijf de teksten kort en in gewone woorden, zonder technische namen.
- **Updates en vragen van RESS** (RoboSoftNL, 27 dec. 2026): verwerk elke nieuwe RESS-build en elke vraag uit de RESS-chat standaard. Vergelijk met de app, controleer of de app
  ermee blijft werken, en zet wat in de app kan of nodig is als toekomstig punt in de lijst met open punten. Meld RoboSoftNL kort wat erbij kwam. Wat alleen op het dashboard hoort
  (keuze van RoboSoftNL) komt niet in de lijst. Bouwen mag nog steeds pas na "Bouw N".
- **Conflict met RESS** (RoboSoftNL, 27 dec. 2026): werkt iets in de app niet meer goed door een RESS-update, meld dat dan direct terug aan de RESS-chat: wat er misgaat, met welke
  RESS-build en app-build, en wat RESS of de app moet aanpassen. Meld het ook aan RoboSoftNL. Wacht daarmee niet op een volgende build.
- **Oude downloads wissen** (RoboSoftNL, 30 dec. 2026): alleen de nieuwste 10 builds hoeven bij de releases te staan. Wissen mag alleen na toestemming van RoboSoftNL, elke keer opnieuw, en nooit vanzelf bij een build.
  Start daarna de workflow *Oude downloads wissen* (`tools/downloads_opruimen.py`), eerst zonder en dan met wissen. De tags blijven staan.
- **Naam en versie** (RoboSoftNL, 31 dec. 2026): app en dashboard heten RESS; alleen in het logo staat RESSS. De versienaam staat overal voor het buildnummer: *Pre-release 1.0.0 · Build 90*. Het buildnummer telt door;
  alleen RoboSoftNL bepaalt een nieuwe versienaam (`tools/versie.txt` is de enige plek). De interne naam (`applicationId`), `versionCode` en de ondertekening nooit wijzigen: dan ziet Android het als een andere app.
- **Bestandsnamen** (RoboSoftNL, 31 dec. 2026): elk bestand dat RoboSoftNL krijgt heet `RESS-App_Pre-release-1.0.0_build90_JJJJ-MM-DD_UUMM`, met zo nodig `_readme_NL` of `_handleiding_EN` erachter (taalcodes in hoofdletters). De tag blijft `build-N`.
- **Pdf's bij elke build** (RoboSoftNL, 31 dec. 2026): deel na elke build de readme en de handleiding als pdf, in het Nederlands en het Engels. Maak ze met
  `python3 tools/pdf.py --build N --tijd JJJJ-MM-DD_UUMM --uit MAP` en zet ze in de projectbestanden, map `readme`.
- **Updates bij elke build** (RoboSoftNL, 2 jan. 2027): geef RoboSoftNL na elke gebouwde build alle updates van die build in een kopieerbaar codeblok, zoals de gebruiker ze ziet.
- **GitHub** (RoboSoftNL, 31 dec. 2026): alleen de nieuwste build staat als bestand op `main`. Oudere builds staan in de geschiedenis van `main`, niet in aparte branches. Wissen van branches of downloads alleen na toestemming van RoboSoftNL.
- **Openbare repository**: alleen *RoboSoftNL* is als naam zichtbaar. Zet nooit een voor- of achternaam, e-mailadres, adres of echt netwerkadres in een bestand, commit, release of voorstel;
  gebruik als auteur van een commit alleen een noreply-adres. Voorbeelden zijn altijd verzonnen.
- **Geen links naar Claude** (RoboSoftNL, 1 jan. 2027): zet in commits, voorstellen en releases van deze repository geen links naar Claude en geen regels als `Claude-Session`.
- **Ondertekensleutel**: staat alleen in de Actions secrets `RELEASE_KEYSTORE_BASE64` en `RELEASE_KEYSTORE_PASSWORD`, met een kopie bij RoboSoftNL. Nooit in de repository, een log of een bericht zetten.
- **Licenties**: komt er een onderdeel (dependency) bij, zet het met de licentie in `app/src/main/assets/licenties.txt`.
- Nooit wachtwoorden, tokens, het VRM Portal ID, adressen of `ess_dashboard_instellingen.json` committen.
