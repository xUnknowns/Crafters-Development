# Registro de Cambios — CraftersStaff v3.0

**Plugin:** CraftersStaff
**Versión:** 3.0
**Fecha:** Noviembre 2026
**Compatibilidad:** Paper / Spigot 1.16.5 – 1.21.x (`api-version: 1.16`) · Velocity 3.x · BungeeCord / Waterfall
**Requiere:** CraftersGate 1.2 (`depend: [CraftersGate]`)
**Dependencias opcionales:** LuckPerms, Vault, PlaceholderAPI

---

## Resumen general

La versión 3.0 cierra la migración de CraftersStaff al motor central. El plugin deja de ser
autosuficiente: **vanish, freeze, staff chat, freezer chat, staff mode, sesiones, loadout,
protecciones, alertas, reportes y notas** se deciden en `gate-core-rust` y Java se queda con lo que
sólo Java puede hacer: escuchar eventos, dibujar menús, hablar con Bukkit y aplicar resultados.

Además, el mismo JAR arranca en Paper/Spigot, Velocity y BungeeCord, y en modo proxy expone los 13
comandos de staff para toda la red con autocompletado global de jugadores.

**Se mantiene intacto lo que el operador ya conoce**: `config.yml`, `messages.yml`, `commands.yml`,
los 13 comandos con sus alias, sus permisos y sus archivos de menú no se han modificado. El único
cambio en `plugin.yml` es la dependencia dura de CraftersGate.

---

## 1. Núcleo de estado delegado a Rust

- **Vanish, freeze y chats** ya no se guardan en colecciones Java: el conjunto de jugadores
  congelados, el de vanished, el chat de staff y el chat de congelados viven en el estado del motor.
  Eliminar esa duplicidad era el objetivo principal de la migración: una sola fuente de verdad.
- **Staff mode en el núcleo**: sesiones, loadout, protecciones, whitelist y el ciclo de vida del
  inventario se evalúan en el pase `staff_mode`, que comparte estado con el pase `staff` para que un
  solo evento pueda publicar ambos tipos de resultado.
- **Alertas**: los umbrales de TPS, las reglas de repetición, las audiencias y las alertas de minería
  se calculan en `alerts`. Java sólo muestrea y entrega la observación.
- **Registros**: validación, asignación de identificadores, transiciones de estado, filtros y las
  páginas de los menús se generan en `records`.
- **Pases transaccionales**: el estado de Staff se muta sobre una copia que sólo se confirma si el
  pase termina bien. Un pánico no puede dejar un freeze a medio aplicar.

## 2. Puente con CraftersGate

- **`StaffGate` es la única clase del plugin que sabe que CraftersGate existe.** Resuelve la API por
  el `ServicesManager` usando el *class loader de Gate* y un contrato cuyo payload es `byte[]`, porque
  Bukkit da un loader distinto a cada plugin y el tipo `CraftersGateApi` embebido por Staff no es el
  mismo que publicó Gate.
- **Fallo explícito, no silencioso**: si Gate no está instalado, está deshabilitado, no publicó el
  transporte o habla otro protocolo, el plugin se deshabilita con un mensaje claro en consola.
  Arrancar sin motor significaría dos fuentes de verdad para vanish y freeze.
- **`StaffEnvelopes`** construye los eventos; **`StaffReasons`** centraliza los motivos estables que
  el núcleo devuelve y el plugin traduce; **`StaffLocalState`** guarda lo que sólo el servidor local
  puede saber.
- **Flags pre-resueltos**: `craftersstaff.vanish.view`, `craftersstaff.vanish.total`,
  `craftersstaff.bypass.whitelist`, `craftersstaff.alerts.bypass`, el permiso de bypass de freeze
  configurable y el modo creativo se convierten en bits antes de cruzar la frontera. El núcleo nunca
  consulta permisos ni modos de juego.
- **`StaffActuator` + `StaffEffectHandlers`** aplican los efectos que vuelven; `StaffGate#configure()`
  empuja la configuración que el núcleo no puede leer (`vanish-mode.invisible-to-mobs`,
  `features.freeze.ban-on-quit.*`) y se repite en cada recarga.

## 3. Staff mode, inventarios y protecciones

- **Sesión de staff mode** con loadout, whitelist y protecciones evaluadas en el núcleo.
- **Instantáneas de inventario** serializadas en Java (`StaffInventorySnapshot`): el contenido, la
  armadura y el slot de mano se conservan al entrar y se restauran al salir. El *cuándo* lo dicta el
  núcleo; el *cómo* lo hace Bukkit.
- **Protecciones de staff**: el jugador en modo staff no puede recibir daño, romper bloques ni
  interactuar según la configuración existente, y las comprobaciones se resuelven con el estado del
  motor en lugar de con listas locales.
