# Registro de Cambios — CraftersGate v1.2

**Plugin:** CraftersGate
**Versión:** 1.2
**Fecha:** Noviembre 2026
**Motor nativo:** `crafters_gate` · protocolo 1 · wire 1
**Compatibilidad:** Paper / Spigot 1.16.5 – 1.21.x · Velocity 3.x · BungeeCord / Waterfall · Linux x86_64 y Windows x86_64
**API para satélites:** `com.craftersgate:gate-api:1.2`

---

## Resumen general

CraftersGate 1.2 es el motor central del ecosistema: un núcleo escrito en Rust que concentra todo el
estado y todas las decisiones, y un puente Java delgado que sólo captura eventos, envía
`GateEnvelope`s y aplica las decisiones que vuelven. Ninguna regla de negocio vive en Java.

Esta entrega añade además la arquitectura **proxy-céntrica**: el plugin arranca nativamente en
Velocity, BungeeCord y Paper/Spigot; cuando actúa como proxy decide una sola vez y reparte efectos
a todos los backends por un bus propio, y cuando no hay satélite local se convierte en el último
salto de los comandos de CraftersStaff.

El plugin es **zero-config**: no crea archivos de configuración en `plugins/CraftersGate/` ni
escribe YAML, y sólo emite logs técnicos en inglés.

---

## 1. Núcleo nativo en Rust

- **Cuatro crates** en un workspace único (`gate-core-rust`):
  - `gate-protocol`: contrato binario y dominios (`wire`, `engine`, `staff`, `staff_mode`,
    `alerts`, `records`). Sin I/O y sin política de plataforma.
  - `gate-store`: persistencia con `sqlx` sobre MySQL/MariaDB y SQLite.
  - `gate-yaml`: fusionador YAML no destructivo.
  - `gate-native`: superficie JNI plana consumida por el plugin.
- **Superficie JNI mínima**: sólo primitivos, `byte[]` y `jstring` cruzan la frontera. No se retiene
  ni se construye ningún objeto Java salvo el valor de retorno, de modo que Java puede
  refactorizarse sin tocar Rust.
- **Exportaciones**: `ping`, `protocolVersion`, `process(byte[])` y `mergeYaml(path, defaults)`.
- **Aislamiento de pánicos**: cada export está envuelto en `catch_unwind`; un fallo del núcleo se
  convierte en un diagnóstico y nunca desenrolla a través de la FFI. El perfil `release` fija
  `panic = "unwind"` (con `abort` el `catch_unwind` sería inútil), `lto`, `codegen-units = 1` y
  `strip = "symbols"`.
- **Estado por dominio**: el motor base no toma candados; el dominio de Staff muta una copia que
  sólo se confirma si el pase termina bien, así que un pánico no puede dejar un freeze a medias.
  El mutex se recupera de un envenenamiento en lugar de propagarlo.
- **Persistencia desacoplada**: el dominio de registros se responde antes de bloquear el estado de
  Staff, porque una consulta a base de datos nunca debe retener el mutex del estado.

---

## 2. Contrato binario y API Java

- **`GateWire`**: framing `'G' | VERSION | tipo | cuerpo`, con límites explícitos de argumentos y
  decodificación estricta. Cualquier payload ilegible se resuelve en **cancelar**, nunca en permitir.
- **`GateEnvelope` / `GateDecision` / `GateEffect` / `GateArg`**: el núcleo devuelve efectos, no los
  ejecuta. Eso mantiene toda mutación del servidor en el hilo principal y dentro del plugin que
  posee el mundo.
- **Flags pre-resueltos**: permisos y modo de juego se traducen a bits en Java
  (`VANISH_VIEW`, `VANISH_TOTAL`, `FREEZE_BYPASS`, `MODE_WHITELIST_BYPASS`, `ALERT_BYPASS`) para que
  el núcleo no consulte Bukkit jamás.
- **`CraftersGateApi`** publicada en el `ServicesManager`, más una segunda publicación de
  **`GateTransport`** cuyo único payload es `byte[]`. Así un satélite que embebe su propia copia de
  `gate-api` sigue pudiendo hablar con el motor a pesar de los class loaders separados de Bukkit.
- **`GateVersions`**: nombre del núcleo y versión de protocolo, comparadas en el handshake contra el
  binario; una discrepancia impide cargar la librería en vez de fallar más tarde.

---

## 3. Actuador de efectos

