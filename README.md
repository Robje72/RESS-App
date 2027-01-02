**English** · [Nederlands](README.nl.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Español](README.es.md)

# RESS-app – Android app for Victron with Cerbo GX

Android app for a Victron installation with a Cerbo GX, home battery and EV Charging Station. The app shows live data from the Cerbo, statistics and the plan, controls the EV charger and works together with RESS, the separate control logic on the Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **Not by Victron:** RESS is an independent project by RoboSoftNL. It is not a product of Victron Energy, nor endorsed or supported by them. Victron, Cerbo GX and VRM are names of Victron Energy.

*RESSS* in the logo stands for RoboSoftNL Energy Storage System Solution.

> **Note:** this README describes Pre-release 1.0.0 · Build <!--build-->93<!--/build-->. The screenshots come from the app itself, with example data. The app's screens are in Dutch; the manual inside the app is available in five languages.

### Latest changes

| Build | Changes |
| --- | --- |
| 93 | Ready for RESS build 82 and 83. **Charging without the grid**: if the power from the grid fails, the car does not charge and the app says why. With *Toch laden uit de accu* (charge from the battery anyway) you choose how empty the battery may get. **Quick setup** (*Snel instellen*) at *Omvormers* (inverters): choose your inverters, fuses and batteries, and RESS works out the powers. **Your setup** (*Jouw opstelling*): see how the house and the car are connected, and change the limit per phase and the input current, always with a confirmation. The *Laadpaal max* (maximum for the charger) now comes from RESS. **External devices**: add them yourself, open their own web page, and see the Wi-Fi signal and the battery at the top. **VRM**: when the history was last fetched. **Minimum SoC** is 5 up to and including 100% (all of this from RESS build 82). **Counting the consumption of the last hours** (*Verbruik van de laatste uren meewegen*): the plan looks at what your house is using now; *Status* shows *Verbruik nu* (consumption now), from RESS build 83. The state of charge is now called *SoC* everywhere. The manual and the readme have pictures of the new screens. |
| 92 | Ready for RESS build 82. **Progress** (*Verloop*) at *Planning*: per day and per quarter hour what really happened next to what was planned, with the reason if it went differently. **Warning**: if the battery does not charge or discharge as planned, the app says so on every page and at *Status* (both from RESS build 80). **Adjust start time from** (*Starttijd aanpassen vanaf*) at *Cyclusmarges* (cycle margins): the plan no longer shifts for a few tenths of a cent. When charging manually, the app calculates with the power the battery really reaches (both from RESS build 81). **Restart Node-RED** at *Instellingen* (settings), for an administrator only (from RESS build 82). **Log** (*Logboek*): choose a day and tap *Tonen* (show) or *Opslaan* (save); the entries now have their own window. |
| 91 | Ready for RESS build 79. **External devices** (administrator only): link devices of your own, for example at a heat pump, and see what they measure. **Battery level of the car**: with an OBD2 dongle *Accu bij aanvang* (battery at start) fills itself in, and *Gegevens uit de auto* (data from the car) shows the rest. **Solar bonus**: a maximum per year, with how much already counts at *Status*. **SD card**: the oldest month and when the card is almost full. These four work from RESS build 78. **Connection**: when wifi or VPN comes back, the app switches from VRM by itself, and a message says what you can do. **Backup**: you always choose where it goes. **Widgets**: the EV charger widget now belongs by itself to the first person who logs in and may operate, also to an administrator and after restoring a backup. If it does not belong to anyone yet, it says *Geen account* (no account). The figures on both widgets are always refreshed every quarter of an hour. |

Older builds are listed in [docs/wijzigingen.md](docs/wijzigingen.md) (in Dutch).

## Contents

