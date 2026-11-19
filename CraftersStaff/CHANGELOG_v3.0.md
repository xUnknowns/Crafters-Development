# ✨
# CRAFTERSSTAFF v3.0
 * vanish, freeze, staff chat, sesiones, reportes y notas se deciden en el motor de CraftersGate
 * el mismo JAR arranca en Paper, Velocity y BungeeCord
 * nada cambia para el operador: la configuración, los mensajes, los comandos, los menús y los permisos siguen en su sitio

* **Motor central** ⚙️
 * una sola fuente de verdad: vanished, congelados, staff chat y freezer chat viven en el núcleo Rust
 * staff mode, loadout, protecciones y whitelist se resuelven en el pase `staff_mode`
 * TPS y minería se calculan en el núcleo; Java sólo muestrea y entrega la observación
 * reportes, notas, identificadores y paginación salen del dominio `records`
 * pases transaccionales: un pánico nunca deja un freeze a medio aplicar

* **Staff Mode** 🛡️
 * creativo o espectador al entrar, y tu modo de juego real vuelve al salir
 * **nuevo**: `stay-in-creative-on-exit` deja al miembro en creativo al desactivar el modo, para quien sigue construyendo después de la sesión; con la opción apagada se restaura el modo que tenía antes de entrar
 * night vision automática, restauración al reconectar y `enforce-state` tras respawn o cambio de mundo
 * loadout propio en `items.yml`: random teleport, freeze, ender chest, vanish, inspector, night vision y brújula
 * instantáneas de inventario: el inventario real se guarda al entrar y vuelve intacto al salir
 * whitelist de comandos mientras estás de servicio
 * protecciones: sin daño, sin romper bloques y sin abrir cofres si no lo permites, con apertura silenciosa opcional

* **Vanish** 👻
 * oculto de la tab list y de los mobs, cada uno por su lado
 * persistencia al salir de servicio y activación automática al desactivarlo
 * efecto de invisibilidad con amplificador configurable

* **Freeze** ❄️
 * permiso de bypass y `freeze-time` (0 = hasta que un staff lo libere)
 * slowness y blindness configurables
 * aviso al staff, recordatorios repetitivos y ban automático al desconectarse

* **Chats** 💬
 * staff chat con registro opcional en consola y envío a toda la red en modo proxy
 * freezer chat para hablar con el jugador congelado

* **Reportes y notas** 📝
 * categorías editables: Hacks, Scammer, Griefing, Insults, Spam y Other
 * la base de datos se movió al motor: MySQL/MariaDB o SQLite, sin JDBC en el JAR
 * identificadores seguros entre servidores y auditoría con purga a 30 días
 * importación automática de `features.reports.yml` y `notes.yml`, renombrados a `*.imported` sólo si todo entró
 * si la base cae, el servidor sigue: sólo reportes, notas y auditoría quedan fuera, con aviso

* **Menús** 🧭
 * cinco menús 100% YAML: staff list, player list, staff detail, reports y notes
 * **nuevo**: estructura común — las acciones de página viven en una columna a la izquierda y cerrar en la esquina inferior derecha; todo lo demás va rodeado de cristal
 * la cabecera ocupa el slot 4 y el contenido conserva sus 28 slots (10-16, 19-25, 28-34 y 37-43), así que ningún menú pierde capacidad
 * slots, materiales, nombres y lore en MiniMessage; el clic lee el archivo, no el código
 * cada menú se identifica por un holder propio, nunca por el título
 * las tres acciones del detalle (freeze, teleport e inventory) se configuran en `menus/staff_detail.yml`
 * **nuevo**: `player_actions.yml` ya no existe; el menú de acciones y su manager se eliminaron y ningún menú lo consulta
 * **nuevo**: la lista de jugadores es de sólo lectura — las cabezas dicen quién está conectado y no llevan acciones; el único clic es el de cerrar
 * **nuevo**: la línea de estado distingue `ON DUTY` de `OFF DUTY` según el staff mode real del jugador

* **Herramientas** 🧰
 * random teleport, night vision, ender chest, inspector y brújula de teletransporte desde el loadout
 * `/inspect` y `/invsee` sólo cuando el objetivo está en tu servidor
 * `/stafflist` con el equipo conectado y su estado

* **Alertas y webhooks** 🔔
 * TPS por debajo del umbral y minería por encima del conteo, con bloques vigilados a elección
 * webhook de Discord con embeds, color, plantillas por evento y URL distinta por evento
 * freeze, unfreeze, clearchat, minería, TPS y reportes

* **Actualizaciones** 🔄
 * **nuevo**: la comparación es contra `version.txt` (`Plugins version:` y `version: 3.0`), es decir contra lo que hay instalado, no contra lo que el JAR declaró al compilarse
 * el marcador acepta también el formato antiguo de una sola línea y, si falta, se usa la versión de `plugin.yml`
 * **nuevo**: la versión remota sale de Modrinth (`UAUjFHnX`) y es la más alta publicada, no la primera de la lista
 * aviso en consola y en el chat de los operadores y de los portadores de `craftersstaff.update.notify`, declarado en `plugin.yml`
 * la segunda línea es un botón clickable que abre la página de descarga; si el servidor no trae el módulo de chat, cae a texto plano con la URL
 * si el permiso no estuviera declarado, el arranque lo advierte una vez para que no quede invisible en el editor de permisos
 * **nuevo**: CraftersGate repite el aviso en el resto de la red y salta el servidor que lo encontró, así nadie lo lee dos veces
 * sin conexión, Modrinth lento o respuesta inesperada dejan una línea de debug: nunca un error de arranque

