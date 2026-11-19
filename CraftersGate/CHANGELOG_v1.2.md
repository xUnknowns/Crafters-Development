# ✨
# CRAFTERSGATE v1.2
 * el motor central del ecosistema: un núcleo Rust decide y un puente Java sólo ejecuta
 * el mismo JAR arranca en Paper, Velocity y BungeeCord
 * zero-config: no crea archivos de configuración ni escribe YAML

* **Núcleo en Rust** 🦀
 * cuatro crates en un workspace: `gate-protocol`, `gate-store`, `gate-yaml` y `gate-native`
 * superficie JNI mínima: sólo primitivos, `byte[]` y `jstring` cruzan la frontera
 * cada export envuelto en `catch_unwind`; perfil `release` con `panic = "unwind"`, LTO y símbolos fuera
 * estado por dominio: Staff muta una copia que sólo se confirma si el pase termina bien
 * los registros se responden antes de tomar el mutex del estado, para no bloquear una consulta

* **Contrato binario** 🔗
 * `GateWire`: framing `'G' | versión | tipo | cuerpo`, con límites y decodificación estricta
 * un payload ilegible se resuelve en cancelar, nunca en permitir
 * el núcleo devuelve efectos, no los ejecuta: toda mutación queda en el hilo principal
 * flags pre-resueltos: `VANISH_VIEW`, `VANISH_TOTAL`, `FREEZE_BYPASS`, `MODE_WHITELIST_BYPASS` y `ALERT_BYPASS`
 * `GateVersions` compara el protocolo en el handshake y se niega a cargar si no coincide

* **API para satélites** 🔌
 * `CraftersGateApi` y `GateTransport` publicados en el `ServicesManager`
 * `GateTransport` sólo lleva `byte[]`, así un satélite con su propia copia de la API sigue hablando con el motor
 * `GateRuntime` es la única puerta: `process` decide, `dispatch` decide y aplica, `exchange` cruza la frontera sin lanzar ni devolver `null`
 * envelope vacío o mal formado se responde igualmente con cancel, sin llegar al núcleo

* **Actuador de efectos** 🎬
 * `GateActuator` con registro, despacho por hilo y contadores de aplicados, omitidos y fallidos
 * `GateMessages` resuelve `gate-messages.yml` empaquetado: el núcleo nunca posee texto visible
 * `NoticeEffectHandler` es el único efecto propio; los satélites registran los suyos
 * si el actuador no está disponible, la decisión se devuelve igual: decidir y aplicar van separados

* **Proxy-céntrico** 🌐
 * un JAR, tres entradas: `plugin.yml`, `bungee.yml` y `velocity-plugin.json`
 * `ProxyGate` / `ProxyTransport` con `VelocityTransport` y `BungeeTransport`
 * menús servidos desde el proxy; el clic viaja al backend que tiene al jugador
 * detección automática de modo: con CraftersStaff al lado se queda en Standalone y no abre el bus
 * bus `craftersgate:bus` con `EFFECTS`, `EVENT`, `MENU_CLICK`, `MENU_OPEN`, `HELLO`, `WHERE_IS` y `AT_SERVER`
 * `BackendBus` aplica efectos y `BackendObservers` devuelve minería y TPS
 * `StaffCommandBridge` ejecuta los comandos de CraftersStaff como último salto, con lista blanca y rechazos agrupados

* **Aviso de actualización** 🔄
 * **nuevo**: CraftersStaff publica un marco `UPDATE_NOTICE` en `craftersstaff:main` y el puente de Gate lo repite a los operadores de cada backend, que es el único componente presente en todos
 * el marco lleva cinco textos: servidor de origen, permiso, versión instalada, versión nueva y URL de descarga
 * **nuevo**: el origen se salta por identidad `nombre#puerto`, porque dos backends comparten `getName()` y sin el puerto el aviso se repetiría en la misma máquina
 * sólo lo recibe quien es OP o tiene el permiso que trae el marco; nunca toda la sala
 * el envío ocurre en el hilo principal y con los textos de `gate-messages.yml` (`update.available` y `update.download`): Gate no habla por CraftersStaff
 * un marco mal formado se descarta con contador y línea de debug, sin llegar al chat