- **`GateActuator`** con registro de manejadores (`GateEffectRegistry`), despacho por hilo
  (`GateThreads`) y contadores de aplicados / omitidos / fallidos que se imprimen al desactivar.
- **`GateMessages`** resuelve las claves de mensaje contra `gate-messages.yml`, empaquetado en el
  classpath. El núcleo nunca posee texto visible para el usuario.
- **`NoticeEffectHandler`** es el único efecto que Gate aplica por sí mismo; los satélites registran
  los suyos mediante `CraftersGateApi#registerEffect`.
- Si el actuador no está disponible, la decisión se devuelve igualmente: decidir y aplicar son
  responsabilidades separadas.

---

## 4. Arquitectura proxy-céntrica

- **Un solo JAR, tres puntos de entrada**: `plugin.yml` (Bukkit), `bungee.yml` (BungeeCord) y
  `velocity-plugin.json` (Velocity), con la versión filtrada desde Maven.
- **`ProxyGate` / `ProxyTransport`** con implementaciones concretas `VelocityTransport` y
  `BungeeTransport`, y arranque en `CraftersGateVelocity` y `CraftersGateBungee`.
- **Menús servidos desde el proxy**: `GateMenu` y `MenuService` construyen y pagan la vista, y el
  clic viaja al backend que tiene al jugador.
- **Detección automática de modo**: si `CraftersStaff` está instalado en el mismo servidor, Gate se
  queda en Standalone y no abre el bus; si no lo está, asume que es un backend de red. Ningún
  archivo declara el modo.

### 4.1 Bus proxy ↔ backend (`craftersgate:bus`)

- Framing propio en `GateBusFrame` con tipos `EFFECTS`, `EVENT`, `MENU_CLICK`, `MENU_OPEN`,
  `HELLO`, `WHERE_IS` y `AT_SERVER`.
- **`BackendBus`** recibe y aplica efectos; **`BackendObservers`** devuelve hacia arriba la minería y
  el TPS; **`BackendEffects`** contiene los manejadores del lado backend.
- El canal se registra comprobando `PluginMessageListenerRegistration#isValid()`, porque en Paper el
  registro no es un `boolean`.
- **`StaffCommandBridge`** (nuevo en 1.2) escucha `craftersstaff:main`, valida la línea contra una
  lista blanca de los 13 comandos y alias, y la ejecuta en el hilo principal: como jugador si está
  local, como consola si el staff está en otro backend. Los rechazos se registran en `FINE` y se
  agrupan cada 50 para no inundar la consola.

---

## 5. Persistencia (`gate-store`)

- **Un pool, dos motores**: `sqlx::AnyPool` sobre MySQL/MariaDB o un archivo SQLite local, elegido
  por las credenciales que el satélite reenvía desde su `config.yml`.
- **Ajustes por motor**: SQLite usa una sola conexión (los escritores se serializan en el archivo) y
  aplica `journal_mode = WAL`, `busy_timeout = 5000` y `foreign_keys = ON`, que no pueden viajar en
  la URL. MySQL usa hasta diez conexiones, con `acquire_timeout` de 10 s e `idle_timeout` de 600 s.
- **Migración idempotente** en cada arranque, con siembra de contadores.
- **Identificadores seguros entre servidores**: `next_numeric` incrementa y lee dentro de la misma
  transacción, de modo que dos servidores sobre la misma base no pueden entregar el mismo número.
  `raise_numeric` sube el contador cuando se importa una fila con un id mayor.
- **Códigos estables** que el satélite traduce: `records.not-found`, `records.store-config`,
  `records.store-offline`.
- Si no hay pool configurado, la operación se deniega con `records.store-offline`; nunca se descarta
  una escritura en silencio.
- El runtime de Tokio se crea una vez y nunca se destruye: un hilo de la JVM puede estar dentro de
  `block_on` mientras el plugin se desactiva, y desmontar el reactor a mitad de consulta abortaría el
  servidor.

---

## 6. Zero-Config

- **Se elimina `messages.yml`** de CraftersGate; los textos internos viven en `gate-messages.yml`
  dentro del JAR y no se copian al disco.
- **No se escribe ningún YAML** en `plugins/CraftersGate/`. El único contenido generado es la
  librería nativa extraída.
- **Logs técnicos en inglés** y en una sola línea por evento relevante, incluido el bloque de
  handshake con versión, plataforma, protocolo y versión de bus.

---

## 7. Fusionador YAML no destructivo (`gate-yaml`)

- Inserta en el archivo del operador sólo las claves que faltan, **con su bloque de comentarios `#`
  y todo su subárbol**, dejando intactos los valores existentes.
