# Registro de Cambios — CraftersBan v2.9 (Changelog)

**Plugin:** CraftersBan  
**Versión:** 2.9 (Premium Edition)  
**Fecha:** Octubre 2026  
**Compatibilidad:** Spigot / Paper / Purpur 1.13 – 1.21+ | BungeeCord / Velocity  

---

## 🚀 Resumen General de la Versión 2.9
La versión 2.9 introduce una reestructuración profunda en el sistema de numeración y tracking de sanciones, robustez en el ciclo de vida de arranque y conexión con la base de datos, corrección integral del renderizado del prefijo y colores con Adventure/MiniMessage, y nuevas variables globales y de jugador tanto en plantillas de mensajes como en PlaceholderAPI.

---

## 📋 Lista Detallada de Cambios

### 1. 🆔 Separación Total de IDs de Sanción (Secuenciales e Independientes)
- **Separación de contadores de tipo (`type_id`):**
  - **Ban Permanente (`/ban` perm):** Contador global independiente para sanciones de baneo permanente (`#1`, `#2`, ...).
  - **Ban Temporal (`/tempban` o `/ban <tiempo>`):** Contador global independiente para sanciones con expiración temporal (`#1`, `#2`, ...).
  - **IP Ban (`/ipban`):** Contador global propio para baneos por dirección IP.
  - **Mute / IP Mute (`/mute`, `/ipmute`):** Contadores secuenciales separados para silencios por jugador y por IP.
  - **Kicks y Warns (`/kick`, `/warn`):** Contadores secuenciales propios y desacoplados.
- **Nuevo método en Repositorio (`getNextTypeId`):**
  - Implementado en `PunishmentRepository`, `SqlPunishmentRepository` y `CachedPunishmentRepository`:
    ```sql
    SELECT COALESCE(MAX(type_id), 0) + 1 FROM craftersban_punishments WHERE type = ? AND duration [ = -1 | > 0 ]
    ```
- **Integración con la API y Comandos:**
  - `CraftersBanAPIImpl#dispatchPunishment`: Asignación automática de `type_id` correlativo antes de la inserción en base de datos.
  - Comandos actualizados: `BanCommand`, `IpBanCommand`, `MuteCommand`, `IpMuteCommand`, `WarnCommand` y `KickCommand`.

---

### 2. 📊 Nuevas Variables y Placeholders (Estadísticas y Conteos)

#### A. Placeholders de Servidor y Mensajes Internos (`messages.yml` y Kick Screens)
- `%craftersban_total_sanctions%`: Número total acumulado de todas las sanciones en el servidor (bans, mutes, kicks, warns).
- `%craftersban_total_permanent_bans%`: Total acumulado de baneos permanentes en el servidor.
- `%craftersban_total_temporary_bans%`: Total acumulado de baneos temporales en el servidor.
- `%craftersban_total_ip_bans%`: Total acumulado de baneos de IP en el servidor.

#### B. PlaceholderAPI (`%craftersban_<variable>%`)
- **Estadísticas Globales del Servidor (Disponibles incluso sin jugador objetivo):**
  - `%craftersban_total_punishments%` / `%craftersban_total_sanctions%`: Total global de sanciones registradas.
  - `%craftersban_total_permanent_bans%` (alias `%craftersban_total_perm_bans%`): Total global de bans permanentes.
  - `%craftersban_total_temporary_bans%` (alias `%craftersban_total_temp_bans%`): Total global de bans temporales.
  - `%craftersban_total_ip_bans%` (alias `%craftersban_total_ipbans%`): Total global de IP bans.
- **Estadísticas Específicas por Jugador:**
  - `%craftersban_player_total_sanctions%` / `%craftersban_player_total_punishments%`: Total histórico de sanciones del jugador.
  - `%craftersban_player_permanent_bans%`: Total de bans permanentes que ha tenido el jugador.
  - `%craftersban_player_temporary_bans%`: Total de bans temporales que ha tenido el jugador.
  - `%craftersban_player_ip_bans%`: Total de sanciones IP asociadas al jugador.

---

### 3. 🎨 Corrección de Prefijo y Renderizado de Colores (MiniMessage & Adventure)
- **Corrección de degradación en `MessageManager#send()`:**
  - Se eliminó la re-serialización heredada (`LegacyComponentSerializer`) que desarmaba los degradados `<gradient:#ff4b4b:#aa0000>` del prefijo `[CraftersBan]`.
  - Ahora `send()` delega directamente en `sendComponent()`, enviando componentes nativos directos a la consola y a los jugadores.
- **Corrección en comandos y listeners:**
  - `PlayerCommandListener`: Sustituido `sendMessage(getRawString(...))` por `sendComponent(...)` en avisos de lockdown y bloqueo de comandos silenciados.
  - `PlayerChatListener`: Mensajes de mute e IP mute ahora parsean el prefijo y los colores correctamente vía `sendComponent(...)`.
  - `AsyncPlayerChatListener`: Filtrado de palabras bloqueadas actualizado para usar `sendComponent(...)`.
  - `LockdownCommand`, `MuteChatCommand` y `LastUuidCommand`: Unificados para usar `sendComponent(...)`.

---

### 4. 🛠️ Robustez del Ciclo de Vida y Conexión de Base de Datos
- **Corrección de lectura de credenciales en `onEnable()`:**
  - Los parámetros de conexión (`host`, `port`, `name`, `username`, `password`) ahora se leen correctamente de `settings/database.yml` mediante los accessors tipados de `ConfigManager`, evitando deshabilitaciones accidentales al arrancar el plugin (`plugin is disabled`).
- **Trazabilidad de Errores de Conexión:**
  - Se añadió registro detallado del error con stack trace completo (`Level.SEVERE`) en el arranque en caso de falla de inicialización con HikariCP / MySQL / H2.

---

### 5. 📦 Mejoras de Empaquetado y Dependencias
- **Sombreado Guice & MaxMind:**
  - Relocalización limpia de paquetes en el POM (`dev.xunknown.craftersban.libs.*`) para evitar colisiones con otros plugins del ecosistema.
- **Compatibilidad con Paper 1.20+ / 1.21+:**
  - Verificada la compatibilidad con el pipeline de compilación de Maven y despliegue unificado en CircleCI.

---

### 6. 🧩 Manejo Seguro y Opcional de PlaceholderAPI (Cero Crash / Error Amigable)
- **Desacoplamiento total del inyector Guice:**
  - Se eliminó la referencia e import estático de `CraftersBanPlaceholderExpansion` dentro de `CraftersBanModule`, evitando que la JVM intente cargar `me.clip.placeholderapi.expansion.PlaceholderExpansion` en servidores donde no esté instalado el plugin.
  - Esto elimina por completo el molesto y kilométrico `java.lang.NoClassDefFoundError` al encender el servidor.
- **Aviso visual claro y conciso en consola:**
  - Si PlaceholderAPI no está instalado, el plugin inicia normalmente sin fallar y muestra un recuadro de aviso limpio y directo indicando que para activar las variables `%craftersban_...%` solo se debe instalar PlaceholderAPI con su enlace de descarga.
