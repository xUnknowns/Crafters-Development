# CraftersLogin-apk — integración corregida

Esta copia parte del ZIP más reciente aportado por el usuario, incluido el enrutamiento público `/login` y las rutas del dashboard protegidas por autenticación. También conserva la validación de pairing por código fuerte, el `device_id` técnico, el bloqueo del dashboard hasta la aprobación del plugin, el token sólo en memoria y el uso exclusivo de datos reales del plugin.

## Corrección aplicada

Se retiró el import sin uso `LogIn` de `src/pages/Login.jsx`, que provocaba el fallo de `npm run lint` en GitHub Actions. También se tipó `src/components/ui/input.jsx` con JSDoc para que `npm run typecheck` acepte sus props de input y ref cuando el formulario de login lo importa.

## Validaciones

La copia integrada pasó `npm run lint`, `npm run typecheck`, `npm run check:imports`, `npm run build`, `npx cap sync android` y `bash android/gradlew assembleDebug --no-daemon`.

El ZIP no contiene `node_modules`, cachés de Gradle ni la carpeta `.git`, para que se copie sobre el repositorio GitHub existente sin sobrescribir su historial. El APK debug incluido se encuentra en `app-debug.apk`.

> No ejecutes `git init` sobre esta copia si vas a usarla dentro del repositorio existente. Copia su contenido sobre tu checkout actual, revisa `git diff`, crea el commit y ejecuta el Action.