- **Menús** (`StaffMenuBuilder`, `PlayerActionsMenuManager`, `StaffMenuListener`) siguen siendo
  Java, porque son inventarios de Bukkit, pero su contenido y sus permisos ya vienen decididos.
- **API de sinergia** (`CraftersStaffSynergyAPI`) se publica en el `ServicesManager` como antes, ahora
  alimentada por el estado del núcleo.

## 4. Reportes, notas y auditoría

- **La base de datos se movió al motor.** `gate-store` abre un único pool con `sqlx` sobre
  **MySQL/MariaDB** o **SQLite**, a partir de las credenciales de `config.yml` (`StoreSettings`).
- **Sin JDBC en el JAR**: `onLoad()` ya no descarga ningún driver. Los motores van enlazados en la
  biblioteca nativa, así que desaparece la ventana en la que una descarga fallida rompía el primer
  arranque.
- **`RecordsClient`** expone las operaciones como `CompletableFuture` y se apoya en `RecordsWire` y
  `RecordsEnvelopes`; los errores llegan como `RecordsException` con un código estable
  (`records.not-found`, `records.store-config`, `records.store-offline`).
- **Identificadores seguros**: el contador numérico se incrementa en una transacción del lado del
  motor, de modo que dos servidores sobre la misma base nunca reparten el mismo número.
- **Importación automática del formato anterior**: `RecordsMigrator` lee `features.reports.yml` y
  `notes.yml` —incluida la inconsistencia histórica entre las raíces `features.reports` y `reports`—
  y envía cada fila por los mismos eventos que usa la escritura normal. El archivo original se
  renombra a `*.imported` **sólo** cuando todas las filas fueron aceptadas, así que el proceso es
  idempotente y un corte a mitad se reintenta en el siguiente arranque.
- **Auditoría con purga**: cada hora se eliminan las líneas de registro anteriores a 30 días.
- **La caída de la base de datos no apaga el servidor**: si el pool no abre, se registra el error y
  vanish, freeze, staff mode y los menús siguen funcionando; sólo reportes, notas y auditoría quedan
  no disponibles, con un aviso explícito.

## 5. Alertas de TPS y minería

- **`TPSManager`** sólo muestrea: el umbral y el enfriamiento viven en el núcleo y se envían al
  arrancar y en cada recarga (`pushAlertConfig`); el intervalo de muestreo se deriva del bloque de
  alertas que el operador habilitó.
- **`MiningListener`** entrega la observación y la alerta se decide en Rust, incluida la regla que
  excluye a staff con `craftersstaff.alerts.bypass` **y** a los jugadores en creativo, ahora resuelta
  como un único flag.
- El modo proxy reenvía estas observaciones desde cada backend al proxy por el bus, de modo que la
  alerta se emite una sola vez para toda la red.

## 6. Un JAR, tres plataformas

- **Tres puntos de entrada** en el mismo artefacto:
  - `com.craftersstaff.plugin.CraftersStaffPlugin` (`plugin.yml`, Bukkit).
  - `com.craftersstaff.proxy.bungee.CraftersStaffBungee` (`bungee.yml`).
  - `com.craftersstaff.proxy.velocity.CraftersStaffVelocity` (`velocity-plugin.json`, id
    `craftersstaff`, con dependencia **opcional** de `craftersgate`).
- **`api-version: 1.16`** en el descriptor de Bukkit para declarar el rango objetivo 1.16.5 – 1.21.x.
- **Proxy ligero**: en Velocity y BungeeCord el plugin no ejecuta el motor nativo; mantiene el estado
  de red (`StaffStateManager`, `StaffModePersistence`), enruta comandos y traduce mensajes. El trabajo
  pesado se queda en el backend.
- El proxy no requiere configuración adicional: el estado de red se sincroniza por los canales de
  mensajería que ya existían.

## 7. Comandos globales desde el proxy

- **`StaffCommands`**: catálogo espejo de `commands.yml` con los 13 comandos y sus alias, y con el
  destino de cada uno (`NONE`, `PLAYER`, `LOCAL_PLAYER`). Es la pieza que decide si el argumento se
  resuelve en toda la red.
- **`ProxyCommandBridge`**: arma la línea, resuelve el servidor del objetivo (o el del ejecutor) y
  envía un `COMMAND_REQUEST` con uuid, nombre y la línea sin `/`. Límite de 512 caracteres por línea.
- **`ProxyNetwork`** abstrae las nueve operaciones que cambian según la plataforma (jugadores en
  línea, nombre, búsqueda, servidor de un jugador, envío a servidor, aviso, info, warn).
- **Velocity**: registro con `CommandManager` y `BrigadierCommand`, con `suggests` sobre
  `server.getAllPlayers()`.
