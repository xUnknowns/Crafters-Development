# Contrato de datos entre el plugin y CraftersLogin

**Versión propuesta:** `1.0`  
**Estado:** especificación previa a la implementación  
**Objetivo:** definir la información que el plugin debe enviar al frontend para que CraftersLogin pueda mostrar el panel, la lista de jugadores, el detalle de cada jugador, las estadísticas, el estado del servidor y los avatares.

## 1. Resumen ejecutivo

Para que la aplicación pueda mostrar correctamente su interfaz administrativa, el plugin debe enviar principalmente **dos tipos de información**: un estado inicial completo y actualizaciones incrementales en tiempo real. El estado inicial permite llenar la aplicación después de abrirla o sincronizarla; los eventos incrementales mantienen actualizados los jugadores que entran, salen, cambian de estado o reciben una modificación.

La información central es la entidad `Player`. Las pantallas actuales leen directamente los campos `id`, `name`, `uuid`, `ip_address`, `is_premium`, `is_online`, `is_authenticated`, `login_method`, `last_seen`, `created_date` e `ip_history` [1] [2] [3] [4]. Las estadísticas no necesitan un objeto independiente: el frontend puede calcularlas a partir de la lista de jugadores. El plugin puede enviar un resumen opcional para acelerar el dashboard cuando la cantidad de jugadores sea muy grande.

> **Importante:** el plugin no debe enviar contraseñas, tokens de base de datos, claves privadas ni tokens de autenticación de la aplicación al frontend. El frontend necesita datos de visualización y acciones autorizadas, no secretos de infraestructura.

## 2. Qué necesita recibir el frontend

| Grupo | Necesidad | Obligatorio | Motivo |
|---|---|---:|---|
| Identidad del jugador | `id`, `name`, `uuid` | Sí | Permite identificar, listar y abrir el detalle del jugador. |
| Estado de conexión | `is_online`, `is_authenticated`, `last_seen` | Sí | Alimenta los indicadores Online/Offline, autenticación y actividad reciente. |
| Tipo de cuenta | `is_premium`, `login_method` | Sí | Alimenta las tarjetas Premium/No-Premium y el gráfico de métodos de login. |
| Red y seguridad operativa | `ip_address`, `ip_history` | Recomendado | Permite mostrar la IP actual y el historial de direcciones. |
| Registro | `created_date` | Recomendado | Permite calcular nuevos registros del día, semana y mes. |
| Servidor | `server.id`, `server.name`, `server.status` | Sí si hay varios servidores | Permite saber de qué servidor proviene el dato y mostrar su estado. |
| Sincronización | `generated_at`, `sequence` o `cursor` | Sí | Permite ordenar eventos, evitar duplicados y saber si la copia local está actualizada. |
| Avatar | `uuid` como mínimo; recursos de imagen opcionales | `uuid` sí | El frontend puede derivar un avatar a partir del UUID; para modo offline se recomienda enviar o exponer recursos cacheables. |

## 3. Payload de estado inicial

El plugin debe poder responder a una solicitud de sincronización con un snapshot completo. El formato recomendado es el siguiente:

```json
{
  "protocol_version": 1,
  "event": "snapshot",
  "request_id": "req-2026-08-19T22:00:00.000Z-001",
  "generated_at": "2026-08-19T22:00:00.000Z",
  "sequence": 18420,
  "source": {
    "plugin_id": "crafterslogin-paper",
    "plugin_version": "2.4.0",
    "server_id": "survival-01",
    "server_name": "Survival principal"
  },
  "server": {
    "id": "survival-01",
    "name": "Survival principal",
    "status": "online",
    "online_players": 42,
    "max_players": 200,
    "latency_ms": 38,
    "last_seen": "2026-08-19T21:59:58.000Z"
  },
  "players": [
    {
      "id": "player-record-123",
      "name": "Steve",
      "uuid": "8667ba71-b85a-4004-af54-457a9734eed7",
      "ip_address": "203.0.113.25",
      "ip_history": ["203.0.113.25", "203.0.113.19"],
      "is_premium": true,
      "is_online": true,
      "is_authenticated": true,
      "login_method": "premium",
      "last_seen": "2026-08-19T21:59:55.000Z",
      "created_date": "2026-07-01T14:20:00.000Z"
    }
  ],
  "pagination": {
    "page": 1,
    "page_size": 500,
    "has_more": false,
    "next_cursor": null
  }
}
```