- [The app in brief](#the-app-in-brief)
- [What you need](#what-you-need)
- [Installing](#installing)
- [1. Dashboard](#1-dashboard)
- [2. Statistics](#2-statistics)
- [3. DESS and RESS planning](#3-dess-and-ress-planning)
- [4. JK-BMS and battery health](#4-jk-bms-and-battery-health)
- [5. EV charger](#5-ev-charger)
- [6. RESS](#6-ress)
- [7. Settings](#7-settings)
- [8. Connection](#8-connection)
- [9. Logging in and roles](#9-logging-in-and-roles)
- [10. Widgets](#10-widgets)
- [Security](#security)
- [For developers](#for-developers)
- [License](#license)

---

## The app in brief

The app has two parts. The button at the top left switches between **ESS** (green) and **RESS** (orange).

| Part | Page | Purpose |
| --- | --- | --- |
| ESS | Dashboard | Grid, consumption, solar, battery, EV charger and inverters, live in tiles |
| ESS | Statistieken (statistics) | Energy and grid per quarter-hour, hour or day, the forecast and *History* |
| ESS | DESS / RESS | What the battery will do and when, and what electricity costs then |
| ESS | JK-BMS | Cells, limits, alarms and the health of the battery |
| ESS | Laadpaal (EV charger) | Charging by hand, with a timer or smartly |
| RESS | Status, Bediening (controls), Planning, Analyse | Seeing and controlling what RESS does |

- **Connection** (top centre): *Lokaal* (local), *VPN* or *VRM*. Tap it to connect again.
- The **gear** opens *Instellingen* (settings). The **?** to the right of it opens the help for the open page; also on the login screen.
- **Swiping** changes the page, **pulling down** refreshes, **holding for 2 seconds** locks.

<img src="app/src/main/assets/handleiding/beeld/app.png" width="280" alt="Help for the page"> <img src="docs/readme/handleiding.png" width="280" alt="The full manual">

Behind the **?** is a short explanation in text; swipe to see the other pages. You open the full manual at the bottom of *Instellingen*. It has pictures, links between the topics and links to the page in the app, if your role may open it. There are three tabs: pages, how to (step by step) and messages. The search covers everything. You choose the language at the top; the app starts with the language of your phone.

## What you need

| Item | Needed for |
| --- | --- |
| Android 8 or newer | the app |
| Victron Cerbo GX with **MQTT on LAN** enabled | everything |
| **RESS** on the Cerbo with the access module (build 56 or newer) | logging in with name and PIN, and everything about RESS |
| RESS build 60 or newer | statistics from the Cerbo itself instead of VRM |
| RESS build 68 or newer | smart charging, battery health, History, tomorrow and the forecast |
| RESS build 69 or newer | locking during a learning session, *RESS staat uit* (RESS is off), the provisional planning and the configured refresh rate |
| RESS build 70 or newer | the system efficiency and the inverters in the settings, the result after recalculating, making and restoring a backup, and the message *RESS is nog niet ingesteld* (RESS is not set up yet) |
| RESS build 71 or newer | the next charging or discharging moment with the home battery while it is waiting |
| RESS build 72 or newer | restoring a backup on an empty Cerbo, and every difference listed separately |
| RESS build 73 or newer | backups on the Cerbo, a USB stick or SD card, the amounts in Statistics, and the charging timer in RESS itself |
| RESS build 75 or newer | the planned car in Statistics and the plan, an explanation for missing prices, the charging chart, the log, the weekly full charge, formulas with a start date and correcting amounts |
| RESS build 76 or newer | forgotten PIN, the temporary PIN and smart charging without breaks |
| RESS build 77 or newer | the build number of RESS next to that of the app |
| RESS build 78 or newer | the version name of RESS next to the build number, external devices, the battery level from the car, a maximum for the solar bonus and the oldest month on the SD card |
| RESS build 80 or newer | the progress of a day (actual next to planned) and the warning if the battery does not follow the plan |
| RESS build 81 or newer | *Starttijd aanpassen vanaf* (adjust start time from), and calculating with the charging power the battery really reaches |
| RESS build 82 or newer | restarting Node-RED from the app, charging without the grid, *Snel instellen* (quick setup), *Jouw opstelling* (your setup), and adding external devices yourself |
| RESS build 83 or newer | *Verbruik van de laatste uren meewegen* (count the consumption of the last hours), and seeing and changing the input current of the inverters |
| Victron EV Charging Station | EV charger and smart charging |
| A VPN such as Tailscale | controlling things away from home |
| VRM account with access token | viewing away from home without VPN, and the DESS plan |

With an older RESS, the app leaves out what is not there yet.

## Installing

1. Download the latest APK under **Releases** (`RESS-App_…_build<nr>_….apk`) and install it. Allow installing from an unknown source.
2. On the Cerbo, go to *Settings > Services > MQTT* and turn on *MQTT on LAN*.
3. Open the app at home on wifi and tap **Verbinding instellen** (set up connection). Enter the address of the Cerbo, with user name and password. Do you have a backup from the app or the dashboard? Then tap **Backup terugzetten** (restore a backup).
4. Tap your name and enter your PIN. Is your name not there, as with an administrator? Then hold the screen for 5 seconds.
5. The administrator enters VPN, VRM and the rest under *Instellingen > Verbinding* (connection). Each part has a **Test** button.

Only want to see the app? After installing, tap **Demo bekijken** (view demo). It needs no Cerbo, VRM or account.

You simply install a new build over the old one; your settings are kept.

---

## 1. Dashboard

<img src="app/src/main/assets/handleiding/beeld/dash.png" width="300" alt="Dashboard">

- **Net** (grid): power per phase, with today's *Van* (from) and *Naar* (to) and the amount at quarter-hour prices. A minus sign is income.
- **Verbruik** (consumption) and **Zon** (solar): now and today.
- **Accu** (battery): state of charge, voltage, current and temperature. Red is charging, green is discharging, orange is idle. At the bottom you see when the battery reaches its target or minimum.
- **Laadpaal** (EV charger): power, status, and the kWh and cost of the session.
- **ESS / Inverter**: what the inverters are doing on the battery side.

The administrator chooses which tiles you see, how wide and in what order, under *Instellingen > Dashboard-tegels*.

## 2. Statistics

<img src="app/src/main/assets/handleiding/beeld/stats.png" width="300" alt="Statistics"> <img src="app/src/main/assets/handleiding/beeld/stats2.png" width="300" alt="History">

Choose *Gisteren* (yesterday), *Vandaag* (today), *Morgen* (tomorrow), *Week* or *Maand* (month). The page always starts on today. The buttons stay in place while you scroll; you tap the parts below them open and closed. In *Statistieken* (statistics) you first swipe along the buttons, from *Gisteren* (yesterday) to *History*.

- **Energy**: consumption (purple), EV charger (yellow), solar (orange), battery charging (red) and discharging (green). The blue line is the battery. The total of each part is shown below the chart.
- **Grid**: taken from the grid above the zero line (red), fed back below it (green).
- **Forecast**: hatched bars and dotted lines come from RESS. *Morgen* is grey until the prices are known. The source and the explanation are at the bottom of the page.
- **Amounts**: what you paid and received, and what consumption, EV charger, solar and battery cost or earned.
- **12u/24u**: the whole day, or 6 hours before to 6 hours after now.
- **History**: look back at a day with what you paid and received, and the benefit of solar and battery. A charging session shows a chart of the charging power.

| Data | At home or through VPN | Away without VPN |
| --- | --- | --- |
| Statistics, amounts, state of charge | Cerbo, every minute | last received from the Cerbo, the rest VRM |
| Quarter-hour prices | Cerbo | last received from the Cerbo, otherwise VRM |
| DESS plan | VRM, only when DESS is in control | VRM, only when DESS is in control |

## 3. DESS and RESS planning

<img src="app/src/main/assets/handleiding/beeld/dess.png" width="300" alt="Planning">

The middle tab is called **DESS** (green, Victron is in control through VRM) or **RESS** (orange, the separate plan), whichever is active.

- **Charging plan and battery forecast**: charging, discharging, EV charger and solar per quarter-hour. Solid bars are measured, light bars are planned. The blue line is the battery, with the minimum state of charge as a dotted line.
- **Energy prices**: purchase (red) and sale (green), with the current price. Charging blocks are light red, discharging blocks light green.
- **Tomorrow** appears as soon as the prices are known, usually after 13:00. If the prices are missing, it says why and when RESS will try again.

## 4. JK-BMS and battery health

<img src="app/src/main/assets/handleiding/beeld/jk.png" width="300" alt="JK-BMS"> <img src="app/src/main/assets/handleiding/beeld/gez.png" width="300" alt="Battery health">

**JK-BMS** shows what the Cerbo reports about the battery: cells, limits, charge control, alarms and history. This is for viewing only.

**Accugezondheid** (battery health) measures how much the battery can still hold. This uses a *leersessie* (learning session): the battery is charged completely, emptied and charged again.

- Choose *Snelste* (fastest), *Voordeligste* (cheapest) or *Nu starten* (start now). You see the times, the costs and the course beforehand.
- Watch out for **Geen reserve** (no reserve): during that time there is almost no power left if the grid fails.
- With *Overnemen* (apply) you put the measured efficiency and capacity into RESS.
- *Rendement omvormers* (inverter efficiency) shows per month how much is left after charging and discharging (from RESS build 77).
- While a learning session is running, all buttons in the app are grey. You can still look around and stop the session.
- Only the administrator can control this, at home or through VPN.

## 5. EV charger

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="210" alt="EV charger with smart charging"> <img src="app/src/main/assets/handleiding/beeld/ev2.png" width="210" alt="No grid: the car does not charge"> <img src="app/src/main/assets/handleiding/beeld/ev3.png" width="210" alt="Charging from the battery">

- **Start laden** (start charging) and **Stop laden** (stop), with the charging current per ampere.
- **Start/stop** and **Stop**: a timer with start and end time. It can run on the Cerbo, so your phone does not need to be on. From RESS build 73 this is part of RESS itself; only with an older RESS do you need the separate flow in the folder `nodered`.
- **Laadvoorstel** (charging proposal): enter the kWh and pick one of the cheapest periods. You can drag the charging block in the price chart.
- **Slim laden** (smart charging): choose the car, enter how full it is and when it must be ready. RESS charges in the cheapest quarter-hours. It is the same plan as on the dashboard. The car charges without breaks; at 6 A in the most expensive quarter-hours. With an OBD2 dongle in the car and a reader near the charger, the battery level comes from the car by itself (from RESS build 78).
- **Charging without the grid**: if the power from the grid fails, the house runs on the battery and the car does not charge. If it has to charge anyway, tap *Toch laden uit de accu* (charge from the battery anyway) and choose how empty the battery may get. You see beforehand how much the car gets and how long the house still has power after that (from RESS build 82).
- **Finished or stopped early**: below the status you see why charging stopped or still continues. Afterwards the mode goes to *Uit* (off) by itself.
- **Costs** per quarter-hour and in total.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="Status"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="RESS controls"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Planning"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Analysis"> <img src="app/src/main/assets/handleiding/beeld/rplan2.png" width="210" alt="Progress">

- **Status**: what RESS is doing, why and what comes next, with one line per device. Also how much solar bonus already counts this year, if there is a maximum. If the battery does not follow the plan, you see that at the top in a red frame. If your house uses much more or less than normal, you see that at *Verbruik nu* (consumption now, from RESS build 83).
- **Bediening** (controls): Dynamic ESS and solar bonus on or off, and manual charging, discharging or waiting with a countdown clock.
- **Planning**: the prices of two days with the blocks, the battery and the cycles. The charging of the car is pink. **Verloop** (progress) shows per day and per quarter hour what really happened next to what was planned.
- **Analyse** (analysis): the checks by RESS, the discharge plan and the last 25 messages.
- **Instellingen** (gear, administrator only): the same fields as on the dashboard. After *Opslaan* (save) the app reports whether RESS has stored the values. This is also where you find formulas with a start date, correcting amounts, the weekly full charge, a maximum for the solar bonus, external devices and the log. With **Snel instellen** (quick setup) you choose inverters, fuses and batteries and RESS works out the powers; **Jouw opstelling** (your setup) shows how everything is connected, and there you change the limit per phase (from RESS build 82).

Controlling works with *Lokaal* and *VPN*. Through *VRM* you see the last known data.

## 7. Settings

<img src="app/src/main/assets/handleiding/beeld/set.png" width="210" alt="ESS settings"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="210" alt="RESS settings"> <img src="app/src/main/assets/handleiding/beeld/rset2.png" width="210" alt="External devices"> <img src="app/src/main/assets/handleiding/beeld/rset3.png" width="210" alt="Quick setup"> <img src="app/src/main/assets/handleiding/beeld/rset4.png" width="210" alt="Your setup">

| Block | What you arrange there |
| --- | --- |
| Profiel (profile) | your own PIN, fingerprint or face, name on the login screen |
| Verbinding (connection) | local, VPN and VRM, and the charging timer on the Cerbo |
| Accounts | approving requests, managing users |
| App-opties (app options) | how long the app stays unlocked, confirmation on important buttons |
| Dashboard-tegels and Widget | layout of the dashboard and the widgets |
| Backup | making and restoring backups: on the Cerbo, a USB stick, SD card or this phone; interchangeable with the dashboard |
| SD-kaart (SD card) | state of the card in the Cerbo, oldest month, when it is almost full, ejecting it and restoring missing history |
| App resetten (reset app) | erasing everything on this phone |
| Node-RED | restarting RESS on the Cerbo when it no longer responds well |

At the bottom you find **Handleiding** (manual), **Vergrendelen** (lock), **Afmelden** (log out) and the build of the app and of RESS. A user or guest only sees Profiel.

## 8. Connection

The app tries *Lokaal* first, then *VPN* and then *VRM*. A VPN counts as a direct connection: everything works as it does at home. When wifi or VPN comes back, the app switches from *VRM* by itself.

- **Port**: 1883 by default, 8883 with TLS.
- **Tailscale on the Cerbo** (not made by Victron, at your own risk):
  1. Create a Tailscale account and log in with the Tailscale app on your phone.
  2. Install [SetupHelper](https://github.com/kwindrem/SetupHelper) on the Cerbo: put `venus-data-SetupHelperInstall.tgz`, not unpacked, in the root of an empty USB stick, plug it into the Cerbo and restart it.
  3. On the Cerbo, in the old view (*Classic UI*), open *Settings > Package manager* and install [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Then turn on *Settings > General > Remote access via tailscale > Allow remote connections*.
  4. Open the link on the screen and connect the Cerbo to the same account. In Tailscale, turn on *Disable key expiry* for the Cerbo, otherwise you have to log it in again after 180 days.
  5. Enter the Tailscale address of the Cerbo under *VPN* and tap **Test**. You do not need to open ports in your router, so do not.
- **Another app**: data up to 5 minutes old stays on screen when you return; the connection is restored in the background.
- **Rate**: you set how often data refreshes on the dashboard (*Settings > 8. Data usage*).

## 9. Logging in and roles

<img src="app/src/main/assets/handleiding/beeld/inloggen.png" width="300" alt="Login screen"> <img src="docs/readme/rollen.png" width="300" alt="Roles and rights">

The app uses the accounts on the Cerbo, the same as the dashboard. You can only log in at home or through VPN.

| Role | What it may do |
| --- | --- |
| Beheerder (administrator) | everything, with Authenticator code and PIN |
| Gebruiker (user) | look at and control everything, including the timer, smart charging and RESS |
| Gast (guest) | see everything, control nothing |

- What a role may do is fixed and the same as on the dashboard. The administrator gives someone another role under *Accounts*. In the app you find it behind the **?** on every page with controls, and as an overview in the manual under *Roles and rights*.
- If RESS is switched off on the Cerbo, the app shows *RESS staat uit* (RESS is off) instead of old data. You cannot start charging then, but you can stop; the statistics continue.
- Settings, accounts, external devices and learning sessions are for the administrator only. For a guest all buttons are grey; a tap explains why.
- The app locks after 5, 15 or 30 minutes without a touch. After that only the PIN is needed, and after 1 hour the Authenticator code as well.
- You request a new account on the start screen of the dashboard; the administrator approves it.
- **Pincode vergeten?** (forgotten PIN, from RESS build 76): restore it with your date of birth and your security question. If that fails, the app sends a message and an administrator gives you a temporary PIN, which works for 24 hours.
- By default, administrators are not on the login screen; holding it for 5 seconds shows all names. Under *Profiel* (profile) everyone chooses this for themselves, per phone. At least one name always stays visible.
- **Demo bekijken** (view demo) shows the app with made-up data, without an account or connection. Handy for showing the app to others: the buttons work, but nothing is really controlled.

## 10. Widgets

- **EV charger**: status with buttons to start and stop, with the rights of an account. By default that is the first account that logs in and may operate; an administrator can choose another one. If there is no power from the grid, you can only start and stop on the EV charger page.
- **Battery**: state of charge, power, voltage and current.

---

## Security

- The Cerbo checks every PIN; after 5 wrong attempts an account is blocked for 15 minutes.
- Passwords and tokens are stored encrypted on the phone, with a key from the Android Keystore.
- Without logging in, nothing of a configured connection can be seen or copied.
- A command that RESS refuses is reported as refused and is not repeated automatically.

## For developers

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (widgets) and WorkManager.

- The workflow *Testversie bouwen* (build a test version) is started by hand on a branch. It makes a signed APK as a draft release, so it is not public yet.
- A push to `main` builds nothing, but makes the tested version of the same commit public as release `build-N`.
- The workflow *Oude downloads wissen* (delete old downloads) keeps only the latest 10 builds under the releases. It never runs by itself; you start it by hand.
- The APK is signed with a private key, so that an update installs over the previous version. That key is not in the repository but in the protected *Actions secrets* `RELEASE_KEYSTORE_BASE64` and `RELEASE_KEYSTORE_PASSWORD`. If you build the app yourself, you sign it with your own key.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) describes the MQTT messages between the app and RESS (in Dutch).
- The manual is in `app/src/main/assets/handleiding`, with one file per language and the pictures in `beeld`. Dutch is the basis. Links are written as `[text](page.item)` or `[text](app:page)`.
- `python3 tools/documentatie.py` checks that the manual and the readmes match in all languages; `--build N` sets the build number; `tools/pdf.py` makes PDFs of the readme and the manual.
- With every build the five readmes and the manual in five languages are updated, in the same commit.

## License

RESS is released under the [MIT license](LICENSE): you may use, change and share the code as long as you keep the license text with it. The licenses of the components used are in [licenties.txt](app/src/main/assets/licenties.txt), and in the app at the bottom of *Instellingen* (settings) under *Licenties*.
