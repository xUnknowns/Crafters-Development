Resultado de comando help
[16:25:46 INFO]:            C&xr&xa&xf&xt&xe&xr&xs&xB&xa&xn&x &xv&x2&x.9           
[16:25:46 INFO]: Advanced and elegant punishment system.
[16:25:46 INFO]: 
» Punishment Commands:
[16:25:46 INFO]:   • /ban <player> [time] [reason] — Ban a player
[16:25:46 INFO]:   • /ipban <ip> [time] [reason] — Ban an IP address
[16:25:46 INFO]:   • /mute <player> [time] [reason] — Mute a player
[16:25:46 INFO]:   • /ipmute <ip> [time] [reason] — Mute an IP address
[16:25:46 INFO]:   • /kick <player> [reason] — Kick a player
[16:25:46 INFO]:   • /warn <player> [time] [reason] — Warn a player
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» Unpunishment Commands:
[16:25:46 INFO]:   • /unban <player|ip> — Pardon a player or IP
[16:25:46 INFO]:   • /unmute <player|ip> — Unmute a player or IP
[16:25:46 INFO]:   • /unwarn <player> [id] — Remove a warning
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» Info Commands:
[16:25:46 INFO]:   • /checkban <player|ip> — View ban status
[16:25:46 INFO]:   • /checkmute <player|ip> — View mute status
[16:25:46 INFO]:   • /checkwarn <player> — View warnings
[16:25:46 INFO]:   • /history <player> — View punishment history
[16:25:46 INFO]:   • /alts <player|ip> — Find alternative accounts
[16:25:46 INFO]:   • /geoip <player|ip> — IP geolocation info
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» List Commands:
[16:25:46 INFO]:   • /banlist — View active bans
[16:25:46 INFO]:   • /mutelist — View active mutes
[16:25:46 INFO]:   • /warnlist — View active warnings
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» Admin Commands:
[16:25:46 INFO]:   • /craftersban help — Show plugin help
[16:25:46 INFO]:   • /lockdown <on|off> — Toggle lockdown mode
[16:25:46 INFO]:   • /craftersban reload — Reload configuration
[16:25:46 INFO]:   • /craftersban import <plugin> — Import punishments
[16:25:46 INFO]:   • /craftersban reset-database CONFIRM — Reset DB (console)
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» Time Formats:
[16:25:46 INFO]:   • Examples: 1d, 2w, 3mo, 4y, perm, permanent
[16:25:46 INFO]:   • Units: s(sec), m(min), h(hr), d(day), w(week), mo(month), y(year)
[16:25:46 INFO]: 
[16:25:46 INFO]: 
» Permissions:
[16:25:46 INFO]:   • craftersban.admin — All permissions
[16:25:46 INFO]:   • craftersban.ban — Ban players
[16:25:46 INFO]:   • craftersban.mute — Mute players
[16:25:46 INFO]:   • craftersban.kick — Kick players
[16:25:46 INFO]:   • craftersban.notify — Receive notifications
[16:25:46 INFO]:   • craftersban.help — View help

Resultado del comando ban
[16:27:00 INFO]: [CraftersBan] > You banned xUnknowns for 1w 3d. Reason: TEST | ID: #1
[16:27:00 INFO]: xUnknowns lost connection: ⏰ YOU ARE TEMPORARILY BANNED ⏰
 USERNAME  » xUnknowns
 PUNISHED ON  » 30/08/2026
 PUNISHED BY  » CONSOLE
 REASON  » TEST
 EXPIRY DATE  » 09/09/2026
 REMAINING TIME  » 10d
 PUNISHMENT ID  » #1
 APPEAL AT  » appeal.yourserver.com
[16:27:00 INFO]: xUnknowns left the game

en la consola aparece esto pero yo no veo el freem solo veo el mensaje de se perdio la conexion desconectado

al volver a entrar con ban activo si aparece el freem que muestra todo

estoy intentando usar unban xUnknowns en la consola y dice [16:28:56 INFO]: [CraftersBan] > xUnknowns is not banned.
[16:29:10 INFO]: [CraftersBan] > xUnknowns is not banned.

resultado del unbanip
[16:30:06 ERROR]: [CraftersBan] [STDERR] Error fetching UUID for 186.189.73.49:54732: HTTP 404
>....
[16:30:06 WARN]: Nag author(s): '[xUnknown]' of 'CraftersBan v2.9' about their usage of System.out/err.print. Please use your plugin's logger instead (JavaPlugin#getLogger).
[16:30:06 INFO]: [CraftersBan] > Player not found: 186.189.73.49:54732

resultado del comando ipban
[16:31:05 INFO]: [CraftersBan] > No IP address found for xUnknowns.
[16:31:09 INFO]: No player was found

el ipban deberia funcionar de dos maneras distintas uno si usa la ip del jugador directamente se va a permitir el baneo obviamento normal pero si se usa el nombre del usuario se debe conseguir su ip de todas las formas posible 

resultado del comando mute
[16:33:42 INFO]: [CraftersBan] > You muted xUnknowns for 2w 6d. Reason: TEST | ID: #2
[16:33:42 INFO]: 
           S&xE&xR&xV&xE&xR&x &xM&xU&xT&xE           
xUnknowns has been muted.
[16:33:42 INFO]: [MUTE] xUnknowns was muted by CONSOLE: TEST
te pasare foto tambien porque en el chat tambien se ve mal ademas de que viene con el prefix del plugin

resultado del unmute
[16:34:41 INFO]: [CraftersBan] > You have unmuted xUnknowns.
[16:34:41 INFO]: 
           S&xE&xR&xV&xE&xR&x &xU&xN&xM&xU&xTE           
xUnknowns has been unmuted.

resultado del ipmute
[16:35:38 WARN]: [CraftersBan] Missing message key: duration.permanent - using fallback.
[16:35:38 INFO]: [CraftersBan] > You IP muted xUnknowns (186.189.73.49) for [&xC&xr&xa&xf&xt&xe&xr&xs&xB&xan] > An error occurred. Check console for details.. Reason: Inappropriate conduct | ID: #3
[16:35:38 INFO]: 
           S&xE&xR&xV&xE&xR&x &xI&xP&x &xM&xU&xT&xE           
xUnknowns has been IP-muted.
[16:35:38 INFO]: [IP_MUTE] xUnknowns was IP muted by CONSOLE: Inappropriate conduct

resultado del kick
[16:36:32 INFO]: [CraftersBan] > You kicked xUnknowns. Reason: Inappropriate conduct | ID: #4
[16:36:32 INFO]: 
           S&xE&xR&xV&xE&xR&x &xK&xI&xCK           
xUnknowns has been kicked from the server.
[16:36:32 INFO]: [KICK] xUnknowns was kicked by CONSOLE: Inappropriate conduct

resultado del warn
[16:37:22 INFO]: You warned xUnknowns. Reason: TEST | Duration: 2w 6d | ID: #5
[16:37:22 INFO]: 
           S&xE&xR&xV&xE&xR&x &xW&xA&xR&xN&xI&xNG           
xUnknowns has received a warning.

el warn no deberia tener tiempo de duracion es algo permanente