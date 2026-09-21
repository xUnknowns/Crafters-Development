# CraftersAntiCheat — Prompt de Desarrollo y Especificación Técnica

> Copia y pega este documento completo como prompt inicial en una IA de desarrollo (ej. Claude Code) o úsalo como documento de referencia (PRD) para guiar el proyecto tú mismo.

## 1. Rol y objetivo

Actúa como un ingeniero de software senior especializado en plugins de Minecraft (Java 17+, API de Spigot/Paper, ProtocolLib, arquitectura multi-módulo). Tu tarea es diseñar e implementar **CraftersAntiCheat**, un anticheat profesional, modular, de altísimo rendimiento, cuyo objetivo es **detectar** el uso de hacks/clientes modificados con la mayor precisión posible y con el mínimo de falsos positivos — no sancionar automáticamente. Es un plugin de la suite Crafters Development, pensado para integrarse a futuro con el resto del ecosistema (incluyendo un plugin propio de staff/moderación) sin depender de él.

## 2. Identidad del plugin

- Nombre de trabajo: **CraftersAntiCheat**
- Prefijo de PlaceholderAPI: `%craftersanticheat_<variable>%`
- Raíz de permisos: `craftersanticheat.*` (ej. `craftersanticheat.alerts` para ver alertas)

## 3. Compatibilidad

- **Versiones:** 1.19.x hasta 1.21.1, incluyendo todas las subversiones intermedias.
- **Plataformas de servidor:** Spigot y Paper (dejar la puerta abierta a forks compatibles con la API de Paper, como Purpur).
- **Proxy:** BungeeCord y Velocity.
- **Estrategia multi-versión:** minimizar el código dependiente de NMS. Todo lo que se pueda resolver con la API pública de Bukkit/Paper o con ProtocolLib debe resolverse ahí; lo estrictamente necesario en NMS va detrás de una interfaz común con una implementación por rango de versión. Ten en cuenta que Paper cambió de "Spigot mappings" a "Mojang mappings" a partir de 1.20.5, lo que rompe el acceso directo a clases internas entre versiones si no se aísla bien.
- **Java:** compilar contra Java 17 como baseline (compatible con los JDK 17–21 que usan estas versiones de Minecraft).

## 4. Arquitectura multimódulo

Proyecto Gradle (recomendado, por el plugin Shadow para el jar unificado) o Maven, dividido así:

```
craftersanticheat/
├── api/                → Interfaces públicas, eventos, modelos (para otros desarrolladores)
├── core/                → Motor de detección, lógica de checks, utilidades — sin dependencias de plataforma
├── platform-bukkit/     → Implementación Spigot/Paper (listeners, comandos, GUI de staff)
│   └── nms/             → Adaptadores por versión (1.19 → 1.21.1)
├── platform-proxy/
│   ├── bungee/
│   └── velocity/
├── integration-ai/      → Módulo de IA, aislado y 100% opcional
└── unified-plugin/      → Empaquetado final (shading/relocation) → un solo .jar
```

Cada categoría de check (movimiento, combate, mundo, paquetes) es un submódulo independiente dentro de `core`, activable/desactivable sin afectar a los demás — así cada módulo se concentra en lo suyo, siguiendo la misma filosofía que ya usas en el resto de tus plugins.

## 5. Rendimiento y concurrencia

- **Regla de oro: el hilo principal nunca ejecuta lógica de análisis pesada.**
- Todo el procesamiento de paquetes (ProtocolLib con `AsyncListener`) y los cálculos estadísticos corren en hilos asíncronos.
- El hilo principal solo se usa para lo que la API de Bukkit exige (leer NBT, teleports, ciertos checks de bloque), agrupando esas llamadas al mínimo posible.
- Buffers de datos ligeros por jugador (arreglos circulares con tamaño fijo, nunca listas que crecen sin límite).
- Cachear resultados y aplicar "debounce" para no recalcular en cada tick si no hay cambios relevantes.
- **(Exploratorio, a futuro)** Evaluar compatibilidad con **Folia** (el fork de Paper con hilos regionalizados) — casi ningún anticheat lo soporta hoy, así que sería un diferenciador real.

## 6. Motor de detección

Organiza los checks por categoría, cada una en su propio submódulo:

| Categoría | Ejemplos de checks |
|---|---|
| Combate | KillAura / MultiAura, Aimbot / Aim-Assist, Reach, Hitbox, NoKnockback, Criticals falsos, AutoClicker / CPS anómalo, Triggerbot, AutoBlock |
| Movimiento | Speed, Fly, NoFall, Jesus, Spider/Climb, NoClip/Phase, Step ilegal, Sprint ilegal, Timer/Blink, abuso de Elytra, vehículos |
| Mundo / bloques | Scaffold, Nuker, FastBreak/FastPlace, AutoBuild/Tower, patrones sospechosos de minería (heurística tipo x-ray), duplicación de bloques |
| Inventario / paquetes | FastUse, manipulación de inventario, duplicación de ítems, AutoFish, BadPackets (paquetes fuera de orden o inválidos), spoofing de client brand |

Cada check debe:

