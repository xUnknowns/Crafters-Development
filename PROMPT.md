continua por cierto

Actúa como un Arquitecto de Software Senior especializado en el ecosistema Crafters Development (Rust + JNI en CraftersGate y Java 17+ en CraftersLogin, CraftersStaff y CraftersBan).
Ejecuta las siguientes mejoras estructurales, limpieza de dependencias heredadas, matriz estricta de permisos y actualización de versiones en todo el repositorio:

1. Flujo de Pre-Autenticación por Usuario (CraftersGate + CraftersLogin)

Ajusta el ciclo de conexión en Standalone (Paper/Purpur 1.16+) y Proxy (Velocity / BungeeCord / Waterfall) para que siga estrictamente esta lógica basada en el estado guardado por jugador en la base de datos de Rust:
1. Consulta Primero a la Base de Datos (en AsyncPlayerPreLoginEvent / PreLoginEvent):
	• Al recibir el intento de conexión en la pantalla de carga, CraftersLogin consulta primero en el store de Rust (crafterslogin_accounts / premium_users) si ese usuario específico tiene marcado is_premium = true (activado previamente por el jugador mediante /premium).
2. Si NO está marcado como Premium (is_premium = false):
	• No realizar ninguna petición HTTP externa a Mojang (entrada en 0 ms).
	• Dejar pasar al jugador inmediatamente al mundo bajo control de CraftersGate en estado PENDING_AUTH (frenado en red/movimiento/chat/inventario) y solicitarle /login (si ya existe su registro en Rust) o /register (si es un jugador nuevo).
3. Si SÍ está marcado como Premium (is_premium = true):
	• Retener al jugador en la pantalla de carga mientras se valida su sesión oficial con Mojang.
	• Activar la verificación criptográfica / online-mode únicamente para la conexión individual de ese jugador (en Velocity mediante PreLoginComponentResult.forceOnlineMode(), y en Standalone/Bungee mediante el cifrado por sesión individual gestionado por CraftersGate), sin alterar jamás el online-mode global del servidor ni afectar a los demás jugadores.
	• Si supera la validación de Mojang, entra directamente como AUTHENTICATED sin pedir /login. Si intenta entrar con un cliente no oficial usando un nombre marcado como Premium, es desconectado en la propia pantalla de carga.
4. Activación de /premium:
	• Al ejecutar /premium (requiriendo estar autenticado previamente), verifica mediante HttpClient nativo de Java 17 que el nombre exista en la API oficial de Mojang, guarda is_premium = true para ese usuario en la base de datos de Rust y le pide reconectarse para activar el acceso directo.

2. Matriz Estricta de Permisos (plugin.yml y Validación en Código)

Asegúrate de que todos los comandos respeten exactamente esta división de seguridad tanto en plugin.yml (default: op) como mediante validación explícita (sender.hasPermission(...) || sender.isOp()) dentro de cada clase CommandExecutor:
• Comandos de Usuario (Acceso libre para cualquier jugador, SIN permiso requerido):
	• /register, /login, /changepassword, /2fa y /premium (para activar modo Premium en su propia cuenta) no deben exigir ningún nodo de permiso (permission omitido o default: true), permitiendo que cualquier jugador nuevo entre y gestione su cuenta sin necesidad de configurar LuckPerms primero.
• Comandos de Administrador y Staff (Requieren su permiso específico o ser OP):
	• Todos los comandos administrativos deben tener default: op en plugin.yml y validar su nodo específico en Java:
		• /serverid (o /cl serverid) → crafterslogin.admin.serverid
		• /cl forcelogin <jugador> → crafterslogin.admin.forcelogin
		• /cl unregister <jugador> → crafterslogin.admin.unregister
		• /cl reload → crafterslogin.admin.reload
		• Comando para pasar una cuenta de Premium a No Premium (ej. /cracked <jugador> o /cl setcracked <jugador> / /cl premium <jugador> off) → Obligatorio exigir crafterslogin.admin.cracked (o ser OP), nunca accesible por usuarios normales para evitar que un jugador degrade cuentas o evada la protección Premium.

3. Desconexión Total de CraftersFastAuth, FastLogin y ProtocolLib

Dado que CraftersGate ya controla la capa de red/paquetes del cliente y CraftersLogin gestiona la lógica y validación con Mojang:
• Elimina cualquier vínculo con CraftersFastAuth: Quita imports, clases puente, listeners, opciones en config.yml, permisos o referencias en CraftersLogin y CraftersGate