### 3.1. Campos del sobre de respuesta

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---:|---|
| `protocol_version` | entero | Sí | Versión del contrato. Debe ser `1` para esta primera versión. |
| `event` | texto | Sí | En un snapshot debe ser `snapshot`. |
| `request_id` | texto | Recomendado | Identificador de la solicitud que originó la respuesta. |
| `generated_at` | fecha ISO-8601 UTC | Sí | Momento en que el plugin generó la información. |
| `sequence` | entero | Recomendado | Número monotónico para ordenar snapshots y eventos. |
| `source` | objeto | Sí | Identifica el plugin y el servidor que originan el dato. |
| `server` | objeto | Sí | Estado actual del servidor. |
| `players` | arreglo | Sí | Lista de jugadores conocidos por el plugin. Puede ser vacía. |
| `pagination` | objeto | Recomendado | Necesario si el plugin no puede enviar todos los jugadores de una sola vez. |

## 4. Entidad `Player`: campos exactos

La siguiente estructura es la mínima compatible con las pantallas actuales.

```json
{
  "id": "player-record-123",
  "name": "Steve",
  "uuid": "8667ba71-b85a-4004-af54-457a9734eed7",
  "ip_address": "203.0.113.25",
  "ip_history": [
    "203.0.113.25",
    "203.0.113.19"
  ],
  "is_premium": true,
  "is_online": true,
  "is_authenticated": true,
  "login_method": "premium",
  "last_seen": "2026-08-19T21:59:55.000Z",
  "created_date": "2026-07-01T14:20:00.000Z"
}
```

| Campo | Tipo | Obligatorio | Valores o formato | Uso en la aplicación |
|---|---|---:|---|---|
| `id` | string | Sí | Identificador estable y único | Clave de la fila y ruta `/usuarios/:id`. |
| `name` | string | Sí | Nombre actual del jugador | Nombre visible en dashboard, lista y detalle. |
| `uuid` | string | Sí | UUID de Minecraft, preferiblemente con guiones | Identificación estable y generación/cacheo del avatar. |
| `ip_address` | string o `null` | Recomendado | IPv4, IPv6 o `null` | IP actual en la lista y detalle. |
| `ip_history` | string[] | Recomendado | Array; `[]` si no existe historial | Historial de IPs en el detalle. |
| `is_premium` | boolean | Sí | `true` o `false` | Conteo y gráfico Premium/No-Premium. |
| `is_online` | boolean | Sí | `true` o `false` | Estado Online/Offline. |
| `is_authenticated` | boolean | Sí | `true` o `false` | Conteo de autenticados y pendientes. |
| `login_method` | string | Sí | `premium`, `offline` o `cracked` | Gráfico de métodos de login. |
| `last_seen` | fecha o `null` | Sí | ISO-8601 UTC | Actividad reciente y flujo de conexiones de 24 horas. |
| `created_date` | fecha o `null` | Recomendado | ISO-8601 UTC | Nuevos registros del día, semana y mes. |

### 4.1. Reglas para los campos de jugador

`id` no debe cambiar aunque el jugador cambie de nombre. `uuid` tampoco debe cambiar; si el plugin detecta un cambio de nombre, debe enviar el mismo registro con el nuevo valor de `name`.

Las fechas deben enviarse en UTC usando ISO-8601, por ejemplo `2026-08-19T21:59:55.000Z`. No deben enviarse fechas en formato local como `19/08/2026 17:59`, porque el dispositivo puede estar en otra zona horaria.

Cuando no haya una IP, el plugin debe enviar `null` o una cadena vacía de forma consistente. La recomendación es `null`. Para `ip_history`, la recomendación es enviar siempre un arreglo, aunque esté vacío.

`login_method` debe limitarse a los valores que la aplicación reconoce. Si el plugin tiene otros métodos, debe enviar `offline` como fallback y agregar un campo opcional `login_method_raw` para diagnóstico, sin romper el gráfico.

## 5. Entidad `Server`

Si la instalación puede administrar uno o varios servidores, el plugin debe enviar un objeto de servidor junto con los jugadores.