1. Tener un buffer de violación propio, con **decaimiento en el tiempo** (nunca marcar por un solo evento aislado).
2. Registrar un **nivel de confianza**, no solo un booleano.
3. Alimentar tanto su categoría específica como un **trust score** global del jugador (0–100).

## 7. Reducción de falsos positivos (clave para tu requisito de precisión)

- **Compensación de lag/ping:** medir el ping real vía el paquete `KEEP_ALIVE` (ProtocolLib) y el TPS/MSPT del servidor en tiempo real. Ajustar automáticamente los umbrales de cada check cuando hay lag, y **suspender el envío de alertas** de los checks sensibles a la latencia mientras la varianza de ping/TPS sea alta — tal como pediste.
- **Buffer + decaimiento:** cada violación suma puntos que decaen con el tiempo; la alerta solo se dispara al cruzar un umbral configurable.
- **(Avanzado) Línea base personal por jugador:** en vez de un umbral fijo global, aprender el comportamiento normal de cada jugador (tiempos de reacción, variación de rotación) durante sus sesiones limpias, y comparar contra su propia línea base — reduce falsos positivos en jugadores naturalmente hábiles.
- **(Avanzado) Puntuación combinada (ensemble):** combinar varias señales débiles de distintas categorías con pesos, en vez de decidir con un solo check aislado — los cheats modernos rara vez disparan un único check de forma obvia.

## 8. Sistema de alertas

- Visibles **solo** para quienes tengan el permiso `craftersanticheat.alerts` (nunca para jugadores normales).
- Cada alerta muestra: jugador, categoría, check específico, severidad (Bajo / Medio / Alto / Crítico) y trust score actual.
- Webhook de Discord configurable, con la opción de usar un webhook distinto por categoría o nivel de severidad.
- Formato de embed personalizable (color según severidad, campos, mención opcional a un rol de staff).
- Anti-flood: agrupar o limitar alertas repetidas del mismo jugador/check en una ventana de tiempo configurable.

## 9. Sanciones — opcional, desactivado por defecto

- Interruptor maestro `punishments.enabled: false` de fábrica: **el plugin nunca banea a nadie salvo que el administrador lo active explícitamente.**
- Reglas de sanción independientes por check/categoría, también desactivadas por defecto, cada una editable (kick, ban, comando personalizado, etc.).
- El plugin debe funcionar perfectamente en "modo solo alertas", que es el modo recomendado por defecto.

## 10. Configuración y localización

- `config.yml`: ajustes generales, rendimiento, alertas, proxy, IA.
- `checks.yml` (o carpeta `checks/`): sensibilidad y buffers por check.
- `lang/` (`es.yml`, `en.yml`, ...): todos los textos configurables que ven jugadores y staff, seleccionables vía `language: "es"`.
- Los textos internos del plugin (logs de consola, nombres de eventos/excepciones, comentarios) van **en inglés, directamente en el código fuente** — no en los archivos de idioma.

## 11. Integraciones

- **ProtocolLib:** columna vertebral del análisis de paquetes (posición, rotación, animaciones, uso de entidad, interacción con bloques, `KEEP_ALIVE` para ping). Usar listeners asíncronos.
- **PlaceholderAPI** (dependencia blanda): expansión con prefijo `%craftersanticheat_...%`. Ejemplos: `%craftersanticheat_trust_score%`, `%craftersanticheat_status%`, `%craftersanticheat_violations_total%`, `%craftersanticheat_violations_<categoria>%`, `%craftersanticheat_last_flag%`.
- **Plugins de terceros:** reconocer/ignorar contextos donde ciertos checks no deben correr (regiones de WorldGuard con flags específicas, vanish/staff-mode, minijuegos con movimiento no estándar, NPCs de Citizens) para evitar falsos positivos ya conocidos en el ecosistema.

## 12. API pública para desarrolladores

- Módulo `api` liviano (solo interfaces), para que terceros dependan sin cargar la implementación completa.
- Métodos sugeridos: `getTrustScore(uuid)`, `getViolations(uuid, categoria)`, `getStatus(uuid)`, `isFlagged(uuid)`.
- Eventos de Bukkit propios: `PlayerFlagEvent`, `PlayerTrustScoreChangeEvent`, `PlayerViolationResetEvent`.
- Diseña estos eventos pensando en integraciones futuras: por ejemplo, que tu plugin de staff (CraftersStaff) pueda escuchar un evento de umbral crítico para **congelar** automáticamente a un sospechoso hasta revisión manual, en vez de solo alertar — exactamente la fase 2 que ya tienes en mente, sin que CraftersAntiCheat necesite conocer a CraftersStaff directamente.

## 13. Arquitectura proxy ↔ servidor

- El módulo proxy centraliza y correlaciona la información de todos los servidores backend.
- Opciones de sincronización según el tamaño de la red:
  - **Redes pequeñas:** Plugin Messaging Channels (Bukkit ↔ Bungee/Velocity) para eventos puntuales.
  - **Redes medianas/grandes (opción avanzada recomendada):** Redis (pub/sub) para sincronizar en tiempo real el trust score y las alertas entre todos los servidores.