- **Nunca reescribe** un archivo que ya tiene todas las claves, por lo que funciona en montajes de
  sólo lectura.
- **Respaldo `.bak`** antes de reemplazar y **escritura atómica** vía `.yml.gate-tmp` + rename.
- Conserva el fin de línea dominante (CRLF o LF) y es un punto fijo: fusionar dos veces no añade
  nada la segunda vez.
- El análisis es por líneas e indentación a propósito: un round-trip de YAML real descartaría los
  comentarios y reordenaría el documento, que es exactamente el daño que este módulo evita.

---

## 8. Robustez y ciclo de vida

- **Carga en `onLoad()`**, antes de que los satélites con `depend: [CraftersGate]` ejecuten su
  `onEnable`, de modo que encuentren el núcleo listo.
- **Extracción a `plugins/CraftersGate/natives/<plataforma>/`** con `NativeLoader` y verificación del
  handshake justo después del mapeo.
- **Degradación, no caída**: si la plataforma no está soportada, el binario falta o el protocolo no
  coincide, Gate queda offline con un mensaje explícito y el servidor sigue arrancando.
- **Fallback de codificación**: si una decisión no puede serializarse, se emite un `cancel` con
  `gate.error.core_failure`; una respuesta vacía también se interpreta como cancelación.
- **Lectura tolerante de mensajes**: `GateMessages` contempla `InvalidConfigurationException`, que
  `YamlConfiguration#load(Reader)` declara, y cae a los valores por defecto en lugar de abortar el
  arranque.

---

## 9. Build, artefactos e integración continua

- **Maven multi-módulo** (`gate-api`, `gate-plugin`) con compilación del núcleo Rust enlazada al
  ciclo de vida del plugin.
- **Dependencias de plataforma `provided`** y sin empaquetar: `paper-api 1.20.4`,
  `velocity-api 3.1.0`, `bungeecord-api 1.21-R0.3` y `slf4j-api 1.7.30`.
- **Artefactos**: `CraftersGate-v1.2.jar`, `libcrafters_gate.so` (Linux x86_64) y
  `crafters_gate.dll` (Windows x86_64). El workflow de GitHub Actions publica un JAR con ambos
  binarios inyectados en `natives/<plataforma>/`.
- **CircleCI**: jobs por plugin, instalación previa de `gate-api` en el repositorio local, compilación
  del núcleo, tests y publicación de los tres artefactos. Windows se compila por
  *cross-compilation* con `x86_64-pc-windows-gnu` y `gcc-mingw-w64-x86-64`, sin necesidad de un plan
  Windows.
- **GitHub Actions**: matriz Linux/Windows con `cargo fmt --check`, `cargo clippy -D warnings`,
  tests, build `release` y un job de empaquetado que verifica el contenido del JAR.

---

## 10. Pruebas

- **Rust**: 149 tests en el workspace (protocolo, motor, staff, staff mode, alertas, registros,
  almacén, fusionador YAML, superficie JNI). `cargo clippy --workspace --all-targets` sin warnings.
- **Java**: 21 tests (`GateEngineTest`, `GateActuatorTest`, `NativeBridgeTest`, `NativeLoaderTest`).

---

## 11. Requisitos e instalación

- **Java 17 o superior** y arquitectura **x86_64**.
- **Paper / Spigot 1.16.5 – 1.21.x** en backends; **Velocity 3.x** o **BungeeCord / Waterfall** en
  proxies.
- Instalar el mismo JAR en el proxy y en **todos** los backends cuando se use el modo proxy-céntrico.
  En Standalone basta un servidor.
- Compilar en Windows requiere toolchain Rust GNU y MinGW en `PATH`; el JAR distribuido ya trae el
  binario, así que el operador no necesita nada de eso.

---

## 12. Limitaciones conocidas

- **`mergeYaml` sólo es invocable desde `NativeGate`**: para que un satélite lo use falta una fachada
  pública en `gate-api` (`com.craftersgate.api.native.GateYaml`) y su símbolo JNI correspondiente.
  Hoy la función existe y está probada, pero no se exporta como contrato de API.
- **Un binario por plataforma**: ejecutar en una plataforma distinta a la compilada exige el JAR del
  pipeline (que trae ambos) o recompilar el núcleo.
- **El bus no transporta texto renderizado**: sólo efectos, observaciones y clics de menú; los
  mensajes viajan como clave y se resuelven en el satélite con su propio archivo de idioma.
