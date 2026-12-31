[English](README.md) · [Nederlands](README.nl.md) · [Deutsch](README.de.md) · **Français** · [Español](README.es.md)

# RESSS – application Android pour Victron avec Cerbo GX

Application Android pour une installation Victron avec Cerbo GX, batterie domestique et EV Charging Station. L'application affiche les données en direct du Cerbo, les statistiques et le plan, commande la borne de recharge et travaille avec RESS, le pilotage propre sur le Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **Pas de Victron :** RESS est un projet indépendant de RoboSoftNL. Ce n'est pas un produit de Victron Energy, qui ne l'approuve ni ne le prend en charge. Victron, Cerbo GX et VRM sont des noms de Victron Energy.

> **Attention :** ce README décrit le build <!--build-->89<!--/build-->. Les captures d'écran viennent de l'application elle-même, avec des données d'exemple. Les écrans de l'application sont en néerlandais ; le manuel dans l'application existe en cinq langues.

### Dernières modifications

| Build | Modifications |
| --- | --- |
| 89 | Prêt pour RESS build 77. **Statistiques** : sous le graphique de l'énergie figure le total de chaque partie, pour *Morgen* (demain) la prévision, et le niveau de la batterie. **Santé de la batterie** : le rendement des onduleurs par mois, pour la charge, la décharge et les deux ensemble. **Réglages de RESS** : trois champs que RESS n'utilise plus ont disparu. La capacité de la batterie va de 1 à 1000 kWh ; si elle est à 0, *Planning* montre pourquoi il n'y a pas de planning. Balayer parcourt d'abord les boutons, de *Gisteren* (hier) à *History*, puis seulement les autres pages. **Démo** : mise à jour avec les nouveautés. |
| 88 | Prêt pour RESS build 73 à 76. **Sauvegarde** : *Exporteren* (exporter) s'appelle maintenant *Backup*. Vous gardez les sauvegardes sur le Cerbo (5 au plus), sur une clé USB ou une carte SD, ou sur votre téléphone, et vous les restaurez, aussi sur un Cerbo vide. **Carte SD** et **journal** pour l'administrateur, avec un message en cas de problème. **Code PIN oublié** : rétablissez-le avec votre date de naissance et votre question de sécurité, ou avec un code provisoire de l'administrateur. Si votre code PIN change ailleurs, l'ancien code et l'empreinte ne sont plus valables sur le téléphone. **Statistiques** : montants par période, parties à ouvrir et fermer, boutons fixes, et la voiture prévue dans la prévision. **History** : tout est fermé au départ, avec un graphique de la charge. **Borne** : vous voyez pourquoi la charge s'est arrêtée ou continue, un message si la charge intelligente s'arrête trop tôt, et ensuite le mode est sur *Uit* (arrêt). Dans le planning de RESS, la charge de la voiture est en rose. **Prix** : une explication s'ils manquent, des formules avec une date de début et la correction des montants. **Charge complète chaque semaine** et ajustement automatique dans les réglages de RESS. Le **build de RESS** s'affiche à côté de celui de l'application (le numéro suit à partir de RESS build 77). |
| 86 | **Un seul fichier d'export pour l'application et le tableau de bord** (*Configuratie*, à partir de RESS build 70) : ce que vous exportez dans l'application peut être importé sur le tableau de bord, et inversement. Le fichier est chiffré avec votre propre code PIN ; il n'y a plus de mot de passe séparé ni de date d'expiration. Vous voyez d'abord ce qui change, et rien ne change avant de toucher *Overnemen* (appliquer) et de confirmer *Ben je zeker?* (êtes-vous sûr). L'application ajoute ses propres réglages ; le tableau de bord ignore cette partie. Les fichiers d'un ancien build de l'application ne fonctionnent plus. **Nouveau téléphone** : chaque écran jusqu'à la première connexion incluse propose *Importeren uit een bestand* (importer depuis un fichier). Avec un fichier de l'application, la connexion est tout de suite prête. Avec un fichier du tableau de bord, vous saisissez d'abord l'adresse du Cerbo ; l'import continue une fois connecté comme administrateur. **Cerbo vide** (à partir de RESS build 72) : s'il n'y a pas encore d'administrateur, l'application y installe les réglages de RESS et l'administrateur du fichier. **Charge intelligente** (*Slim laden*) : *Start timer* attend le nouveau calcul si vous venez de modifier quelque chose ; s'il n'y a pas assez de temps, le choix s'ouvre tout seul. **History** : une barre touchée glisse vers le haut, et la date et les flèches restent en place. Vous parcourez ainsi les jours avec la même partie ouverte. **Démo** : le tableau des cellules dans JK-BMS a disparu, car toutes les batteries ne les transmettent pas. **Borne** : vos choix ne sont enregistrés qu'avec *Start timer*, comme sur le tableau de bord ; si vous ne démarrez pas, ils sont abandonnés dès que vous allez sur une autre page (pour *Slim laden* à partir de RESS build 71). Si un plan attend d'être démarré sur le tableau de bord, vous le voyez. **Réglages de RESS** : vous ne pouvez enregistrer que lorsque les réglages du Cerbo sont arrivés, et ce que vous tapez reste en place quand de nouvelles données arrivent. **Nouveau module d'accès** : s'il y en a un de prêt, un administrateur reçoit un message et peut l'installer aussitôt (à partir de RESS build 70). |