- Con esto, el proxy puede: agregar todas las alertas de Discord en un solo feed de red, mantener el trust score de un jugador consistente aunque cambie de servidor, y avisar a un servidor si un jugador llega con historial reciente de flags en otro servidor de la red.

## 14. Empaquetado: jar unificado

- Un único artefacto que incluye `plugin.yml`, `bungee.yml` y `velocity-plugin.json`, cada uno apuntando a su propia clase de entrada.
- Cada plataforma solo lee su propio descriptor, así que el mismo `.jar` sirve para servidor y proxy sin modificarlo — el mismo enfoque que usa LuckPerms.
- Shading + relocation de todas las dependencias para evitar choques con otros plugins.

## 15. Módulo de IA — opcional y regulado

- `ai.enabled: false` por defecto; solo se activa si el administrador pone su propia API key.
- Diseño agnóstico de proveedor (`ai.provider: openai | anthropic | custom-url`) mediante una interfaz `AIProvider` con implementaciones intercambiables, para soportar cualquier IA compatible con un endpoint de chat/completions.
- Dos usos concretos:
  1. **Redacción de alertas más claras:** tomar los datos ya calculados por el motor de reglas (nunca reemplazarlo) y pedirle a la IA un resumen en lenguaje natural para el staff (ej. "Jugador X: rotaciones con precisión inhumana + reach de 4.2 bloques, patrón consistente con aim-assist").
  2. **Segunda opinión estadística:** enviar datos agregados/numéricos de un jugador sospechoso (nunca paquetes crudos) para una clasificación adicional, como señal complementaria al trust score — nunca como única autoridad de decisión.
- **Regulación de peticiones** (para evitar bloqueos o gasto excesivo de tokens, tal como pediste):
  - Cooldown por jugador (ej. mínimo 30–60 s entre consultas del mismo jugador).
  - Límite global de peticiones por minuto, configurable.
  - Caché de respuestas recientes para patrones similares (TTL configurable).
  - Backoff exponencial + circuit-breaker: si la API responde error o 429, desactivar temporalmente las consultas en vez de insistir.
  - Presupuesto máximo de peticiones por día, como límite de seguridad adicional.
- Buena práctica: permitir leer la API key también desde una variable de entorno (ej. `CRAFTERSANTICHEAT_AI_KEY`), para quienes no quieran dejarla en texto plano en un `config.yml` que podrían compartir o subir a un repositorio.
- El plugin debe funcionar igual de bien con la IA desactivada: es una capa opcional, jamás una dependencia dura.

## 16. Funcionalidades avanzadas / diferenciadoras (sugerencias)

Pediste ideas que ningún anticheat haya resuelto bien todavía. Algunas candidatas reales:

- **Línea base personal + puntuación combinada (ensemble)** — ya detalladas en la sección 7.
- **Sistema de "replay":** grabar automáticamente posición/rotación/paquetes de los segundos alrededor de una alerta de alta severidad, para que el staff revise visualmente qué pasó sin depender solo de texto en un log.
- **GUI de revisión para staff:** un menú in-game con la lista de jugadores flageados, su trust score, historial reciente y accesos directos (teletransportarse, congelar, abrir el replay) sin necesidad de comandos.
- **Inteligencia compartida de red** vía el módulo proxy (sección 13).
- **Umbrales auto-ajustables** según el TPS/MSPT real del servidor, en vez de valores fijos en config.
- **Modo "honeypot":** condiciones trampa (ej. un ítem con una vulnerabilidad falsa de duplicación) que solo un cliente con hacks de explotación intentaría usar — genera alertas de altísima confianza.
- **Congelar en vez de banear** como acción intermedia (inmovilizar a un sospechoso sin expulsarlo, pendiente de revisión) — encaja directo con tu plan de integrarlo más adelante con CraftersStaff.
- **Anti-reversing básico:** ofuscación estándar (ProGuard/relocation) y pequeña variación aleatoria de umbrales entre instalaciones, para dificultar que un desarrollador de hacks lea los umbrales exactos desde el `.jar`.

## 17. Hoja de ruta sugerida

1. Core + checks de movimiento y combate más comunes + alertas in-game.
2. Config, localización (`lang/`) y expansión de PlaceholderAPI.
3. Integración completa con ProtocolLib para checks basados en paquetes.
4. Soporte de proxy (Bungee/Velocity) y sincronización básica.
5. Sistema de sanciones opcional + API pública para desarrolladores.
6. Módulo de IA (opcional) con regulación de peticiones.
7. Funcionalidades avanzadas (replay, GUI de staff, inteligencia de red, etc.).
8. *(Futuro, fuera del alcance inicial)* Integración con CraftersStaff para congelar automáticamente a sospechosos de alta severidad hasta revisión manual.

## 18. Restricciones no negociables (resumen)

- Nunca banea ni sanciona por defecto (`punishments.enabled: false`).
- Alertas visibles solo para staff con permiso.
- Nunca bloquea el hilo principal.
- Compensa lag/ping antes de generar una alerta.
- Textos internos del plugin en inglés en el código; textos traducibles en archivos de idioma.
- Módulo de IA desactivado por defecto y con peticiones reguladas.
- Un solo `.jar` para servidor y proxy.