```json
{
  "id": "survival-01",
  "name": "Survival principal",
  "status": "online",
  "host": "mc.example.net",
  "port": 25565,
  "online_players": 42,
  "max_players": 200,
  "latency_ms": 38,
  "is_active": true,
  "last_seen": "2026-08-19T21:59:58.000Z"
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---:|---|
| `id` | string | Sí | Identificador estable del servidor. |
| `name` | string | Sí | Nombre visible en la aplicación. |
| `status` | string | Sí | Recomendado: `online`, `offline`, `starting`, `stopping`, `unknown`. |
| `host` | string | Recomendado | Host técnico o dominio del servidor. |
| `port` | entero | Recomendado | Puerto de conexión, normalmente `25565` para Minecraft. |
| `online_players` | entero | Recomendado | Cantidad actual de jugadores conectados. |
| `max_players` | entero | Opcional | Capacidad máxima del servidor. |
| `latency_ms` | entero o `null` | Opcional | Latencia medida por el plugin. |
| `is_active` | boolean | Sí | Indica si el servidor es la fuente activa. |
| `last_seen` | fecha o `null` | Sí | Última comunicación válida del plugin. |

El campo `api_token` existe en el esquema histórico de `Server`, pero **no debe enviarse al frontend**. Si el plugin necesita autenticarse con una API externa, esa credencial debe permanecer en el lado del plugin o del backend intermediario.

## 6. Avatares e imágenes

Para identificar un avatar, `uuid` es suficiente. El frontend actual puede construir URLs de Visage usando el UUID, pero eso conserva una dependencia externa. Para que el modo offline sea completo, recomiendo que el plugin envíe una de las dos alternativas siguientes.

### Opción recomendada: URLs cacheables del plugin

```json
{
  "avatar": {
    "face_url": "https://plugin.example.net/assets/avatars/8667ba71b85a4004af54457a9734eed7/face-64.png",
    "head_url": "https://plugin.example.net/assets/avatars/8667ba71b85a4004af54457a9734eed7/head-256.png",
    "full_url": "https://plugin.example.net/assets/avatars/8667ba71b85a4004af54457a9734eed7/full-256.png",
    "hash": "sha256:abc123",
    "updated_at": "2026-08-19T21:40:00.000Z"
  }
}
```

El frontend descarga cada imagen una vez y la guarda localmente. `hash` permite saber si debe volver a descargarla.

### Opción para un bridge local: recurso binario o URI local

Si el plugin se comunica con la aplicación instalada mediante un bridge local, puede enviar una ruta local o un `data:` URI. No conviene enviar Base64 grande dentro de cada snapshot de jugadores, porque aumenta mucho el tamaño de la respuesta.

```json
{
  "avatar": {
    "asset_id": "avatar-8667ba71b85a4004af54457a9734eed7",
    "face_asset": "file:///data/user/0/com.crafterslogin.admin/files/avatars/face-64.png",
    "head_asset": "file:///data/user/0/com.crafterslogin.admin/files/avatars/head-256.png",
    "full_asset": "file:///data/user/0/com.crafterslogin.admin/files/avatars/full-256.png",
    "hash": "sha256:abc123"
  }
}
```

Si no existe un avatar, el frontend debe poder utilizar su `avatar-placeholder.svg` local. Por ello, el plugin no debe bloquear el resto de la información por un fallo de imagen.

## 7. Eventos incrementales en tiempo real

Después del snapshot inicial, el plugin debería enviar eventos pequeños. Cada evento debe incluir `protocol_version`, `event`, `event_id`, `generated_at`, `sequence`, `source` y `data`.

### 7.1. Jugador conectado

```json
{
  "protocol_version": 1,
  "event": "player.online",
  "event_id": "evt-18421",
  "generated_at": "2026-08-19T22:01:00.000Z",
  "sequence": 18421,
  "source": { "server_id": "survival-01" },
  "data": {
    "player": {
      "id": "player-record-123",
      "name": "Steve",
      "uuid": "8667ba71-b85a-4004-af54-457a9734eed7",
      "ip_address": "203.0.113.25",
      "is_premium": true,
      "is_online": true,
      "is_authenticated": true,
      "login_method": "premium",
      "last_seen": "2026-08-19T22:01:00.000Z"
    }
  }
}
```

### 7.2. Jugador desconectado

Debe enviar el registro o, como mínimo, el identificador estable y los campos modificados.

```json
{
  "protocol_version": 1,
  "event": "player.offline",
  "event_id": "evt-18422",
  "generated_at": "2026-08-19T22:18:10.000Z",
  "sequence": 18422,
  "source": { "server_id": "survival-01" },
  "data": {
    "id": "player-record-123",
    "uuid": "8667ba71-b85a-4004-af54-457a9734eed7",
    "is_online": false,
    "is_authenticated": false,
    "last_seen": "2026-08-19T22:18:10.000Z"
  }
}
```

### 7.3. Jugador actualizado

```json
{
  "protocol_version": 1,
  "event": "player.updated",
  "event_id": "evt-18423",
  "generated_at": "2026-08-19T22:20:00.000Z",
  "sequence": 18423,
  "source": { "server_id": "survival-01" },
  "data": {
    "id": "player-record-123",
    "changes": {
      "is_authenticated": true,
      "login_method": "premium",
      "ip_address": "203.0.113.25",
      "last_seen": "2026-08-19T22:20:00.000Z"
    }
  }
}
```

### 7.4. Jugador eliminado o purgado

```json
{
  "protocol_version": 1,
  "event": "player.deleted",
  "event_id": "evt-18424",
  "generated_at": "2026-08-19T22:22:00.000Z",
  "sequence": 18424,
  "source": { "server_id": "survival-01" },
  "data": {
    "id": "player-record-123",
    "uuid": "8667ba71-b85a-4004-af54-457a9734eed7",
    "reason": "account_deleted"
  }
}
```

### 7.5. Cambio de servidor

```json
{
  "protocol_version": 1,
  "event": "server.status",
  "event_id": "evt-18425",
  "generated_at": "2026-08-19T22:23:00.000Z",
  "sequence": 18425,
  "source": { "server_id": "survival-01" },
  "data": {
    "server": {
      "id": "survival-01",
      "status": "online",
      "online_players": 43,
      "max_players": 200,
      "latency_ms": 41,
      "last_seen": "2026-08-19T22:23:00.000Z"
    }
  }
}
```

## 8. Solicitudes que el frontend puede hacer al plugin

La comunicación no debe ser únicamente de plugin hacia frontend. Para mantener la copia local correcta, el frontend debería poder solicitar las siguientes operaciones.

| Solicitud | Parámetros | Respuesta esperada |
|---|---|---|
| `sync.request` | `since_sequence`, `cursor`, `server_id`, `limit` | `snapshot` o lista de eventos desde la secuencia solicitada. |
| `player.get` | `id` o `uuid` | Registro completo de un jugador. |
| `player.list` | `page`, `limit`, `updated_since` | Lista paginada de jugadores. |
| `server.get` | `server_id` | Estado completo de un servidor. |
| `session.revoke` | `player_id` o `uuid` | Confirmación real de que la sesión fue cerrada. |
| `avatar.get` | `uuid`, `variant`, `hash` | URL, asset local o respuesta `not_modified`. |
| `health.check` | ninguno | Estado del plugin, versión, servidor y hora de la última actualización. |

La acción `session.revoke` no debe responder éxito solo porque la solicitud fue recibida. Debe responder `success` únicamente después de que el plugin haya cerrado la sesión o haya confirmado que el estado quedó aplicado.

## 9. Datos derivados: no es necesario enviarlos

El frontend puede calcular estos valores usando `players`:

| Métrica | Cálculo |
|---|---|
| Total registrados | `players.length` |
| Premium | Cantidad de jugadores con `is_premium === true`. |
| No-Premium | Total menos Premium. |
| Usuarios conectados | Cantidad con `is_online === true`. |
| Autenticados | Cantidad con `is_online === true && is_authenticated === true`. |
| Pendientes | Conectados menos autenticados. |
| Nuevos hoy | `created_date` desde el inicio del día local. |
| Nuevos esta semana | `created_date` dentro de los últimos siete días. |
| Nuevos este mes | `created_date` dentro de los últimos treinta días. |
| Porcentaje Premium | `premium / total * 100`. |
| Flujo de conexiones | Agrupación de `last_seen` en bloques horarios de las últimas 24 horas. |
| Métodos de login | Conteo agrupado por `login_method`. |

El plugin puede enviar un bloque `summary` opcional si la lista se pagina o si el número de registros es muy alto:

```json
{
  "summary": {
    "total_players": 5000,
    "premium_players": 3400,
    "online_players": 42,
    "authenticated_online_players": 39,
    "pending_online_players": 3,
    "new_today": 8,
    "new_last_7_days": 57,
    "new_last_30_days": 212,
    "by_login_method": {
      "premium": 3400,
      "offline": 1100,
      "cracked": 500
    }
  }
}
```

Cuando se envíe `summary`, debe indicarse con qué momento se calculó mediante `summary.generated_at`. El frontend no debe mezclar un resumen nuevo con una lista antigua sin mostrar el estado de sincronización.

## 10. Datos de autenticación de la aplicación

El plugin de Minecraft no debería administrar el login de CraftersLogin. La aplicación necesita que su sistema de autenticación entregue, por separado, un estado como este:

```json
{
  "is_authenticated": true,
  "user": {
    "id": "admin-001",
    "email": "admin@example.net",
    "role": "admin"
  },
  "session": {
    "expires_at": "2026-08-20T22:00:00.000Z",
    "offline_allowed_until": "2026-08-19T23:00:00.000Z"
  }
}
```

En el frontend actual, el campo `role` se utiliza para distinguir permisos administrativos en el flujo de autenticación [5]. El valor válido debe ser `admin` o `user`. El token real de sesión debe permanecer en el mecanismo seguro de autenticación; no debe formar parte del payload de jugadores ni ser insertado en el DOM.

## 11. Datos que el plugin no debe enviar al frontend

| Dato | Motivo |
|---|---|
| Contraseña de usuarios | No es necesaria para mostrar la UI y su exposición sería un riesgo grave. |
| `api_token` de la entidad `Server` | Es una credencial de infraestructura; debe quedarse en el plugin o backend. |
| Contraseñas de MySQL/MariaDB/PostgreSQL | Nunca deben guardarse en el snapshot ni en `localStorage`. |
| Tokens de Base44, refresh tokens o cookies | Deben gestionarse mediante el sistema de autenticación. |
| Claves privadas o secretos de firma | No son datos de visualización. |
| Comandos administrativos completos | El frontend debe recibir acciones autorizadas, no un canal de comandos arbitrarios. |
| IP completa si no es necesaria | Puede ser información personal; debe enviarse solo si la administración realmente la necesita. |

Si el plugin necesita informar un error técnico, debe enviar un código y un mensaje seguro, sin incluir stack traces, tokens, consultas SQL ni rutas privadas.

## 12. Errores y confirmaciones

Todos los errores deben seguir una estructura uniforme:

```json
{
  "protocol_version": 1,
  "event": "error",
  "request_id": "req-001",
  "generated_at": "2026-08-19T22:30:00.000Z",
  "error": {
    "code": "PLUGIN_UNAVAILABLE",
    "message": "El plugin no respondió dentro del tiempo permitido.",
    "retryable": true
  }
}
```

Códigos recomendados: `UNAUTHORIZED`, `FORBIDDEN`, `PLAYER_NOT_FOUND`, `SERVER_NOT_FOUND`, `PLUGIN_UNAVAILABLE`, `INVALID_PAYLOAD`, `STALE_SEQUENCE`, `RATE_LIMITED` y `INTERNAL_ERROR`.

## 13. Contrato mínimo viable

Si se desea comenzar con la integración más pequeña posible, el plugin debe enviar al menos lo siguiente:

```json
{
  "protocol_version": 1,
  "event": "snapshot",
  "generated_at": "2026-08-19T22:00:00.000Z",
  "sequence": 1,
  "source": {
    "plugin_id": "crafterslogin",
    "plugin_version": "1.0.0",
    "server_id": "main",
    "server_name": "Servidor principal"
  },
  "server": {
    "id": "main",
    "name": "Servidor principal",
    "status": "online",
    "online_players": 0,
    "last_seen": "2026-08-19T22:00:00.000Z"
  },
  "players": []
}
```

Cada jugador debe contener como mínimo `id`, `name`, `uuid`, `is_premium`, `is_online`, `is_authenticated`, `login_method` y `last_seen`. Para que el dashboard de nuevos registros funcione correctamente, también debe incluir `created_date`. Para que el detalle de seguridad funcione correctamente, debe incluir `ip_address` e `ip_history`.

## 14. Recomendación de integración

La integración recomendada es: el frontend solicita un snapshot, el plugin devuelve la lista inicial, el frontend la guarda localmente y después recibe eventos incrementales. Cada evento debe tener `sequence`; si el frontend detecta un salto, por ejemplo pasa de `18420` a `18425`, debe pedir un `sync.request` para recuperar los eventos faltantes o solicitar un nuevo snapshot.

Para una primera versión, recomiendo implementar solamente `snapshot`, `player.online`, `player.offline`, `player.updated`, `server.status`, `sync.request` y `health.check`. La revocación de sesiones puede incorporarse después de confirmar el mecanismo de autorización. Los avatares deben comenzar con `uuid` y placeholder local; posteriormente se puede añadir un endpoint de recursos cacheables.

## Referencias al código actual

[1]: src/pages/Dashboard.jsx "Campos utilizados por el dashboard"

[2]: src/pages/Users.jsx "Campos utilizados por la lista de usuarios"

[3]: src/pages/PlayerDetail.jsx "Campos utilizados por el detalle del jugador"

[4]: src/pages/Statistics.jsx "Campos utilizados por las estadísticas"

[5]: src/lib/AuthContext.jsx "Estado de autenticación y usuario"

[6]: base44/entities/Player.jsonc "Esquema de la entidad Player"

[7]: base44/entities/Server.jsonc "Esquema de la entidad Server"
