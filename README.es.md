[English](README.md) · [Nederlands](README.nl.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · **Español**

# RESS-app – aplicación Android para Victron con Cerbo GX

Aplicación Android para una instalación Victron con Cerbo GX, batería doméstica y EV Charging Station. La aplicación muestra datos en directo del Cerbo, estadísticas y el plan, maneja el cargador y trabaja con RESS, el control propio en el Cerbo ([RESS-Node_Red-Dashboard](https://github.com/Robje72/RESS-Node_Red-Dashboard)).

> **No es de Victron:** RESS es un proyecto propio de RoboSoftNL. No es un producto de Victron Energy, que no lo avala ni le da soporte. Victron, Cerbo GX y VRM son nombres de Victron Energy.

*RESSS* en el logotipo significa RoboSoftNL Energy Storage System Solution.

> **Atención:** este README describe Pre-release 1.0.0 · Build <!--build-->93<!--/build-->. Las capturas son de la propia aplicación, con datos de ejemplo. Las pantallas de la aplicación están en neerlandés; el manual dentro de la aplicación está en cinco idiomas.

### Últimos cambios

| Build | Cambios |
| --- | --- |
| 93 | Listo para RESS build 82 y 83. **Cargar sin red**: si falla la corriente de la red, el coche no carga y la aplicación dice por qué. Con *Toch laden uit de accu* (cargar igualmente desde la batería) eliges hasta dónde puede vaciarse la batería. **Ajuste rápido** (*Snel instellen*) en *Omvormers* (inversores): elige tus inversores, fusibles y baterías, y RESS calcula las potencias. **Tu instalación** (*Jouw opstelling*): ver cómo están conectados la casa y el coche, y cambiar el límite por fase y la corriente de entrada, siempre con una confirmación. El *Laadpaal max* (máximo del cargador) viene ahora de RESS. **Dispositivos externos**: añadirlos tú mismo, abrir su propia página web, y ver arriba la señal Wi-Fi y la batería. **VRM**: cuándo se obtuvo el historial por última vez. **Minimum SoC** va de 5 a 100%, ambos incluidos (todo esto a partir de RESS build 82). **Tener en cuenta el consumo de las últimas horas** (*Verbruik van de laatste uren meewegen*): la planificación mira lo que consume tu casa ahora; en *Status* aparece *Verbruik nu* (consumo ahora), a partir de RESS build 83. El estado de carga se llama ahora *SoC* en todas partes. El manual y el readme tienen imágenes de las pantallas nuevas. |
| 92 | Listo para RESS build 82. **Transcurso** (*Verloop*) en *Planning* (plan): por día y por cuarto de hora, lo que pasó de verdad junto a lo previsto, con el motivo si fue distinto. **Aviso**: si la batería no se carga o descarga según lo previsto, la aplicación lo indica en cada página y en *Status* (ambos a partir de RESS build 80). **Ajustar la hora de inicio desde** (*Starttijd aanpassen vanaf*) en *Cyclusmarges* (márgenes de ciclo): el plan ya no se mueve por unas décimas de céntimo. Al cargar manualmente, la aplicación calcula con la potencia que la batería alcanza de verdad (ambos a partir de RESS build 81). **Reiniciar Node-RED** en *Instellingen* (ajustes), solo para un administrador (a partir de RESS build 82). **Registro** (*Logboek*): elige un día y toca *Tonen* (mostrar) u *Opslaan* (guardar); las líneas tienen ahora su propia ventana. |
| 91 | Listo para RESS build 79. **Dispositivos externos** (solo administrador): vincular dispositivos propios, por ejemplo en una bomba de calor, y ver lo que miden. **Nivel de batería del coche**: con un dongle OBD2, *Accu bij aanvang* (batería al empezar) se rellena solo, y *Gegevens uit de auto* (datos del coche) muestra el resto. **Bono solar**: un máximo al año, y en *Status* cuánto cuenta ya. **Tarjeta SD**: el mes más antiguo y cuándo estará casi llena. Estos cuatro funcionan a partir de RESS build 78. **Conexión**: si vuelve el wifi o la VPN, la aplicación deja VRM sola, y un aviso dice qué puedes hacer. **Copia de seguridad**: siempre eliges dónde se guarda. **Widgets**: el widget del cargador pertenece ahora por sí solo a la primera persona que inicia sesión y puede manejar, también a un administrador y después de restaurar una copia de seguridad. Si todavía no pertenece a nadie, pone *Geen account* (sin cuenta). Los valores de los dos widgets se actualizan siempre cada cuarto de hora. |

Los builds anteriores están en [docs/wijzigingen.md](docs/wijzigingen.md) (en neerlandés).

## Contenido

- [La aplicación en resumen](#la-aplicación-en-resumen)
- [Qué necesitas](#qué-necesitas)
- [Instalar](#instalar)
- [1. Panel](#1-panel)
- [2. Estadísticas](#2-estadísticas)
- [3. Plan DESS y RESS](#3-plan-dess-y-ress)
- [4. JK-BMS y salud de la batería](#4-jk-bms-y-salud-de-la-batería)
- [5. Cargador](#5-cargador)
- [6. RESS](#6-ress)
- [7. Ajustes](#7-ajustes)
- [8. Conexión](#8-conexión)
- [9. Iniciar sesión y roles](#9-iniciar-sesión-y-roles)
- [10. Widgets](#10-widgets)
- [Seguridad](#seguridad)
- [Para desarrolladores](#para-desarrolladores)
- [Licencia](#licencia)

---

## La aplicación en resumen

La aplicación tiene dos partes. Con el botón de arriba a la izquierda cambias entre **ESS** (verde) y **RESS** (naranja).

| Parte | Página | Para qué |
| --- | --- | --- |
| ESS | Dashboard (panel) | Red, consumo, sol, batería, cargador e inversores, en directo en mosaicos |
| ESS | Statistieken (estadísticas) | Energía y red por cuarto de hora, hora o día, la previsión y *History* |
| ESS | DESS / RESS | Qué va a hacer la batería y cuándo, y cuánto cuesta entonces la electricidad |
| ESS | JK-BMS | Celdas, límites, alarmas y la salud de la batería |
| ESS | Laadpaal (cargador) | Cargar a mano, con un temporizador o de forma inteligente |
| RESS | Status, Bediening (control), Planning, Analyse | Ver y manejar lo que hace RESS |

- **Conexión** (arriba en el centro): *Lokaal* (local), *VPN* o *VRM*. Tócala para volver a conectar.
- La **rueda dentada** abre *Instellingen* (ajustes). El **?** a su derecha abre la ayuda de la página abierta; también en la pantalla de inicio de sesión.
- **Deslizar** cambia de página, **tirar hacia abajo** actualiza, **mantener 2 segundos** bloquea.

<img src="app/src/main/assets/handleiding/beeld/app.png" width="280" alt="Ayuda de la página"> <img src="docs/readme/handleiding.png" width="280" alt="El manual completo">

Detrás del **?** hay una explicación breve en texto; al deslizar ves la de las demás páginas. El manual completo se abre abajo en *Instellingen*. Tiene imágenes, enlaces entre los temas y enlaces a la página en la aplicación, si tu rol puede abrirla. Hay tres pestañas: páginas, cómo se hace (paso a paso) y mensajes. La búsqueda lo recorre todo. El idioma se elige arriba; la aplicación empieza con el idioma de tu teléfono.

## Qué necesitas

| Elemento | Necesario para |
| --- | --- |
| Android 8 o más reciente | la aplicación |
| Victron Cerbo GX con **MQTT on LAN** activado | todo |
| **RESS** en el Cerbo con el módulo de acceso (build 56 o más reciente) | iniciar sesión con nombre y PIN, y todo lo de RESS |
| RESS build 60 o más reciente | estadísticas del propio Cerbo en lugar de VRM |
| RESS build 68 o más reciente | carga inteligente, salud de la batería, History, mañana y la previsión |
| RESS build 69 o más reciente | el bloqueo durante una sesión de aprendizaje, *RESS staat uit* (RESS apagado), el plan provisional y el ritmo de actualización elegido |
| RESS build 70 o más reciente | el rendimiento del sistema y los inversores en los ajustes, el resultado tras recalcular, hacer y restaurar una copia, y el mensaje *RESS is nog niet ingesteld* (RESS aún no está configurado) |
| RESS build 71 o más reciente | junto a la batería doméstica, el próximo momento de carga o descarga durante la espera |
| RESS build 72 o más reciente | restaurar una copia en un Cerbo vacío, y cada diferencia por separado en la lista |
| RESS build 73 o más reciente | copias en el Cerbo, una memoria USB o tarjeta SD, los importes en Estadísticas y el temporizador de carga en el propio RESS |
| RESS build 75 o más reciente | el coche previsto en Estadísticas y la planificación, la explicación de los precios que faltan, el gráfico de carga, el registro, la carga completa semanal, fórmulas con fecha de inicio y corregir importes |
| RESS build 76 o más reciente | PIN olvidado, el PIN provisional y la carga inteligente sin interrupciones |
| RESS build 77 o más reciente | el número de build de RESS junto al de la aplicación |
| RESS build 78 o más reciente | el nombre de versión de RESS junto al número de build, los dispositivos externos, el nivel de batería leído del coche, un máximo para el bono solar y el mes más antiguo en la tarjeta SD |
| RESS build 80 o más reciente | el transcurso de un día (lo real junto a lo previsto) y el aviso si la batería no sigue el plan |
| RESS build 81 o más reciente | *Starttijd aanpassen vanaf* (ajustar la hora de inicio desde), y calcular con la potencia de carga que la batería alcanza de verdad |
| RESS build 82 o más reciente | reiniciar Node-RED desde la aplicación, cargar sin red, *Snel instellen* (ajuste rápido), *Jouw opstelling* (tu instalación), y añadir dispositivos externos uno mismo |
| RESS build 83 o más reciente | *Verbruik van de laatste uren meewegen* (tener en cuenta el consumo de las últimas horas), y ver y cambiar la corriente de entrada de los inversores |
| Victron EV Charging Station | el cargador y la carga inteligente |
| Una VPN como Tailscale | manejarlo fuera de casa |
| Cuenta VRM con access token | mirar fuera de casa sin VPN, y el plan de DESS |

Con un RESS más antiguo, la aplicación omite lo que todavía no existe.

## Instalar

1. Descarga el último APK en **Releases** (`RESS-App_…_build<nr>_….apk`) e instálalo. Permite instalar desde un origen desconocido.
2. En el Cerbo, activa la opción *MQTT on LAN* en *Ajustes > Services > MQTT*.
3. Abre la aplicación en casa con wifi y toca **Verbinding instellen** (configurar conexión). Escribe la dirección del Cerbo, con usuario y contraseña. ¿Tienes una copia de la aplicación o del panel? Toca entonces **Backup terugzetten** (restaurar una copia).
4. Toca tu nombre y escribe tu PIN. ¿No aparece tu nombre, como con un administrador? Mantén pulsada la pantalla 5 segundos.
5. El administrador rellena VPN, VRM y lo demás en *Instellingen > Verbinding* (conexión). Cada parte tiene un botón **Test**.

¿Solo quieres ver la aplicación? Después de instalarla, toca **Demo bekijken** (ver demo). No hace falta Cerbo, VRM ni cuenta.

Un build nuevo se instala encima del anterior; tus ajustes se conservan.

---

## 1. Panel

<img src="app/src/main/assets/handleiding/beeld/dash.png" width="300" alt="Panel">

- **Net** (red): potencia por fase, con *Van* (de) y *Naar* (a) de hoy y el importe a precios por cuarto de hora. Un signo menos son ingresos.
- **Verbruik** (consumo) y **Zon** (sol): ahora y hoy.
- **Accu** (batería): estado de carga, tensión, corriente y temperatura. Rojo es cargar, verde es descargar, naranja es reposo. Abajo ves cuándo llega la batería a su objetivo o a su mínimo.
- **Laadpaal** (cargador): potencia, estado, y los kWh y el coste de la sesión.
- **ESS / Inverter**: lo que hacen los inversores en el lado de la batería.

El administrador elige los mosaicos, su ancho y el orden en *Instellingen > Dashboard-tegels*.

## 2. Estadísticas

<img src="app/src/main/assets/handleiding/beeld/stats.png" width="300" alt="Estadísticas"> <img src="app/src/main/assets/handleiding/beeld/stats2.png" width="300" alt="History">

Elige *Gisteren* (ayer), *Vandaag* (hoy), *Morgen* (mañana), *Week* (semana) o *Maand* (mes). La página empieza siempre en hoy. Los botones se quedan en su sitio al desplazarte; las partes de debajo se abren y cierran con un toque. En *Statistieken* (estadísticas) deslizas primero por los botones, de *Gisteren* (ayer) a *History*.

- **Energía**: consumo (morado), cargador (amarillo), sol (naranja), carga de la batería (rojo) y descarga (verde). La línea azul es la batería. Debajo del gráfico aparece el total de cada parte.
- **Red**: lo que tomas por encima de la línea cero (rojo), lo que devuelves por debajo (verde).
- **Previsión**: las barras rayadas y las líneas de puntos vienen de RESS. *Morgen* está en gris hasta que se conocen los precios. La fuente y la explicación están abajo en la página.
- **Importes**: lo que pagaste y recibiste, y lo que costaron o rindieron el consumo, el cargador, el sol y la batería.
- **12u/24u**: el día entero, o de 6 horas antes a 6 horas después de ahora.
- **History**: mirar atrás un día, con lo que pagaste y recibiste, y la ventaja del sol y la batería. En una sesión de carga aparece un gráfico de la potencia.

| Dato | En casa o por VPN | Fuera sin VPN |
| --- | --- | --- |
| Estadísticas, importes, estado de carga | Cerbo, cada minuto | lo último recibido del Cerbo, el resto VRM |
| Precios por cuarto de hora | Cerbo | lo último recibido del Cerbo, si no VRM |
| Plan DESS | VRM, solo si controla DESS | VRM, solo si controla DESS |

## 3. Plan DESS y RESS

<img src="app/src/main/assets/handleiding/beeld/dess.png" width="300" alt="Plan">

La pestaña central se llama **DESS** (verde, Victron controla a través de VRM) o **RESS** (naranja, el plan propio), según lo que esté activo.

- **Plan de carga y previsión de la batería**: cargar, descargar, cargador y sol por cuarto de hora. Las barras llenas son medidas, las claras son previstas. La línea azul es la batería, con el estado de carga mínimo como línea de puntos.
- **Precios de la energía**: compra (rojo) y venta (verde), con el precio actual. Los bloques de carga son rojo claro, los de descarga verde claro.
- **Mañana** aparece en cuanto se conocen los precios, normalmente después de las 13:00. Si faltan los precios, pone por qué y cuándo lo vuelve a intentar RESS.

## 4. JK-BMS y salud de la batería

<img src="app/src/main/assets/handleiding/beeld/jk.png" width="300" alt="JK-BMS"> <img src="app/src/main/assets/handleiding/beeld/gez.png" width="300" alt="Salud de la batería">

**JK-BMS** muestra lo que el Cerbo transmite de la batería: celdas, límites, control de carga, alarmas e historial. Es solo para mirar.

**Accugezondheid** (salud de la batería) mide cuánto cabe todavía en la batería. Para eso hay una *leersessie* (sesión de aprendizaje): la batería se llena del todo, se vacía y se vuelve a llenar.

- Elige *Snelste* (la más rápida), *Voordeligste* (la más barata) o *Nu starten* (empezar ahora). Ves de antemano las horas, el coste y el desarrollo.
- Fíjate en **Geen reserve** (sin reserva): en ese tiempo casi no hay corriente si se va la red.
- Con *Overnemen* (aplicar) pones en RESS el rendimiento y la capacidad medidos.
- *Rendement omvormers* (rendimiento de los inversores) muestra cada mes cuánto queda al cargar y descargar (a partir de RESS build 77).
- Mientras hay una sesión en marcha, todos los botones de la aplicación están en gris. Sí puedes mirar y parar la sesión.
- Solo el administrador puede manejarlo, en casa o por VPN.

## 5. Cargador

<img src="app/src/main/assets/handleiding/beeld/ev.png" width="210" alt="Cargador con carga inteligente"> <img src="app/src/main/assets/handleiding/beeld/ev2.png" width="210" alt="Sin red: el coche no carga"> <img src="app/src/main/assets/handleiding/beeld/ev3.png" width="210" alt="Cargar desde la batería">

- **Start laden** (iniciar carga) y **Stop laden** (parar), con la corriente de carga de 1 A en 1 A.
- **Start/stop** y **Stop**: un temporizador con hora de inicio y de fin. Puede funcionar en el Cerbo; entonces tu teléfono no tiene que estar encendido. A partir de RESS build 73 eso está en el propio RESS; solo con un RESS más antiguo necesitas el flow aparte de la carpeta `nodered`.
- **Laadvoorstel** (propuesta de carga): indica los kWh y elige uno de los periodos más baratos. En el gráfico de precios puedes arrastrar el bloque de carga.
- **Slim laden** (carga inteligente): elige el coche, indica lo lleno que está y cuándo debe estar listo. RESS carga en los cuartos de hora más baratos. Es el mismo plan que en el panel. El coche carga sin interrupciones; a 6 A en los cuartos de hora más caros. Con un dongle OBD2 en el coche y un lector cerca del cargador, el nivel de batería llega solo desde el coche (a partir de RESS build 78).
- **Cargar sin red**: si falla la corriente de la red, la casa funciona con la batería y el coche no carga. Si tiene que cargar igualmente, toca *Toch laden uit de accu* (cargar igualmente desde la batería) y elige hasta dónde puede vaciarse la batería. Ves antes cuánto recibe el coche y cuánto tiempo le queda de corriente a la casa después (a partir de RESS build 82).
- **Terminado o parado antes**: debajo del estado ves por qué la carga paró o continúa. Después el modo pasa solo a *Uit* (apagado).
- **Costes** por cuarto de hora y en total.

## 6. RESS

<img src="app/src/main/assets/handleiding/beeld/rstatus.png" width="210" alt="Estado"> <img src="app/src/main/assets/handleiding/beeld/rbed.png" width="210" alt="Control de RESS"> <img src="app/src/main/assets/handleiding/beeld/rplan.png" width="210" alt="Plan"> <img src="app/src/main/assets/handleiding/beeld/rana.png" width="210" alt="Análisis"> <img src="app/src/main/assets/handleiding/beeld/rplan2.png" width="210" alt="Transcurso">

- **Status** (estado): qué hace RESS, por qué y qué viene después, con una línea por aparato. También cuánto bono solar cuenta ya este año, si hay un máximo. Si la batería no sigue el plan, aparece arriba en un recuadro rojo. Si tu casa consume mucho más o menos de lo normal, aparece en *Verbruik nu* (consumo ahora, a partir de RESS build 83).
- **Bediening** (control): Dynamic ESS y bono solar encendidos o apagados, y cargar, descargar o esperar a mano con cuenta atrás.
- **Planning** (plan): los precios de dos días con los bloques, la batería y los ciclos. La carga del coche es rosa. **Verloop** (transcurso) muestra por día y por cuarto de hora lo que pasó de verdad junto a lo previsto.
- **Analyse** (análisis): las comprobaciones de RESS, el plan de descarga y los últimos 25 mensajes.
- **Instellingen** (rueda dentada, solo administrador): los mismos campos que en el panel. Después de *Opslaan* (guardar), la aplicación dice si RESS ha guardado los valores. Aquí están también las fórmulas con fecha de inicio, corregir importes, la carga completa semanal, un máximo para el bono solar, los dispositivos externos y el registro. Con **Snel instellen** (ajuste rápido) eliges inversores, fusibles y baterías y RESS calcula las potencias; **Jouw opstelling** (tu instalación) muestra cómo está todo conectado, y allí cambias el límite por fase (a partir de RESS build 82).

El manejo funciona con *Lokaal* y *VPN*. Por *VRM* ves los últimos datos conocidos.

## 7. Ajustes

<img src="app/src/main/assets/handleiding/beeld/set.png" width="210" alt="Ajustes de ESS"> <img src="app/src/main/assets/handleiding/beeld/rset.png" width="210" alt="Ajustes de RESS"> <img src="app/src/main/assets/handleiding/beeld/rset2.png" width="210" alt="Dispositivos externos"> <img src="app/src/main/assets/handleiding/beeld/rset3.png" width="210" alt="Ajuste rápido"> <img src="app/src/main/assets/handleiding/beeld/rset4.png" width="210" alt="Tu instalación">

| Bloque | Qué se regula ahí |
| --- | --- |
| Profiel (perfil) | tu PIN, huella o cara, nombre en la pantalla de inicio de sesión |
| Verbinding (conexión) | local, VPN y VRM, y el temporizador de carga en el Cerbo |
| Accounts (cuentas) | aprobar solicitudes, gestionar usuarios |
| App-opties (opciones) | cuánto tiempo sigue abierta la aplicación, confirmación en botones importantes |
| Dashboard-tegels y Widget | disposición del panel y de los widgets |
| Backup (copia de seguridad) | hacer y restaurar copias: en el Cerbo, una memoria USB, una tarjeta SD o este teléfono; intercambiables con el panel |
| SD-kaart (tarjeta SD) | estado de la tarjeta en el Cerbo, mes más antiguo, cuándo estará casi llena, expulsarla y restaurar el historial que falta |
| App resetten (restablecer) | borrarlo todo en este teléfono |
| Node-RED | reiniciar RESS en el Cerbo cuando ya no responde bien |

Abajo del todo están **Handleiding** (manual), **Vergrendelen** (bloquear), **Afmelden** (cerrar sesión) y el build de la aplicación y de RESS. Un usuario o invitado solo ve Profiel.

## 8. Conexión

La aplicación prueba primero *Lokaal*, luego *VPN* y luego *VRM*. Una VPN cuenta como conexión directa: todo funciona entonces como en casa. Si vuelve el wifi o la VPN, la aplicación deja *VRM* sola.

- **Puerto**: 1883 por defecto, 8883 con TLS.
- **Tailscale en el Cerbo** (no es de Victron, bajo tu responsabilidad):
  1. Crea una cuenta de Tailscale e inicia sesión con la aplicación Tailscale en tu teléfono.
  2. Instala [SetupHelper](https://github.com/kwindrem/SetupHelper) en el Cerbo: pon `venus-data-SetupHelperInstall.tgz`, sin descomprimir, en la raíz de una memoria USB vacía, conéctala al Cerbo y reinícialo.
  3. En el Cerbo, en la vista antigua (*Classic UI*), abre *Settings > Package manager* e instala [TailscaleGX](https://github.com/kwindrem/TailscaleGX). Activa después *Settings > General > Remote access via tailscale > Allow remote connections*.
  4. Abre el enlace de la pantalla y conecta el Cerbo a la misma cuenta. En Tailscale, activa *Disable key expiry* para el Cerbo; si no, tendrás que volver a conectarlo a los 180 días.
  5. Escribe la dirección de Tailscale del Cerbo en *VPN* y toca **Test**. No hace falta abrir puertos en tu router, así que no lo hagas.
- **Otra aplicación**: los datos de hasta 5 minutos siguen ahí cuando vuelves; la conexión se restablece en segundo plano.
- **Ritmo**: cada cuánto se actualizan los datos se ajusta en el panel (*Ajustes > 8. Consumo de datos*).

## 9. Iniciar sesión y roles

<img src="app/src/main/assets/handleiding/beeld/inloggen.png" width="300" alt="Pantalla de inicio de sesión"> <img src="docs/readme/rollen.png" width="300" alt="Roles y permisos">

La aplicación usa las cuentas del Cerbo, las mismas que el panel. Solo se puede iniciar sesión en casa o por VPN.

| Rol | Qué puede hacer |
| --- | --- |
| Beheerder (administrador) | todo, con código del Authenticator y PIN |
| Gebruiker (usuario) | verlo y manejarlo todo, también el temporizador, la carga inteligente y RESS |
| Gast (invitado) | verlo todo, no manejar nada |

- Lo que puede hacer un rol es fijo e igual que en el panel. El administrador da otro rol en *Accounts* (cuentas). En la aplicación lo encuentras detrás del **?** en cada página con mandos, y como resumen en el manual en *Roles y permisos*.
- Si RESS está apagado en el Cerbo, la aplicación muestra *RESS staat uit* (RESS está apagado) en lugar de datos antiguos. Entonces no se puede iniciar la carga, pero sí parar; las estadísticas continúan.
- Los ajustes, las cuentas, los dispositivos externos y las sesiones de aprendizaje son solo para el administrador. Para un invitado todos los botones están en gris; al tocarlos se explica por qué.
- La aplicación se bloquea tras 5, 15 o 30 minutos sin tocarla. Después solo hace falta el PIN, y tras 1 hora también el código del Authenticator.
- Una cuenta nueva se solicita en la pantalla de inicio del panel; el administrador la aprueba.
- **Pincode vergeten?** (PIN olvidado, a partir de RESS build 76): recupéralo con tu fecha de nacimiento y tu pregunta de seguridad. Si no funciona, la aplicación envía un aviso y un administrador te da un PIN provisional, que vale 24 horas.
- Por defecto, los administradores no están en la pantalla de inicio de sesión; al mantenerla pulsada 5 segundos aparecen todos los nombres. En *Profiel* (perfil) cada uno lo elige para sí mismo, por teléfono. Siempre queda visible al menos un nombre.
- **Demo bekijken** (ver demo) muestra la aplicación con datos inventados, sin cuenta ni conexión. Práctico para enseñar la aplicación a otros: los botones funcionan, pero no se controla nada de verdad.

## 10. Widgets

- **Cargador**: estado con botones para iniciar y parar, con los permisos de una cuenta. Por defecto es la primera cuenta que inicia sesión y puede manejar; un administrador puede elegir otra. Si no llega corriente de la red, solo puedes iniciar y parar en la página Cargador.
- **Batería**: estado de carga, potencia, tensión y corriente.

---

## Seguridad

- El Cerbo comprueba cada PIN; tras 5 intentos fallidos, una cuenta queda bloqueada 15 minutos.
- Las contraseñas y los tokens se guardan cifrados en el teléfono, con una clave del Android Keystore.
- Sin iniciar sesión no se puede ver ni copiar nada de una conexión configurada.
- Una orden que RESS rechaza se muestra como rechazada y no se repite sola.

## Para desarrolladores

Kotlin, Jetpack Compose, HiveMQ MQTT, Glance (widgets) y WorkManager.

- El workflow *Testversie bouwen* (crear una versión de prueba) se inicia a mano en una rama. Crea un APK firmado como borrador de release, así que todavía no es público.
- Un push a `main` no compila nada, pero hace pública la versión probada del mismo commit como release `build-N`.
- El workflow *Oude downloads wissen* (borrar descargas antiguas) deja solo los 10 últimos builds en las releases. Nunca se ejecuta solo; se inicia a mano.
- El APK está firmado con una clave privada, para que una actualización se instale encima de la versión anterior. Esa clave no está en el repositorio, sino en los *Actions secrets* protegidos `RELEASE_KEYSTORE_BASE64` y `RELEASE_KEYSTORE_PASSWORD`. Si compilas la aplicación tú mismo, la firmas con tu propia clave.
- [docs/ress-mqtt.md](docs/ress-mqtt.md) describe los mensajes MQTT entre la aplicación y RESS (en neerlandés).
- El manual está en `app/src/main/assets/handleiding`, con un archivo por idioma y las imágenes en `beeld`. El neerlandés es la base. Los enlaces se escriben como `[texto](página.parte)` o `[texto](app:página)`.
- `python3 tools/documentatie.py` comprueba que el manual y los README coinciden en todos los idiomas; `--build N` pone el número de build; `tools/pdf.py` crea PDF del README y del manual.
- Con cada build se actualizan los cinco README y el manual en cinco idiomas, en el mismo commit.

## Licencia

RESS se publica con la [licencia MIT](LICENSE): puedes usar, modificar y compartir el código si conservas el texto de la licencia. Las licencias de los componentes usados están en [licenties.txt](app/src/main/assets/licenties.txt), y en la aplicación abajo en *Instellingen* (ajustes), en *Licenties*.
