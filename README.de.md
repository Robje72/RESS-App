[English](README.md) · [Nederlands](README.nl.md) · **Deutsch** · [Français](README.fr.md) · [Español](README.es.md)

# RESS-app – Android-App für Victron mit Cerbo GX

Android-App für eine Victron-Anlage mit Cerbo GX, Hausbatterie und EV Charging Station. Die App zeigt Live-Daten vom Cerbo, Statistik und Planung, bedient die Wallbox und arbeitet mit RESS zusammen, der eigenen Steuerung auf dem Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **Nicht von Victron:** RESS ist ein eigenes Projekt von RoboSoftNL. Es ist kein Produkt von Victron Energy und wird von Victron weder empfohlen noch unterstützt. Victron, Cerbo GX und VRM sind Namen von Victron Energy.

*RESSS* im Logo steht für RoboSoftNL Energy Storage System Solution.

> **Hinweis:** Diese README beschreibt Pre-release 1.0.0 · Build <!--build-->93<!--/build-->. Die Bildschirmfotos stammen aus der App selbst, mit Beispieldaten. Die Bildschirme der App sind auf Niederländisch; die Anleitung in der App gibt es in fünf Sprachen.

### Letzte Änderungen

| Build | Änderungen |
| --- | --- |
| 93 | Bereit für RESS Build 82 und 83. **Laden ohne Netz**: Fällt der Strom aus dem Netz aus, lädt das Auto nicht und die App sagt, warum. Mit *Toch laden uit de accu* (trotzdem aus der Batterie laden) wählst du selbst, wie leer die Batterie werden darf. **Schnelleinrichtung** (*Snel instellen*) bei *Omvormers* (Wechselrichter): Wähle deine Wechselrichter, Sicherungen und Batterien, dann berechnet RESS die Leistungen. **Deine Anlage** (*Jouw opstelling*): sehen, wie Haus und Auto angeschlossen sind, und die Grenze je Phase und den Eingangsstrom ändern, immer mit einer Bestätigung. Das *Laadpaal max* (Maximum der Wallbox) kommt jetzt von RESS. **Externe Geräte**: selbst hinzufügen, ihre eigene Webseite öffnen, und oben das WLAN-Signal und die Batterie. **VRM**: wann der Verlauf zuletzt abgerufen wurde. **Minimum SoC** ist 5 bis einschließlich 100% (all das ab RESS Build 82). **Verbrauch der letzten Stunden mitrechnen** (*Verbruik van de laatste uren meewegen*): Die Planung achtet darauf, was dein Haus gerade verbraucht; bei *Status* steht *Verbruik nu* (Verbrauch jetzt), ab RESS Build 83. Der Ladezustand heißt jetzt überall *SoC*. Anleitung und Readme haben Bilder der neuen Seiten. |
| 92 | Bereit für RESS Build 82. **Verlauf** (*Verloop*) bei *Planning* (Planung): pro Tag und pro Viertelstunde, was wirklich geschah, neben dem, was geplant war, mit dem Grund, wenn es anders lief. **Warnung**: Lädt oder entlädt die Batterie nicht wie geplant, meldet die App das auf jeder Seite und bei *Status* (beides ab RESS Build 80). **Startzeit anpassen ab** (*Starttijd aanpassen vanaf*) bei *Cyclusmarges* (Zyklusmargen): Der Plan verschiebt sich nicht mehr für ein paar Zehntel Cent. Beim manuellen Laden rechnet die App mit der Leistung, die die Batterie wirklich erreicht (beides ab RESS Build 81). **Node-RED neu starten** bei *Instellingen* (Einstellungen), nur für einen Administrator (ab RESS Build 82). **Protokoll** (*Logboek*): Tag wählen und auf *Tonen* (anzeigen) oder *Opslaan* (speichern) tippen; die Einträge haben jetzt ein eigenes Fenster. |
| 91 | Bereit für RESS Build 79. **Externe Geräte** (nur Administrator): eigene Geräte, zum Beispiel an einer Wärmepumpe, koppeln und sehen, was sie messen. **Akkustand des Autos**: Mit einem OBD2-Dongle füllt sich *Accu bij aanvang* (Batterie zu Beginn) von selbst aus, und *Gegevens uit de auto* (Daten aus dem Auto) zeigt den Rest. **Sonnenbonus**: ein Maximum pro Jahr, bei *Status* steht, wie viel schon zählt. **SD-Karte**: der älteste Monat und wann die Karte fast voll ist. Diese vier funktionieren ab RESS Build 78. **Verbindung**: Kommt WLAN oder VPN zurück, wechselt die App von selbst von VRM, und eine Meldung sagt, was du tun kannst. **Backup**: Du wählst immer selbst, wohin es kommt. **Widgets**: Das Wallbox-Widget gehört jetzt von selbst zu dem, der sich zuerst anmeldet und bedienen darf, auch zu einem Administrator und nach dem Zurücksetzen eines Backups. Gehört es noch niemandem, steht dort *Geen account* (kein Konto). Die Werte auf beiden Widgets werden immer jede Viertelstunde aktualisiert. |