Les builds plus anciens se trouvent dans [docs/wijzigingen.md](docs/wijzigingen.md) (en néerlandais).

## Sommaire

- [L'application en bref](#lapplication-en-bref)
- [Ce qu'il vous faut](#ce-quil-vous-faut)
- [Installer](#installer)
- [1. Tableau de bord](#1-tableau-de-bord)
- [2. Statistiques](#2-statistiques)
- [3. Plan DESS et RESS](#3-plan-dess-et-ress)
- [4. JK-BMS et santé de la batterie](#4-jk-bms-et-santé-de-la-batterie)
- [5. Borne de recharge](#5-borne-de-recharge)
- [6. RESS](#6-ress)
- [7. Réglages](#7-réglages)
- [8. Connexion](#8-connexion)
- [9. Se connecter et rôles](#9-se-connecter-et-rôles)
- [10. Widgets](#10-widgets)
- [Sécurité](#sécurité)
- [Pour les développeurs](#pour-les-développeurs)
- [Licence](#licence)

---

## L'application en bref

L'application a deux parties. Le bouton en haut à gauche passe de **ESS** (vert) à **RESS** (orange).

| Partie | Page | À quoi elle sert |
| --- | --- | --- |
| ESS | Dashboard (tableau de bord) | Réseau, consommation, soleil, batterie, borne et onduleurs, en direct dans des tuiles |
| ESS | Statistieken (statistiques) | Énergie et réseau par quart d'heure, heure ou jour, la prévision et *History* |
| ESS | DESS / RESS | Ce que la batterie va faire et quand, et ce que coûte alors l'électricité |
| ESS | JK-BMS | Cellules, limites, alarmes et santé de la batterie |
| ESS | Laadpaal (borne) | Charger à la main, avec une minuterie ou intelligemment |
| RESS | Status, Bediening (commande), Planning, Analyse | Voir et commander ce que fait RESS |

- **Connexion** (en haut au centre) : *Lokaal* (local), *VPN* ou *VRM*. Touchez-la pour vous reconnecter.
- La **roue dentée** ouvre *Instellingen* (réglages). Le **?** à sa droite ouvre l'aide de la page ouverte ; aussi sur l'écran de connexion.
- **Balayer** change de page, **tirer vers le bas** actualise, **appuyer 2 secondes** verrouille.

<img src="app/src/main/assets/handleiding/beeld/app.png" width="280" alt="Aide de la page"> <img src="docs/readme/handleiding.png" width="280" alt="Le manuel complet">

Derrière le **?** se trouve une courte explication en texte ; un balayage montre celle des autres pages. Le manuel complet s'ouvre en bas de *Instellingen*. Il a des images, des liens entre les sujets et des liens vers la page dans l'application, si votre rôle peut l'ouvrir. Il y a trois onglets : pages, comment faire (étape par étape) et messages. La recherche porte sur tout. Vous choisissez la langue en haut ; l'application commence avec la langue de votre téléphone.

## Ce qu'il vous faut

| Élément | Nécessaire pour |
| --- | --- |
| Android 8 ou plus récent | l'application |
| Victron Cerbo GX avec **MQTT on LAN** activé | tout |
| **RESS** sur le Cerbo avec le module d'accès (build 56 ou plus récent) | se connecter avec nom et code PIN, et tout ce qui concerne RESS |
| RESS build 60 ou plus récent | les statistiques du Cerbo lui-même au lieu de VRM |
| RESS build 68 ou plus récent | charge intelligente, santé de la batterie, History, demain et la prévision |
| RESS build 69 ou plus récent | le blocage pendant une session d'apprentissage, *RESS staat uit* (RESS éteint), le plan provisoire et le rythme d'actualisation réglé |
| RESS build 70 ou plus récent | le rendement du système et les onduleurs dans les réglages, le résultat après un recalcul, faire et restaurer une sauvegarde, et le message *RESS is nog niet ingesteld* (RESS n'est pas encore configuré) |
| RESS build 71 ou plus récent | près de la batterie domestique, le prochain moment de charge ou de décharge pendant l'attente |
| RESS build 72 ou plus récent | restaurer une sauvegarde sur un Cerbo vide, et chaque différence affichée séparément |
| RESS build 73 ou plus récent | les sauvegardes sur le Cerbo, une clé USB ou une carte SD, les montants dans les statistiques et la minuterie de charge dans RESS |
| RESS build 75 ou plus récent | la voiture prévue dans les statistiques et le planning, l'explication des prix manquants, le graphique de charge, le journal, la charge complète chaque semaine, les formules avec une date de début et la correction des montants |
| RESS build 76 ou plus récent | le code PIN oublié, le code provisoire et la charge intelligente sans interruption |
| RESS build 77 ou plus récent | le numéro de build de RESS à côté de celui de l'application |
| Victron EV Charging Station | la borne et la charge intelligente |
| Un VPN comme Tailscale | commander en déplacement |
| Compte VRM avec access token | regarder en déplacement sans VPN, et le plan de DESS |

Avec un RESS plus ancien, l'application omet ce qui n'existe pas encore.

## Installer

1. Téléchargez le dernier APK sous **Releases** (`RESS-App_…_build<build>_….apk`) et installez-le. Autorisez l'installation depuis une source inconnue.
2. Sur le Cerbo, activez l'option *MQTT on LAN* dans *Réglages > Services > MQTT*.
3. Ouvrez l'application à la maison en wifi et touchez **Verbinding instellen** (configurer la connexion). Saisissez l'adresse du Cerbo, avec le nom d'utilisateur et le mot de passe. Vous avez une sauvegarde de l'application ou du tableau de bord ? Touchez alors **Backup terugzetten** (restaurer une sauvegarde).
4. Touchez votre nom et saisissez votre code PIN. Votre nom n'y est pas, comme pour un administrateur ? Appuyez alors 5 secondes sur l'écran.
5. L'administrateur remplit VPN, VRM et le reste dans *Instellingen > Verbinding* (connexion). Chaque partie a un bouton **Test**.

Vous voulez seulement voir l'application ? Après l'installation, touchez **Demo bekijken** (voir la démo). Il ne faut ni Cerbo, ni VRM, ni compte.

Un nouveau build s'installe simplement par-dessus l'ancien ; vos réglages sont conservés.

---

## 1. Tableau de bord

<img src="app/src/main/assets/handleiding/beeld/dash.png" width="300" alt="Tableau de bord">

- **Net** (réseau) : puissance par phase, avec *Van* (de) et *Naar* (vers) du jour et le montant aux prix par quart d'heure. Un signe moins est un gain.
- **Verbruik** (consommation) et **Zon** (soleil) : maintenant et aujourd'hui.
- **Accu** (batterie) : état de charge, tension, courant et température. Rouge : charge, vert : décharge, orange : repos. En bas, vous voyez quand la batterie atteint son objectif ou son minimum.
- **Laadpaal** (borne) : puissance, état, et les kWh et le coût de la session.
- **ESS / Inverter** : ce que font les onduleurs côté batterie.

L'administrateur choisit les tuiles, leur largeur et leur ordre dans *Instellingen > Dashboard-tegels*.

## 2. Statistiques

<img src="app/src/main/assets/handleiding/beeld/stats.png" width="300" alt="Statistiques"> <img src="app/src/main/assets/handleiding/beeld/stats2.png" width="300" alt="History">

Choisissez *Gisteren* (hier), *Vandaag* (aujourd'hui), *Morgen* (demain), *Week* (semaine) ou *Maand* (mois). La page s'ouvre toujours sur aujourd'hui. Les boutons restent en place quand vous faites défiler ; vous ouvrez et fermez les parties en dessous d'un toucher. Dans *Statistieken* (statistiques), vous balayez d'abord les boutons, de *Gisteren* (hier) à *History*.

- **Énergie** : consommation (violet), borne (jaune), soleil (orange), charge de la batterie (rouge) et décharge (vert). La ligne bleue est la batterie. Le total de chaque partie figure sous le graphique.
- **Réseau** : prélèvement au-dessus de la ligne zéro (rouge), injection en dessous (vert).
- **Prévision** : les barres hachurées et les lignes pointillées viennent de RESS. *Morgen* est gris tant que les prix ne sont pas connus. La source et l'explication figurent en bas de la page.
- **Montants** : ce que vous avez payé et reçu, et ce que la consommation, la borne, le soleil et la batterie ont coûté ou rapporté.
- **12u/24u** : la journée entière, ou de 6 heures avant à 6 heures après maintenant.
- **History** : revenir sur une journée, avec ce que vous avez payé et reçu, et l'avantage du soleil et de la batterie. Une session de charge montre un graphique de la puissance.

| Donnée | À la maison ou par VPN | En déplacement sans VPN |
| --- | --- | --- |
| Statistiques, montants, état de charge | Cerbo, chaque minute | dernière réception du Cerbo, le reste VRM |
| Prix par quart d'heure | Cerbo | dernière réception du Cerbo, sinon VRM |
| Plan DESS | VRM, seulement quand DESS pilote | VRM, seulement quand DESS pilote |

## 3. Plan DESS et RESS

<img src="app/src/main/assets/handleiding/beeld/dess.png" width="300" alt="Plan">

L'onglet du milieu s'appelle **DESS** (vert, Victron pilote par VRM) ou **RESS** (orange, le plan propre), selon ce qui est actif.

- **Plan de charge et prévision de la batterie** : charge, décharge, borne et soleil par quart d'heure. Les barres pleines sont mesurées, les claires sont prévues. La ligne bleue est la batterie, avec l'état de charge minimal en pointillé.
- **Prix de l'énergie** : achat (rouge) et vente (vert), avec le prix actuel. Les blocs de charge sont rouge clair, les blocs de décharge vert clair.
- **Demain** apparaît dès que les prix sont connus, en général après 13:00. S'il manque les prix, il est indiqué pourquoi et quand RESS réessaie.

## 4. JK-BMS et santé de la batterie

<img src="app/src/main/assets/handleiding/beeld/jk.png" width="300" alt="JK-BMS"> <img src="app/src/main/assets/handleiding/beeld/gez.png" width="300" alt="Santé de la batterie">

**JK-BMS** montre ce que le Cerbo transmet sur la batterie : cellules, limites, pilotage de charge, alarmes et historique. C'est seulement pour regarder.

**Accugezondheid** (santé de la batterie) mesure ce que la batterie peut encore contenir. Cela se fait avec une *leersessie* (session d'apprentissage) : la batterie est chargée entièrement, vidée puis rechargée.

- Choisissez *Snelste* (la plus rapide), *Voordeligste* (la moins chère) ou *Nu starten* (démarrer maintenant). Vous voyez d'avance les heures, le coût et le déroulement.
- Faites attention à **Geen reserve** (pas de réserve) : pendant ce temps, il n'y a presque pas de courant en cas de panne du réseau.
- Avec *Overnemen* (reprendre), vous enregistrez dans RESS le rendement et la capacité mesurés.
- *Rendement omvormers* (rendement des onduleurs) montre chaque mois ce qui reste après la charge et la décharge (à partir de RESS build 77).
- Tant qu'une session est en cours, tous les boutons de l'application sont gris. Regarder et arrêter la session reste possible.
- Seul l'administrateur peut commander, à la maison ou par VPN.

## 5. Borne de recharge

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="300" alt="Borne avec charge intelligente">

- **Start laden** (démarrer la charge) et **Stop laden** (arrêter), avec le courant de charge par ampère.
- **Start/stop** et **Stop** : une minuterie avec heure de début et de fin. Elle peut tourner sur le Cerbo ; votre téléphone peut alors rester éteint. À partir de RESS build 73, cela fait partie de RESS ; vous n'avez besoin du flow séparé dans le dossier `nodered` qu'avec un RESS plus ancien.
- **Laadvoorstel** (proposition de charge) : indiquez les kWh et choisissez une des périodes les moins chères. Dans le graphique des prix, vous pouvez déplacer le bloc de charge.
- **Slim laden** (charge intelligente) : choisissez la voiture, indiquez son niveau et l'heure à laquelle elle doit être prête. RESS charge aux quarts d'heure les moins chers. C'est le même plan que sur le tableau de bord. La voiture charge sans interruption ; à 6 A pendant les quarts d'heure les plus chers.
- **Fin ou arrêt anticipé** : sous l'état, vous voyez pourquoi la charge s'est arrêtée ou continue. Ensuite, le mode revient de lui-même sur *Uit* (arrêt).
- **Coûts** par quart d'heure et au total.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="État"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="Commande de RESS"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Plan"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Analyse">

- **Status** (état) : ce que fait RESS, pourquoi et ce qui vient ensuite, avec une ligne par appareil.
- **Bediening** (commande) : Dynamic ESS et bonus solaire activés ou non, et charge, décharge ou attente manuelle avec un compte à rebours.
- **Planning** (plan) : les prix de deux jours avec les blocs, la batterie et les cycles. La charge de la voiture est en rose.
- **Analyse** : les contrôles de RESS, le plan de décharge et les 25 derniers messages.
- **Instellingen** (roue dentée, administrateur seulement) : les mêmes champs que sur le tableau de bord. Après *Opslaan* (enregistrer), l'application indique si RESS a gardé les valeurs. Vous y trouvez aussi les formules avec une date de début, la correction des montants, la charge complète chaque semaine et le journal.

Commander fonctionne avec *Lokaal* et *VPN*. Par *VRM*, vous voyez les dernières données connues.

## 7. Réglages

<img src="app/src/main/assets/handleiding/beeld/set.png" width="300" alt="Réglages de ESS"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="300" alt="Réglages de RESS">

| Bloc | Ce que vous y réglez |
| --- | --- |
| Profiel (profil) | votre code PIN, empreinte ou visage, nom sur l'écran de connexion |
| Verbinding (connexion) | local, VPN et VRM, et la minuterie de charge sur le Cerbo |
| Accounts (comptes) | approuver les demandes, gérer les utilisateurs |
| App-opties (options) | combien de temps l'application reste ouverte, confirmation pour les boutons importants |
| Dashboard-tegels et Widget | disposition du tableau de bord et des widgets |
| Backup (sauvegarde) | faire et restaurer des sauvegardes : sur le Cerbo, une clé USB, une carte SD ou ce téléphone ; échangeables avec le tableau de bord |
| SD-kaart (carte SD) | état de la carte dans le Cerbo, éjection et restauration de l'historique manquant |
| App resetten (réinitialiser) | tout effacer sur ce téléphone |

Tout en bas se trouvent **Handleiding** (manuel), **Vergrendelen** (verrouiller), **Afmelden** (se déconnecter) et le build de l'application et de RESS. Un utilisateur ou un invité ne voit que Profiel.

## 8. Connexion

L'application essaie d'abord *Lokaal*, puis *VPN*, puis *VRM*. Un VPN compte comme une connexion directe : tout fonctionne alors comme à la maison.

- **Port** : 1883 par défaut, 8883 avec TLS.
- **Tailscale sur le Cerbo** (ne vient pas de Victron, à vos propres risques) :
  1. Créez un compte Tailscale et connectez-vous avec l'application Tailscale sur votre téléphone.
  2. Installez [SetupHelper](https://github.com/kwindrem/SetupHelper) sur le Cerbo : placez `venus-data-SetupHelperInstall.tgz`, sans le décompresser, à la racine d'une clé USB vide, branchez-la sur le Cerbo et redémarrez-le.
  3. Sur le Cerbo, dans l'ancien affichage (*Classic UI*), ouvrez *Settings > Package manager* et installez [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Activez ensuite *Settings > General > Remote access via tailscale > Allow remote connections*.
  4. Ouvrez le lien affiché à l'écran et reliez le Cerbo au même compte. Dans Tailscale, activez *Disable key expiry* pour le Cerbo, sinon il faut le reconnecter après 180 jours.
  5. Saisissez l'adresse Tailscale du Cerbo sous *VPN* et touchez **Test**. Il n'est pas nécessaire d'ouvrir des ports sur votre routeur ; ne le faites pas.
- **Autre application** : les données de 5 minutes au plus restent affichées à votre retour ; la connexion se rétablit en arrière-plan.
- **Rythme** : vous réglez la fréquence d'actualisation sur le tableau de bord (*Paramètres > 8. Actualisation*).

## 9. Se connecter et rôles

<img src="app/src/main/assets/handleiding/beeld/inloggen.png" width="300" alt="Écran de connexion"> <img src="docs/readme/rollen.png" width="300" alt="Rôles et droits">

L'application utilise les comptes du Cerbo, les mêmes que le tableau de bord. Se connecter n'est possible qu'à la maison ou par VPN.

| Rôle | Ce qu'il permet |
| --- | --- |
| Beheerder (administrateur) | tout, avec le code de l'Authenticator et le code PIN |
| Gebruiker (utilisateur) | tout voir et tout commander, aussi la minuterie, la charge intelligente et RESS |
| Gast (invité) | tout voir, ne rien commander |

- Ce qu'un rôle peut faire est fixe et identique au tableau de bord. L'administrateur donne un autre rôle dans *Accounts* (comptes). Dans l'application, vous le trouvez derrière le **?** de chaque page avec des commandes, et en résumé dans le manuel sous *Rôles et droits*.
- Si RESS est éteint sur le Cerbo, l'application affiche *RESS staat uit* (RESS est éteint) au lieu d'anciennes données. Démarrer la charge n'est alors pas possible, l'arrêter oui ; les statistiques continuent.
- Les réglages, les comptes et les sessions d'apprentissage sont réservés à l'administrateur. Pour un invité, tous les boutons sont gris ; un appui explique pourquoi.
- L'application se verrouille après 5, 15 ou 30 minutes sans toucher l'écran. Ensuite, seul le code PIN est demandé, et après 1 heure aussi le code de l'Authenticator.
- Vous demandez un nouveau compte sur l'écran d'accueil du tableau de bord ; l'administrateur l'approuve.
- **Pincode vergeten?** (code PIN oublié, à partir de RESS build 76) : rétablissez-le avec votre date de naissance et votre question de sécurité. Si cela échoue, l'application envoie un message et un administrateur vous donne un code provisoire, valable 24 heures.
- Par défaut, les administrateurs ne sont pas sur l'écran de connexion ; un appui de 5 secondes affiche tous les noms. Dans *Profiel* (profil), chacun choisit cela pour soi, par téléphone. Au moins un nom reste toujours visible.
- **Demo bekijken** (voir la démo) montre l'application avec des données fictives, sans compte ni connexion. Pratique pour montrer l'application à d'autres : les boutons fonctionnent, mais rien n'est vraiment commandé.

## 10. Widgets

- **Borne de recharge** : état avec boutons pour démarrer et arrêter, lié à un compte.
- **Batterie** : état de charge, puissance, tension et courant.

---

## Sécurité

- Le Cerbo vérifie chaque code PIN ; après 5 essais erronés, un compte est bloqué pendant 15 minutes.
- Les mots de passe et les tokens sont chiffrés sur le téléphone, avec une clé du Android Keystore.
- Sans se connecter, rien d'une connexion configurée n'est visible ni copiable.
- Un ordre refusé par RESS est signalé comme refusé et n'est pas répété tout seul.

## Pour les développeurs

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (widgets) et WorkManager.

- Chaque push vers `main` construit un APK et une release `build-N` avec GitHub Actions. Modifier seulement des fichiers `.md` ne lance pas de build.
- Le workflow *Oude downloads wissen* (supprimer les anciens téléchargements) ne garde que les 10 derniers builds dans les releases. Il ne tourne jamais de lui-même ; vous le lancez à la main.
- L'APK est signé avec une clé privée, pour qu'une mise à jour s'installe par-dessus la version précédente. Cette clé n'est pas dans le dépôt, mais dans les *Actions secrets* protégés `RELEASE_KEYSTORE_BASE64` et `RELEASE_KEYSTORE_PASSWORD`. Si vous construisez l'application vous-même, vous la signez avec votre propre clé.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) décrit les messages MQTT entre l'application et RESS (en néerlandais).
- Le manuel se trouve dans `app/src/main/assets/handleiding`, avec un fichier par langue et les images dans `beeld`. Le néerlandais est la base. Les liens s'écrivent `[texte](page.partie)` ou `[texte](app:page)`.
- `python3 tools/documentatie.py` vérifie que le manuel et les README concordent dans toutes les langues ; `--build N` définit le numéro de build.
- À chaque build, les cinq README et le manuel en cinq langues sont mis à jour, dans le même commit.

## Licence

RESS est publié sous [licence MIT](LICENSE) : vous pouvez utiliser, modifier et partager le code à condition de conserver le texte de la licence. Les licences des composants utilisés sont dans [licenties.txt](app/src/main/assets/licenties.txt), et dans l'application en bas de *Instellingen* (réglages) sous *Licenties*.