- **BungeeCord**: `Command` + `TabExecutor`, porque en la API 1.20 `Command` no declara
  `onTabComplete`.
- **Recepción en el backend**: `StaffNetworkMessageListener` añade el sub-canal `COMMAND_REQUEST`,
  valida la línea contra una **lista blanca** derivada de `StaffCommands.ALL` y la ejecuta en el hilo
  principal: como jugador si el ejecutor está en ese servidor, como consola si está en otro.
  Cualquier comando fuera de la lista se rechaza y se registra.
- **Último salto**: si el servidor no tiene el satélite local, `StaffCommandBridge` de CraftersGate
  recibe el mismo mensaje y lo ejecuta allí, de modo que el comando nunca se pierde.
- **`inspect` e `invsee`** se marcan como `LOCAL_PLAYER` porque abrir un inventario exige tener al
  jugador en el mismo servidor.

## 8. Build y empaquetado

- **`craftersgate.api.version` 1.2** y **`CraftersStaff` 3.0**.
- **`velocity-api 3.1.0`**, **`velocity-brigadier 1.0.0-SNAPSHOT`** y **`slf4j-api 1.7.30`**, todas
  `provided`, con exclusiones para no arrastrar las dependencias transitivas de Guice.
- **`<proc>none</proc>`**: el `velocity-plugin.json` se escribe a mano y se filtra con Maven; dejar
  activo el procesador de anotaciones haría que compitiera por el mismo recurso.
- **`gate-api` se desempaqueta dentro del uber JAR**, de modo que el contrato viaja dentro del
  artefacto y no depende del classpath del servidor.
- **Relocalización** de Kyori y Guice a `com.craftersstaff.plugin.libs.*` para no colisionar con otros
  plugins del ecosistema.
- El uber JAR se escribe en la **raíz del módulo** (`CraftersStaff-v3.0.jar`), no en `target/`.
- **Maven limpio obligatorio** tras cambiar `gate-api`, porque el desempaquetado se cachea.

## 9. Correcciones y robustez

- Se corrigió el registro del canal de entrada: en Paper
  `registerIncomingPluginChannel` devuelve `PluginMessageListenerRegistration`, no un `boolean`.
- Se corrigió `BungeeCommands` para implementar `TabExecutor`, que es donde la API de Bungee declara
  el autocompletado.
- Los nombres de comando se normalizan con `Locale.ROOT` antes de registrarse, evitando que un idioma
  con reglas especiales de mayúsculas altere la clave del comando.
- Los mensajes de error de conexión con el motor indican explícitamente qué falta (plugin ausente,
  deshabilitado, transporte no publicado o protocolo distinto), en lugar de fallar más tarde con un
  `NullPointerException`.

## 10. Retirado

- **Drivers JDBC y todo el acceso a base de datos desde Java.**
- **Los conjuntos locales de vanish y freeze** como fuente de verdad.
- **La comprobación local de umbrales de TPS y de minería**, ahora sustituida por la decisión del
  núcleo.

## 11. Pruebas

- `RecordsEnvelopesTest`, `RecordsWireTest`, `StaffEnvelopesTest`, `StaffInventorySnapshotTest` y
  `ColorUtilsTest`, ejecutados por `mvn clean package`.
- El contrato binario y los pases de estado se prueban del lado Rust dentro del workspace de
  CraftersGate.

## 12. Instalación y migración

- Instalar **CraftersGate 1.2** antes que CraftersStaff; sin él, Staff se deshabilita.
- **Standalone**: Gate + Staff en el mismo servidor. Gate detecta el satélite y no abre el bus.
- **Red**: Gate en el proxy y en **todos** los backends, Staff en el proxy. Los backends sin Staff
  local reciben efectos y menús por el bus y devuelven minería y TPS.
- **Base de datos**: apuntar `config.yml` a MySQL/MariaDB o dejar SQLite. En el primer arranque se
  crean las tablas y se importan automáticamente `features.reports.yml` y `notes.yml` si existen.
- `config.yml`, `messages.yml`, `commands.yml`, los menús y los permisos **no requieren cambios**.

## 13. Limitaciones conocidas

- **Permisos en el proxy**: si el proxy no tiene un proveedor de permisos que resuelva
  `craftersstaff.*`, los comandos ejecutados allí se deniegan. Se recomienda LuckPerms también en el
  proxy.
- **`inspect` e `invsee`** sólo funcionan cuando el objetivo está en el mismo servidor que el staff;
  en otro caso el comando lo informa y no abre ninguna interfaz.
- **El loadout de staff no se equipa en un backend remoto**: `items.yml` es un recurso del satélite
  y no viaja por el bus, así que el equipamiento se aplica donde el satélite está instalado.
- **El motor nativo no corre en el proxy**: Velocity y BungeeCord sólo enrutan y mantienen el estado
  de red.