Ältere Builds stehen in [docs/wijzigingen.md](docs/wijzigingen.md) (auf Niederländisch).

## Inhalt

- [Die App in Kürze](#die-app-in-kürze)
- [Was du brauchst](#was-du-brauchst)
- [Installieren](#installieren)
- [1. Dashboard](#1-dashboard)
- [2. Statistik](#2-statistik)
- [3. DESS- und RESS-Planung](#3-dess--und-ress-planung)
- [4. JK-BMS und Batteriegesundheit](#4-jk-bms-und-batteriegesundheit)
- [5. Wallbox](#5-wallbox)
- [6. RESS](#6-ress)
- [7. Einstellungen](#7-einstellungen)
- [8. Verbindung](#8-verbindung)
- [9. Anmelden und Rollen](#9-anmelden-und-rollen)
- [10. Widgets](#10-widgets)
- [Sicherheit](#sicherheit)
- [Für Entwickler](#für-entwickler)
- [Lizenz](#lizenz)

---

## Die App in Kürze

Die App hat zwei Teile. Mit dem Knopf oben links wechselst du zwischen **ESS** (grün) und **RESS** (orange).

| Teil | Seite | Wofür |
| --- | --- | --- |
| ESS | Dashboard | Netz, Verbrauch, Sonne, Batterie, Wallbox und Wechselrichter, live in Kacheln |
| ESS | Statistieken (Statistik) | Energie und Netz pro Viertelstunde, Stunde oder Tag, die Prognose und *History* |
| ESS | DESS / RESS | Was die Batterie wann tun wird und was Strom dann kostet |
| ESS | JK-BMS | Zellen, Grenzwerte, Alarme und die Gesundheit der Batterie |
| ESS | Laadpaal (Wallbox) | Laden von Hand, mit einem Timer oder smart |
| RESS | Status, Bediening (Bedienung), Planning, Analyse | Sehen und bedienen, was RESS tut |

- **Verbindung** (oben in der Mitte): *Lokaal* (lokal), *VPN* oder *VRM*. Tippe darauf, um neu zu verbinden.
- Das **Zahnrad** öffnet *Instellingen* (Einstellungen). Das **?** rechts daneben öffnet die Hilfe zur geöffneten Seite; auch auf dem Anmeldebildschirm.
- **Wischen** wechselt die Seite, **nach unten ziehen** aktualisiert, **2 Sekunden halten** sperrt.

<img src="app/src/main/assets/handleiding/beeld/app.png" width="280" alt="Hilfe zur Seite"> <img src="docs/readme/handleiding.png" width="280" alt="Die ganze Anleitung">

Hinter dem **?** steht eine kurze Erklärung in Text; mit einem Wisch siehst du die der anderen Seiten. Die ganze Anleitung öffnest du unten in *Instellingen*. Sie hat Bilder, Links zwischen den Themen und Links zur Seite in der App, wenn deine Rolle sie öffnen darf. Es gibt drei Tabs: Seiten, Schritt für Schritt und Meldungen. Die Suche durchsucht alles. Die Sprache wählst du oben; die App beginnt mit der Sprache deines Telefons.

## Was du brauchst

| Teil | Nötig für |
| --- | --- |
| Android 8 oder neuer | die App |
| Victron Cerbo GX mit eingeschaltetem **MQTT on LAN** | alles |
| **RESS** auf dem Cerbo mit dem Zugangsmodul (Build 56 oder neuer) | Anmelden mit Name und PIN, und alles zu RESS |
| RESS Build 60 oder neuer | Statistik vom Cerbo selbst statt aus VRM |
| RESS Build 68 oder neuer | smart laden, Batteriegesundheit, History, morgen und die Prognose |
| RESS Build 69 oder neuer | Sperre während einer Lernsitzung, *RESS staat uit* (RESS ist aus), der vorläufige Plan und das eingestellte Aktualisierungstempo |
| RESS Build 70 oder neuer | der Systemwirkungsgrad und die Wechselrichter in den Einstellungen, das Ergebnis nach dem Neuberechnen, ein Backup erstellen und wiederherstellen, und die Meldung *RESS is nog niet ingesteld* (RESS ist noch nicht eingerichtet) |
| RESS Build 71 oder neuer | bei der Hausbatterie der nächste Lade- oder Entlademoment während des Wartens |
| RESS Build 72 oder neuer | ein Backup auf einem leeren Cerbo wiederherstellen, und jeder Unterschied einzeln in der Liste |
| RESS Build 73 oder neuer | Backups auf dem Cerbo, einem USB-Stick oder einer SD-Karte, die Beträge in der Statistik und der Ladetimer in RESS selbst |
| RESS Build 75 oder neuer | das geplante Auto in Statistik und Planung, die Erklärung bei fehlenden Preisen, das Ladediagramm, das Protokoll, wöchentlich voll laden, Formeln mit Startdatum und Beträge korrigieren |
| RESS Build 76 oder neuer | PIN vergessen, die vorläufige PIN und smartes Laden ohne Unterbrechung |
| RESS Build 77 oder neuer | die Buildnummer von RESS neben der der App |
| RESS Build 78 oder neuer | der Versionsname von RESS neben der Buildnummer, externe Geräte, der Akkustand aus dem Auto, ein Maximum für den Sonnenbonus und der älteste Monat auf der SD-Karte |
| RESS Build 80 oder neuer | der Verlauf eines Tages (tatsächlich neben geplant) und die Warnung, wenn die Batterie dem Plan nicht folgt |
| RESS Build 81 oder neuer | *Starttijd aanpassen vanaf* (Startzeit anpassen ab), und Rechnen mit der Ladeleistung, die die Batterie wirklich erreicht |
| RESS Build 82 oder neuer | Node-RED aus der App neu starten, Laden ohne Netz, *Snel instellen* (Schnelleinrichtung), *Jouw opstelling* (deine Anlage) und externe Geräte selbst hinzufügen |
| RESS Build 83 oder neuer | *Verbruik van de laatste uren meewegen* (Verbrauch der letzten Stunden mitrechnen) und den Eingangsstrom der Wechselrichter sehen und ändern |
| Victron EV Charging Station | Wallbox und smart laden |
| Ein VPN wie Tailscale | unterwegs bedienen |
| VRM-Konto mit Access Token | unterwegs ohne VPN ansehen, und die Planung von DESS |

Mit einem älteren RESS lässt die App weg, was es noch nicht gibt.

## Installieren

1. Lade die neueste APK unter **Releases** (`RESS-App_…_build<nr>_….apk`) herunter und installiere sie. Erlaube die Installation aus unbekannter Quelle.
2. Schalte auf dem Cerbo unter *Einstellungen > Services > MQTT* die Option *MQTT on LAN* ein.
3. Öffne die App zu Hause im WLAN und tippe auf **Verbinding instellen** (Verbindung einrichten). Gib die Adresse des Cerbo ein, mit Benutzername und Passwort. Hast du ein Backup aus der App oder vom Dashboard? Dann tippe auf **Backup terugzetten** (Backup wiederherstellen).
4. Tippe auf deinen Namen und gib deine PIN ein. Steht dein Name nicht da, wie bei einem Administrator? Dann halte den Bildschirm 5 Sekunden gedrückt.
5. VPN, VRM und den Rest trägt der Administrator unter *Instellingen > Verbinding* (Verbindung) ein. Jeder Teil hat einen Knopf **Test**.

Nur die App ansehen? Tippe nach dem Installieren auf **Demo bekijken** (Demo ansehen). Dafür brauchst du keinen Cerbo, kein VRM und kein Konto.

Einen neuen Build installierst du einfach über den alten; deine Einstellungen bleiben erhalten.

---

## 1. Dashboard

<img src="app/src/main/assets/handleiding/beeld/dash.png" width="300" alt="Dashboard">

- **Net** (Netz): Leistung pro Phase, mit *Van* (von) und *Naar* (nach) von heute und dem Betrag zu Viertelstundenpreisen. Ein Minuszeichen ist Ertrag.
- **Verbruik** (Verbrauch) und **Zon** (Sonne): jetzt und heute.
- **Accu** (Batterie): Ladezustand, Spannung, Strom und Temperatur. Rot ist Laden, Grün ist Entladen, Orange ist Ruhe. Unten steht, wann die Batterie ihr Ziel oder Minimum erreicht.
- **Laadpaal** (Wallbox): Leistung, Status sowie kWh und Kosten der Sitzung.
- **ESS / Inverter**: was die Wechselrichter auf der Batterieseite tun.

Welche Kacheln du siehst, wie breit und in welcher Reihenfolge, wählt der Administrator unter *Instellingen > Dashboard-tegels*.

## 2. Statistik

<img src="app/src/main/assets/handleiding/beeld/stats.png" width="300" alt="Statistik"> <img src="app/src/main/assets/handleiding/beeld/stats2.png" width="300" alt="History">

Wähle *Gisteren* (gestern), *Vandaag* (heute), *Morgen*, *Week* (Woche) oder *Maand* (Monat). Die Seite beginnt immer mit heute. Die Knöpfe bleiben beim Scrollen stehen; die Teile darunter tippst du auf und zu. Bei *Statistieken* (Statistik) wischst du zuerst die Knöpfe entlang, von *Gisteren* (gestern) bis *History*.

- **Energie**: Verbrauch (lila), Wallbox (gelb), Sonne (orange), Batterie laden (rot) und entladen (grün). Die blaue Linie ist die Batterie. Unter dem Diagramm steht die Summe jedes Teils.
- **Netz**: Bezug über der Nulllinie (rot), Einspeisung darunter (grün).
- **Prognose**: Schraffierte Balken und gepunktete Linien kommen von RESS. *Morgen* ist grau, bis die Preise bekannt sind. Quelle und Erklärung stehen unten auf der Seite.
- **Beträge**: was du bezahlt und bekommen hast, und was Verbrauch, Wallbox, Sonne und Batterie gekostet oder gebracht haben.
- **12u/24u**: der ganze Tag, oder 6 Stunden vor bis 6 Stunden nach jetzt.
- **History**: auf einen Tag zurückblicken, mit dem, was du bezahlt und bekommen hast, und dem Vorteil von Sonne und Batterie. Bei einer Ladesitzung steht ein Diagramm der Ladeleistung.

| Daten | Zu Hause oder über VPN | Unterwegs ohne VPN |
| --- | --- | --- |
| Statistik, Beträge, Ladezustand | Cerbo, jede Minute | zuletzt vom Cerbo empfangen, der Rest VRM |
| Viertelstundenpreise | Cerbo | zuletzt vom Cerbo empfangen, sonst VRM |
| DESS-Planung | VRM, nur wenn DESS steuert | VRM, nur wenn DESS steuert |

## 3. DESS- und RESS-Planung

<img src="app/src/main/assets/handleiding/beeld/dess.png" width="300" alt="Planung">

Der mittlere Tab heißt **DESS** (grün, Victron steuert über VRM) oder **RESS** (orange, die eigene Planung), je nachdem, was aktiv ist.

- **Ladeplan und Batterieprognose**: Laden, Entladen, Wallbox und Sonne pro Viertelstunde. Volle Balken sind gemessen, helle sind geplant. Die blaue Linie ist die Batterie, mit dem minimalen Ladezustand als gepunkteter Linie.
- **Energiepreise**: Einkauf (rot) und Verkauf (grün), mit dem aktuellen Preis. Ladeblöcke sind hellrot, Entladeblöcke hellgrün.
- **Morgen** erscheint, sobald die Preise bekannt sind, meist nach 13:00. Fehlen die Preise, steht dort, warum und wann RESS es wieder versucht.

## 4. JK-BMS und Batteriegesundheit

<img src="app/src/main/assets/handleiding/beeld/jk.png" width="300" alt="JK-BMS"> <img src="app/src/main/assets/handleiding/beeld/gez.png" width="300" alt="Batteriegesundheit">

**JK-BMS** zeigt, was der Cerbo über die Batterie meldet: Zellen, Grenzwerte, Ladesteuerung, Alarme und Verlauf. Das ist nur zum Ansehen.

**Accugezondheid** (Batteriegesundheit) misst, wie viel noch in die Batterie passt. Dafür gibt es eine *leersessie* (Lernsitzung): Die Batterie wird einmal ganz voll, leer und wieder voll.

- Wähle *Snelste* (schnellste), *Voordeligste* (günstigste) oder *Nu starten* (jetzt starten). Du siehst vorher die Zeiten, die Kosten und den Verlauf.
- Achte auf **Geen reserve** (keine Reserve): In dieser Zeit gibt es bei Stromausfall fast keinen Strom.
- Mit *Overnemen* (übernehmen) trägst du den gemessenen Wirkungsgrad und die Kapazität in RESS ein.
- *Rendement omvormers* (Wirkungsgrad der Wechselrichter) zeigt pro Monat, wie viel beim Laden und Entladen übrig bleibt (ab RESS Build 77).
- Solange eine Lernsitzung läuft, sind alle Knöpfe in der App grau. Ansehen und die Sitzung stoppen geht weiterhin.
- Bedienen kann nur der Administrator, zu Hause oder über VPN.

## 5. Wallbox

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="210" alt="Wallbox mit smartem Laden"> <img src="app/src/main/assets/handleiding/beeld/ev2.png" width="210" alt="Kein Netz: das Auto lädt nicht"> <img src="app/src/main/assets/handleiding/beeld/ev3.png" width="210" alt="Laden aus der Batterie">

- **Start laden** (Laden starten) und **Stop laden** (stoppen), mit dem Ladestrom in Schritten von 1 A.
- **Start/stop** und **Stop**: ein Timer mit Start- und Endzeit. Er kann auf dem Cerbo laufen, dann muss dein Telefon nicht eingeschaltet sein. Ab RESS Build 73 steckt das in RESS selbst; nur mit einem älteren RESS brauchst du den separaten Flow im Ordner `nodered`.
- **Laadvoorstel** (Ladevorschlag): Gib die kWh ein und wähle einen der günstigsten Zeiträume. Im Preisdiagramm kannst du den Ladeblock verschieben.
- **Slim laden** (smart laden): Wähle das Auto, gib ein, wie voll es ist und wann es fertig sein muss. RESS lädt in den günstigsten Viertelstunden. Es ist dieselbe Planung wie auf dem Dashboard. Das Auto lädt ohne Unterbrechung, in den teuersten Viertelstunden mit 6 A. Mit einem OBD2-Dongle im Auto und einem Leser bei der Wallbox kommt der Akkustand von selbst aus dem Auto (ab RESS Build 78).
- **Laden ohne Netz**: Fällt der Strom aus dem Netz aus, läuft das Haus mit der Batterie und das Auto lädt nicht. Muss es trotzdem laden, tippe auf *Toch laden uit de accu* (trotzdem aus der Batterie laden) und wähle, wie leer die Batterie werden darf. Du siehst vorher, wie viel das Auto bekommt und wie lange das Haus danach noch Strom hat (ab RESS Build 82).
- **Fertig oder früher gestoppt**: unter dem Status steht, warum das Laden stoppte oder noch weitergeht. Danach geht der Modus von selbst auf *Uit* (aus).
- **Kosten** pro Viertelstunde und insgesamt.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="Status"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="RESS-Bedienung"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Planung"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Analyse"> <img src="app/src/main/assets/handleiding/beeld/rplan2.png" width="210" alt="Verlauf">

- **Status**: was RESS tut, warum und was danach kommt, mit einer Zeile pro Gerät. Auch wie viel Sonnenbonus dieses Jahr schon zählt, wenn es ein Maximum gibt. Folgt die Batterie dem Plan nicht, steht das ganz oben in einem roten Rahmen. Verbraucht dein Haus viel mehr oder weniger als normal, steht das bei *Verbruik nu* (Verbrauch jetzt, ab RESS Build 83).
- **Bediening** (Bedienung): Dynamic ESS und Sonnenbonus ein oder aus, und manuell laden, entladen oder warten mit einer Countdown-Uhr.
- **Planning** (Planung): die Preise von zwei Tagen mit den Blöcken, der Batterie und den Zyklen. Das Laden des Autos ist rosa. **Verloop** (Verlauf) zeigt pro Tag und pro Viertelstunde, was wirklich geschah, neben dem, was geplant war.
- **Analyse**: die Prüfungen von RESS, der Entladeplan und die letzten 25 Meldungen.
- **Instellingen** (Zahnrad, nur Administrator): dieselben Felder wie auf dem Dashboard. Nach *Opslaan* (speichern) meldet die App, ob RESS die Werte gespeichert hat. Hier stehen auch Formeln mit Startdatum, Beträge korrigieren, wöchentlich voll laden, ein Maximum für den Sonnenbonus, externe Geräte und das Protokoll. Mit **Snel instellen** (Schnelleinrichtung) wählst du Wechselrichter, Sicherungen und Batterien und RESS berechnet die Leistungen; bei **Jouw opstelling** (deine Anlage) siehst du, wie alles angeschlossen ist, und änderst die Grenze je Phase (ab RESS Build 82).

Bedienen funktioniert mit *Lokaal* und *VPN*. Über *VRM* siehst du die zuletzt bekannten Daten.

## 7. Einstellungen

<img src="app/src/main/assets/handleiding/beeld/set.png" width="210" alt="Einstellungen von ESS"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="210" alt="Einstellungen von RESS"> <img src="app/src/main/assets/handleiding/beeld/rset2.png" width="210" alt="Externe Geräte"> <img src="app/src/main/assets/handleiding/beeld/rset3.png" width="210" alt="Schnelleinrichtung"> <img src="app/src/main/assets/handleiding/beeld/rset4.png" width="210" alt="Deine Anlage">

| Block | Was du dort regelst |
| --- | --- |
| Profiel (Profil) | eigene PIN, Fingerabdruck oder Gesicht, Name auf dem Anmeldebildschirm |
| Verbinding (Verbindung) | lokal, VPN und VRM, und der Ladetimer auf dem Cerbo |
| Accounts (Konten) | Anfragen genehmigen, Benutzer verwalten |
| App-opties (App-Optionen) | wie lange die App offen bleibt, Bestätigung bei wichtigen Knöpfen |
| Dashboard-tegels und Widget | Aufteilung des Dashboards und der Widgets |
| Backup | Backups erstellen und wiederherstellen: auf dem Cerbo, einem USB-Stick, einer SD-Karte oder diesem Telefon; austauschbar mit dem Dashboard |
| SD-kaart (SD-Karte) | Zustand der Karte im Cerbo, ältester Monat, wann sie fast voll ist, abmelden und fehlenden Verlauf wiederherstellen |
| App resetten (App zurücksetzen) | alles auf diesem Telefon löschen |
| Node-RED | RESS auf dem Cerbo neu starten, wenn es nicht mehr richtig reagiert |

Unten stehen **Handleiding** (Anleitung), **Vergrendelen** (sperren), **Afmelden** (abmelden) und der Build der App und von RESS. Ein Benutzer oder Gast sieht nur Profiel.

## 8. Verbindung

Die App versucht zuerst *Lokaal*, dann *VPN* und dann *VRM*. Ein VPN gilt als direkte Verbindung: Alles funktioniert dann wie zu Hause. Kommt WLAN oder VPN zurück, wechselt die App von selbst von *VRM*.

- **Port**: standardmäßig 1883, mit TLS 8883.
- **Tailscale auf dem Cerbo** (nicht von Victron, auf eigene Verantwortung):
  1. Lege ein Konto bei Tailscale an und melde dich mit der Tailscale-App auf deinem Telefon an.
  2. Installiere [SetupHelper](https://github.com/kwindrem/SetupHelper) auf dem Cerbo: Lege `venus-data-SetupHelperInstall.tgz`, nicht entpackt, in das Hauptverzeichnis eines leeren USB-Sticks, stecke ihn in den Cerbo und starte ihn neu.
  3. Öffne auf dem Cerbo, in der alten Ansicht (*Classic UI*), *Settings > Package manager* und installiere [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Schalte danach *Settings > General > Remote access via tailscale > Allow remote connections* ein.
  4. Öffne den Link auf dem Bildschirm und verbinde den Cerbo mit demselben Konto. Schalte bei Tailscale für den Cerbo *Disable key expiry* ein, sonst musst du ihn nach 180 Tagen neu anmelden.
  5. Trage die Tailscale-Adresse des Cerbo unter *VPN* ein und tippe auf **Test**. Ports im Router zu öffnen ist nicht nötig; lass es auch bleiben.
- **Andere App**: Daten bis 5 Minuten bleiben stehen, wenn du zurückkommst; die Verbindung wird im Hintergrund wiederhergestellt.
- **Tempo**: Wie oft Daten aktualisiert werden, stellst du auf dem Dashboard ein (*Einstellungen > 8. Datenverbrauch*).

## 9. Anmelden und Rollen

<img src="app/src/main/assets/handleiding/beeld/inloggen.png" width="300" alt="Anmeldebildschirm"> <img src="docs/readme/rollen.png" width="300" alt="Rollen und Rechte">

Die App verwendet die Konten des Cerbo, dieselben wie das Dashboard. Anmelden geht nur zu Hause oder über VPN.

| Rolle | Was sie darf |
| --- | --- |
| Beheerder (Administrator) | alles, mit Authenticator-Code und PIN |
| Gebruiker (Benutzer) | alles ansehen und bedienen, auch Timer, smartes Laden und RESS |
| Gast | alles sehen, nichts bedienen |

- Was eine Rolle darf, steht fest und ist gleich wie auf dem Dashboard. Eine andere Rolle vergibt der Administrator bei *Accounts* (Konten). In der App steht es auf jeder Seite mit Bedienung hinter dem **?** und als Übersicht in der Anleitung unter *Rollen und Rechte*.
- Ist RESS auf dem Cerbo ausgeschaltet, zeigt die App *RESS staat uit* (RESS ist aus) statt alter Daten. Laden starten geht dann nicht, stoppen schon; die Statistik läuft weiter.
- Einstellungen, Konten, externe Geräte und Lernsitzungen sind nur für den Administrator. Bei einem Gast sind alle Knöpfe grau; ein Tipp erklärt, warum.
- Die App sperrt sich nach 5, 15 oder 30 Minuten ohne Berührung. Danach ist nur die PIN nötig, und nach 1 Stunde auch wieder der Authenticator-Code.
- Ein neues Konto beantragst du auf dem Startbildschirm des Dashboards; der Administrator genehmigt es.
- **Pincode vergeten?** (PIN vergessen, ab RESS Build 76): stelle sie mit deinem Geburtsdatum und deiner Sicherheitsfrage wieder her. Klappt das nicht, sendet die App eine Meldung und ein Administrator gibt dir eine vorläufige PIN, die 24 Stunden gilt.
- Administratoren stehen standardmäßig nicht auf dem Anmeldebildschirm; 5 Sekunden Halten zeigt alle Namen. Bei *Profiel* (Profil) wählt das jeder für sich, pro Telefon. Mindestens ein Name bleibt immer sichtbar.
- **Demo bekijken** (Demo ansehen) zeigt die App mit erfundenen Daten, ohne Konto oder Verbindung. Praktisch, um die App anderen zu zeigen: Die Knöpfe funktionieren, aber es wird nichts wirklich gesteuert.

## 10. Widgets

- **Wallbox**: Status mit Knöpfen zum Starten und Stoppen, mit den Rechten eines Kontos. Das ist von selbst das erste Konto, das sich anmeldet und bedienen darf; ein Administrator kann ein anderes wählen. Kommt kein Strom aus dem Netz, geht Starten und Stoppen nur auf der Seite Wallbox.
- **Batterie**: Ladezustand, Leistung, Spannung und Strom.

---

## Sicherheit

- Der Cerbo prüft jede PIN; nach 5 falschen Versuchen ist ein Konto 15 Minuten gesperrt.
- Passwörter und Tokens sind auf dem Telefon verschlüsselt gespeichert, mit einem Schlüssel aus dem Android Keystore.
- Ohne Anmeldung ist von einer eingerichteten Verbindung nichts zu sehen oder zu kopieren.
- Ein Befehl, den RESS ablehnt, wird als abgelehnt gemeldet und nicht von selbst wiederholt.

## Für Entwickler

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (Widgets) und WorkManager.

- Den Workflow *Testversie bouwen* (Testversion bauen) startest du von Hand auf einem Branch. Er erstellt eine signierte APK als Release-Entwurf, also noch nicht öffentlich.
- Ein Push nach `main` baut nichts, sondern veröffentlicht die getestete Version desselben Commits als Release `build-N`.
- Der Workflow *Oude downloads wissen* (alte Downloads löschen) lässt nur die neuesten 10 Builds bei den Releases stehen. Er läuft nie von selbst; du startest ihn von Hand.
- Die APK ist mit einem eigenen Schlüssel signiert, damit ein Update über die vorige Version passt. Dieser Schlüssel liegt nicht im Repository, sondern in den geschützten *Actions secrets* `RELEASE_KEYSTORE_BASE64` und `RELEASE_KEYSTORE_PASSWORD`. Wenn du die App selbst baust, signierst du sie mit deinem eigenen Schlüssel.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) beschreibt die MQTT-Nachrichten zwischen App und RESS (auf Niederländisch).
- Die Anleitung liegt in `app/src/main/assets/handleiding`, mit einer Datei pro Sprache und den Bildern in `beeld`. Niederländisch ist die Grundlage. Links schreibst du als `[Text](Seite.Teil)` oder `[Text](app:Seite)`.
- `python3 tools/documentatie.py` prüft, ob Anleitung und READMEs in allen Sprachen übereinstimmen; `--build N` setzt die Buildnummer; `tools/pdf.py` erstellt PDFs der README und der Anleitung.
- Bei jedem Build werden die fünf READMEs und die Anleitung in fünf Sprachen aktualisiert, im selben Commit.

## Lizenz

RESS steht unter der [MIT-Lizenz](LICENSE): Du darfst den Code nutzen, ändern und weitergeben, wenn du den Lizenztext beilegst. Die Lizenzen der verwendeten Bestandteile stehen in [licenties.txt](app/src/main/assets/licenties.txt) und in der App unten in *Instellingen* (Einstellungen) bei *Licenties*.