* **Red y proxy** 🌐
 * un JAR, tres puntos de entrada: Paper, Velocity y BungeeCord
 * comandos de staff para toda la red con autocompletado global de jugadores
 * inspect e invsee se quedan como `LOCAL_PLAYER` porque exigen tener al jugador al lado
 * si el servidor no tiene el satélite local, CraftersGate ejecuta el comando como último salto

* **Consola y permisos** ⌨️
 * **nuevo**: los comandos de menú avisan desde consola — `/staff list|players|reports`, `/report [list]`, `/note list`, `/inspect`, `/invsee` y `/stafflist` piden jugador
 * **nuevo**: clave `general.menu-player-only` en `messages.yml`
 * los comandos de texto responden también desde consola: `/staff log`, `/note info <jugador>`, `/freeze`, `/unfreeze` y `/clearchat`
 * las acciones de sesión (reportar, crear o aceptar notas) responden `general.must-be-player`
 * un subcomando desconocido muestra el uso y ya no activa staff mode por accidente

* **Correcciones** 🐛
 * crash `ArrayIndexOutOfBoundsException` al dividir el título del menú: eliminado todo el parseo del título
 * el aviso de actualización se enviaba a cualquiera que estuviera conectado; ahora sólo a operadores y al permiso
 * el botón de descarga repetía el prefijo del chat: la línea superior ya lo lleva
 * un servidor sin el módulo de chat ve el aviso igual, en texto plano y con la URL
 * dos backends comparten `getName()`, así que la identidad del servidor incluye el puerto
 * el título del detalle vuelve a resolver `%player_name%` cuando falta el placeholder nuevo
 * canal de entrada corregido en Paper, donde el registro devuelve un objeto y no un `boolean`
 * comandos normalizados con `Locale.ROOT` para que ningún idioma altere la clave
 * mensajes claros cuando el motor falta, está deshabilitado o habla otro protocolo

* **Configuración** 🧩
 * `config.yml` reorganizado por bloques y con cada opción comentada
 * `messages.yml` en MiniMessage, con placeholders hex y prefijo unificado
 * `items.yml` para el loadout y `menus/*.yml` para cada interfaz
 * **nuevo**: `features.update-checker` con `enabled`, `notify-admins`, `permission` y `relay-through-gate`
 * **nuevo**: cada menú guarda `layout-version`; si el archivo instalado es de una estructura anterior se escribe uno nuevo y el viejo queda como `<nombre>.old.yml`, nunca se borra
 * fusionador no destructivo: sólo añade las claves nuevas al final, con su bloque de comentarios y sin tocar tus valores
 * `/craftersstaff reload` recarga todo y vuelve a empujar la configuración al motor

* **Build y pruebas** 🧪
 * Java 17 y `api-version: 1.16`, es decir Paper/Spigot 1.16.5 – 1.21.x
 * 52 tests: RecordsEnvelopes, RecordsWire, StaffEnvelopes, StaffInventorySnapshot y ColorUtils
 * uber JAR con `gate-api` dentro y Kyori/Guice relocalizados para no chocar con otros plugins
 * `mvn clean package` es obligatorio tras cambiar `gate-api`, porque el desempaquetado se cachea
 * **nuevo**: la identidad del plugin se lee en un solo sitio (`PluginInfo`), que consulta `getPluginMeta()` por reflexión y cae al accesor clásico en los servidores que aún no lo traen
 * **nuevo**: todo el chat clickable vive en `ChatNotice`; el resto del código no toca la API de BungeeCord
 * **nuevo**: las llamadas que Paper marcó como obsoletas (`broadcastMessage`, `getLore`, `parseReader`) se sustituyeron o quedaron aisladas, y `mvn compile` no emite ningún aviso de deprecación
 * **nuevo**: `plugin.yml`, `bungee.yml` y `velocity-plugin.json` declaran a Crafters Development como autor

* **Instalación** 📦
 * instalar CraftersGate 1.2 antes que CraftersStaff; sin él, Staff se deshabilita con un mensaje claro
 * standalone: Gate + Staff en el mismo servidor, y Gate no abre el bus
 * red: Gate en el proxy y en **todos** los backends, Staff en el proxy
 * apuntar `config.yml` a MySQL/MariaDB o dejar SQLite; el primer arranque crea las tablas e importa lo viejo
 * `plugins/CraftersStaff/version.txt` se reescribe al cambiar de versión; el aviso de actualización lo lee de ahí

* **Limitaciones conocidas** ⚠️
 * permisos en el proxy: sin un proveedor que resuelva `craftersstaff.*`, los comandos de allí se deniegan
 * el loadout no se equipa en un backend que no tenga el satélite local
 * el motor nativo no corre en el proxy: Velocity y BungeeCord sólo enrutan y mantienen el estado de red

-# CraftersStaff 3.0 · Crafters Development · Noviembre 2026
