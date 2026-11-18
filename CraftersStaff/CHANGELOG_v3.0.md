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
 * seis menús 100% YAML: staff list, player list, staff detail, player actions, reports y notes
 * slots, materiales, nombres y lore en MiniMessage; el clic lee el archivo, no el código
 * **nuevo**: cada menú se identifica por un holder propio, nunca por el título
 * quick-actions configurables en el detalle del jugador
 * acciones rápidas: freeze, teleport, inventory, kill y ban

* **Herramientas** 🧰
 * random teleport, night vision, ender chest, inspector y brújula de teletransporte desde el loadout
 * `/inspect` y `/invsee` sólo cuando el objetivo está en tu servidor
 * `/stafflist` con el equipo conectado y su estado

* **Alertas y webhooks** 🔔
 * TPS por debajo del umbral y minería por encima del conteo, con bloques vigilados a elección
 * webhook de Discord con embeds, color, plantillas por evento y URL distinta por evento
 * freeze, unfreeze, clearchat, minería, TPS y reportes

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
 * el manager de acciones se creaba en cada clic y registraba el listener otra vez; ahora hay una sola instancia
 * el título del detalle vuelve a resolver `%player_name%` cuando falta el placeholder nuevo
 * canal de entrada corregido en Paper, donde el registro devuelve un objeto y no un `boolean`
 * comandos normalizados con `Locale.ROOT` para que ningún idioma altere la clave
 * mensajes claros cuando el motor falta, está deshabilitado o habla otro protocolo

* **Configuración** 🧩
 * `config.yml` reorganizado por bloques y con cada opción comentada
 * `messages.yml` en MiniMessage, con placeholders hex y prefijo unificado
 * `items.yml` para el loadout y `menus/*.yml` para cada interfaz
 * fusionador no destructivo: sólo añade las claves nuevas al final, con su bloque de comentarios y sin tocar tus valores
 * `/craftersstaff reload` recarga todo y vuelve a empujar la configuración al motor

* **Build y pruebas** 🧪
 * Java 17 y `api-version: 1.16`, es decir Paper/Spigot 1.16.5 – 1.21.x
 * 52 tests: RecordsEnvelopes, RecordsWire, StaffEnvelopes, StaffInventorySnapshot y ColorUtils
 * uber JAR con `gate-api` dentro y Kyori/Guice relocalizados para no chocar con otros plugins
 * `mvn clean package` es obligatorio tras cambiar `gate-api`, porque el desempaquetado se cachea

* **Instalación** 📦
 * instalar CraftersGate 1.2 antes que CraftersStaff; sin él, Staff se deshabilita con un mensaje claro
 * standalone: Gate + Staff en el mismo servidor, y Gate no abre el bus
 * red: Gate en el proxy y en **todos** los backends, Staff en el proxy
 * apuntar `config.yml` a MySQL/MariaDB o dejar SQLite; el primer arranque crea las tablas e importa lo viejo

* **Limitaciones conocidas** ⚠️
 * permisos en el proxy: sin un proveedor que resuelva `craftersstaff.*`, los comandos de allí se deniegan
 * el loadout no se equipa en un backend que no tenga el satélite local
 * el motor nativo no corre en el proxy: Velocity y BungeeCord sólo enrutan y mantienen el estado de red

-# CraftersStaff 3.0 · Crafters Development · Noviembre 2026