* **Persistencia** 🗄️
 * un pool `sqlx` sobre MySQL/MariaDB o un SQLite local, según lo que reenvíe el satélite
 * SQLite con `journal_mode = WAL`, `busy_timeout = 5000` y `foreign_keys = ON`; MySQL hasta diez conexiones
 * migración idempotente en cada arranque, con siembra de contadores
 * `next_numeric` y `raise_numeric` dentro de la misma transacción: dos servidores no reparten el mismo id
 * códigos estables `records.not-found`, `records.store-config` y `records.store-offline`
 * sin pool configurado la operación se deniega con aviso; nunca se descarta una escritura en silencio
 * el runtime de Tokio se crea una vez y no se destruye

* **Consola** 🖥️
 * **nuevo** bloque de arranque `StartupLog`: marco ASCII de 68 columnas, etiquetas alineadas y línea `Ready` con los segundos que tardó
 * el mismo bloque en Bukkit (con color) y en los proxies (sin códigos, porque su logger no los interpreta)
 * **nuevo** `GateConsole` unifica lo que se imprime después del arranque: prefijo fijo `[CraftersGate]`, marcas `[!]`, `[x]` y `[debug]`, y una frase por evento
 * ASCII a propósito: los paneles que decodifican el log en latin-1 ya no muestran caracteres rotos

* **Zero-Config** 🧼
 * no se escribe ningún YAML en `plugins/CraftersGate/`
 * `gate-messages.yml` vive dentro del JAR y no se copia al disco
 * el único contenido generado es la librería nativa extraída
 * logs técnicos en inglés, en una sola línea por evento relevante

* **Fusionador YAML** 📄
 * añade sólo las claves que faltan, con su bloque de comentarios y todo su subárbol
 * nunca reescribe un archivo que ya está completo, así que funciona en montajes de sólo lectura
 * respaldo `.bak` y escritura atómica con `.yml.gate-tmp` + rename
 * conserva el fin de línea dominante y es un punto fijo: fusionar dos veces no añade nada

* **Robustez** 🛡️
 * carga en `onLoad()`, antes de que los satélites con `depend` ejecuten su `onEnable`
 * extracción a `plugins/CraftersGate/natives/<plataforma>/` con handshake inmediato
 * degradación, no caída: plataforma no soportada, binario ausente o protocolo distinto dejan Gate offline con un mensaje explícito
 * fallback de codificación: cualquier duda termina en cancel

* **Build y CI** 🏗️
 * Maven multi-módulo (`gate-api`, `gate-plugin`) con la compilación del núcleo Rust enlazada al ciclo de vida
 * dependencias de plataforma `provided`: `paper-api 1.20.4`, `velocity-api 3.1.0`, `bungeecord-api 1.21-R0.3` y `slf4j-api 1.7.30`
 * artefactos: `CraftersGate-v1.2.jar`, `libcrafters_gate.so` y `crafters_gate.dll`
 * **nuevo**: `plugin.yml`, `bungee.yml` y `velocity-plugin.json` declaran a Crafters Development como autor
 * CircleCI con cross-compilation a Windows (`x86_64-pc-windows-gnu`) y GitHub Actions con `fmt`, `clippy -D warnings`, tests y empaquetado

* **Pruebas** 🧪
 * 149 tests Rust en el workspace, con `cargo clippy --all-targets` sin warnings
 * 21 tests Java: `GateEngineTest`, `GateActuatorTest`, `NativeBridgeTest` y `NativeLoaderTest`

* **Requisitos e instalación** 📦
 * Java 17 o superior y arquitectura x86_64
 * Paper/Spigot 1.16.5 – 1.21.x en backends; Velocity 3.x o BungeeCord/Waterfall en proxies
 * el mismo JAR en el proxy y en **todos** los backends cuando se use el modo proxy-céntrico; en Standalone basta un servidor
 * compilar en Windows exige toolchain GNU y MinGW en `PATH`; el JAR distribuido ya trae ambos binarios

* **Limitaciones conocidas** ⚠️
 * `mergeYaml` sólo es invocable desde `NativeGate`: falta la fachada pública en `gate-api`
 * un binario por plataforma; ejecutar en otra exige el JAR del pipeline o recompilar el núcleo
 * el bus no transporta texto renderizado: los mensajes viajan como clave y se resuelven en el satélite

-# CraftersGate 1.2 · Crafters Development · Noviembre 2026
