# GitHub para el repositorio separado CraftersLogin-apk

Este repositorio debe contener únicamente la aplicación Android/React y sus archivos relacionados. El plugin de Minecraft y el Worker se suben a sus repositorios independientes.

## Qué significa tu error

Ejecutar `git add .` desde:

```text
C:\Users\Jhonn\Downloads\Crafters\Crafters Development Ecosystem\CraftersLogin\CraftersLogin-apk
```

es correcto para seleccionar los cambios de la aplicación. No debes subir desde ahí los archivos del plugin ni del Worker.

El error del registro más reciente es diferente. Ahora Git reconoce correctamente la rama `main`. El fallo ocurre porque existe un archivo accidental llamado `git commit -m` y `git add .` intenta indexarlo como si fuera un archivo normal. Ese archivo normalmente aparece cuando se pega una orden Git dentro de otra orden o se deja una entrada incompleta en PowerShell.

Los mensajes `LF will be replaced by CRLF` y `CRLF will be replaced by LF` son advertencias de saltos de línea entre Windows y Linux; no son errores de compilación ni impiden crear un commit. El archivo `.gitattributes` incluido deja los scripts y archivos de configuración con un formato apropiado para GitHub Actions.

El `git commit -m` sin texto también es incorrecto porque la opción `-m` necesita un mensaje. Debes escribir el mensaje entre comillas.

## Corrección inmediata del log actual

Desde la raíz de `CraftersLogin-apk`, ejecuta cada comando en una línea separada:

```powershell
Remove-Item -LiteralPath "git commit -m" -Force -ErrorAction SilentlyContinue
git add .
git status
git diff --cached --name-status
git commit -m "Fix Android build workflow"
git push origin main
```

Si `git add .` vuelve a mostrar un error relacionado con `git commit -m`, comprueba que el archivo haya desaparecido:

```powershell
Test-Path -LiteralPath "git commit -m"
```

El resultado esperado es `False`. No escribas varias órdenes en el mismo campo ni incluyas la palabra `git commit -m` después de `git add .`.

## Procedimiento seguro

Primero crea una copia de seguridad de la carpeta completa `CraftersLogin-apk`. Después abre PowerShell en la raíz del repositorio app:

```powershell
cd "C:\Users\Jhonn\Downloads\Crafters\Crafters Development Ecosystem\CraftersLogin\CraftersLogin-apk"
```

Confirma que Git reconoce esta carpeta como la raíz:

```powershell
git rev-parse --show-toplevel
git remote -v
git branch -avv
```

Revisa qué contiene `HEAD`:

```powershell
$gitDir = git rev-parse --git-dir
Get-Content (Join-Path $gitDir "HEAD")
```

Una referencia normal debe verse así:

```text
ref: refs/heads/main
```

## Si HEAD sólo apunta mal a la rama

Si el repositorio remoto usa `main` y existe una rama local válida, ejecuta:

```powershell
git symbolic-ref HEAD refs/heads/main
git status
git add .
git status
git diff --cached --name-status
git commit -m "Integrate Worker connection and Android app updates"
git push origin main
```

Antes del commit, `git diff --cached --name-status` debe mostrar archivos como:

```text
M  src/App.jsx
M  src/lib/crafters.js
A  src/lib/workerService.js
M  src/pages/Settings.jsx
M  src/pages/PlayerDetail.jsx
A  .github/workflows/build-apk.yml
```

Si el proyecto Android ya existe, también puede aparecer una modificación o varios archivos dentro de `android`.

## Si la referencia remota de main existe pero la local no

Comprueba primero las ramas remotas:

```powershell
git fetch origin
git branch -r
```

Si aparece `origin/main`, reconstruye la referencia local sin eliminar tus archivos de trabajo:

```powershell
git update-ref refs/heads/main refs/remotes/origin/main
git symbolic-ref HEAD refs/heads/main
git status
```

Luego prepara y envía los cambios:

```powershell
git add .
git status
git commit -m "Integrate Worker connection and Android app updates"
git push origin main
```

## Si todavía aparece could not parse HEAD

No uses `git reset --hard` y no borres la carpeta `.git` todavía. Clona una copia limpia del repositorio app:

```powershell
cd "C:\Users\Jhonn\Downloads\Crafters\Crafters Development Ecosystem"
git clone <URL_DEL_REPOSITORIO_APP> CraftersLogin-apk-clean
```

Copia tus cambios desde la carpeta original dañada a la carpeta limpia, excluyendo `.git`, `node_modules` y `dist`. Después revisa:

```powershell
cd .\CraftersLogin-apk-clean
git status
git add .
git diff --cached --name-status
git commit -m "Integrate Worker connection and Android app updates"
git push origin main
```

## Error de Gradle: cordova.variables.gradle no existe

Si el Action muestra un error parecido a:

```text
Could not read script '.../android/cordova.variables.gradle' as it does not exist.
```

el problema está en la configuración nativa Android, no en React ni en `npm run build`. Capacitor genera una copia dentro de `android/capacitor-cordova-android-plugins/`, pero algunos proyectos Android antiguos todavía buscan el archivo directamente en `android/`.

El paquete corregido incluye `android/cordova.variables.gradle` y el workflow también lo reconstruye automáticamente después de `npx cap sync android` si encuentra la copia generada por Capacitor. Por eso, después de copiar el nuevo paquete a tu repositorio, debes asegurarte de que aparezca:

```text
android\cordova.variables.gradle
```

Compruébalo en PowerShell:

```powershell
Test-Path .\android\cordova.variables.gradle
```

El resultado esperado es `True`. Este archivo no contiene contraseñas ni datos de usuario; sólo define variables Gradle generadas para compatibilidad.

## Error de Gradle: compileSdkVersion no existe

Si el Action muestra:

```text
Cannot get property 'compileSdkVersion' on extra properties extension as it does not exist
Android Gradle Plugin: project ':app' does not specify compileSdk
```

el proyecto sí llegó a Gradle, pero las variables globales de Android no se cargaron antes de evaluar `android/app/build.gradle`. La corrección incluida en este paquete hace que `android/build.gradle` cargue `variables.gradle` cuando existe y defina valores de respaldo para `minSdkVersion`, `compileSdkVersion`, `targetSdkVersion` y las versiones de las dependencias Android. Además, `android/app/build.gradle` ya define directamente `compileSdk 36`, `minSdk 24`, `targetSdk 36` y las versiones de sus dependencias, por lo que el módulo `app` no depende únicamente de `rootProject.ext`.

También se conserva `compileSdkVersion = 36` en `android/variables.gradle`. Después de copiar el paquete, comprueba:

```powershell
Test-Path .\android\variables.gradle
Select-String -Path .\android\variables.gradle -Pattern "compileSdkVersion"
```

El resultado esperado es que el archivo exista y contenga `compileSdkVersion = 36`.

## Error de Gradle: no encuentra dependencias Android

Si el Action muestra errores como:

```text
Could not find androidx.appcompat:appcompat:1.7.1
Could not find androidx.core:core:1.17.0
Could not find org.jetbrains.kotlin:kotlin-stdlib:2.2.20
```

y las rutas de búsqueda sólo apuntan a carpetas `flatDir` dentro de `android/app/libs` o `android/capacitor-cordova-android-plugins/src/main/libs`, Gradle no está consultando los repositorios remotos necesarios. `flatDir` sólo sirve para archivos `.jar` o `.aar` locales; no reemplaza a Google Maven ni Maven Central.

El paquete corregido declara `google()` y `mavenCentral()` explícitamente en los módulos Android que utilizan `flatDir`. Así, las dependencias de AndroidX, Kotlin, Capacitor y Cordova pueden descargarse durante el Action. La advertencia `Using flatDir should be avoided` puede continuar apareciendo, pero no es el error que detiene el build; sólo indica que existe un repositorio local adicional.

## Ubicación correcta del GitHub Action

Como este es un repositorio separado de la aplicación, el workflow debe estar exactamente aquí:

```text
CraftersLogin-apk\.github\workflows\build-apk.yml
```

El workflow incluido tiene estos eventos:

```yaml
on:
  push:
    branches: [ main ]
  workflow_dispatch:
```

Por lo tanto, se ejecuta automáticamente cuando haces push a `main` y también manualmente desde GitHub.

Después de subir el commit:

1. Abre el repositorio de la aplicación en GitHub.
2. Entra en **Actions**.
3. Selecciona **Build Android APK**.
4. Pulsa **Run workflow**.
5. Selecciona la rama `main`.
6. Pulsa nuevamente **Run workflow**.
7. Cuando termine, abre la ejecución y descarga el artefacto `CraftersLogin-APK`.

El workflow compila la aplicación web, sincroniza Capacitor, ejecuta Gradle y guarda el APK debug como artefacto. No publica automáticamente en Google Play.

## Auditoría completa realizada

La revisión final del paquete ejecutó las siguientes comprobaciones:

| Comprobación | Resultado |
|---|---|
| ESLint completo sobre el código fuente | Correcto, sin errores |
| Typecheck con `tsc -p ./jsconfig.json` | Correcto |
| Verificación de imports internos y paquetes declarados | Correcto en 91 archivos fuente |
| `npm run build` | Correcto |
| `npx cap sync android` | Correcto; se detectan Filesystem, Network y Preferences |
| `./gradlew clean assembleDebug` | Correcto; se generó `app-debug.apk` |
| Tests JVM y compilación de tests Android | Correcto |
| Android Lint de la aplicación | Correcto; sólo quedaron avisos de recursos heredados |
| Inspección del APK | `com.crafterslogin.admin`, compile SDK 36, target SDK 36 |

El APK local generado durante la auditoría tenía aproximadamente 4.6 MB. El sandbox no emula un teléfono Android, por lo que no se ejecutó una prueba de interfaz en un dispositivo físico. Las advertencias sobre `flatDir`, métodos deprecated dentro de `@capacitor/filesystem`, el tamaño del bundle JavaScript y vulnerabilidades reportadas por npm no detienen la compilación; deben tratarse como mantenimiento posterior y no mediante `npm audit fix --force` sin revisar cambios incompatibles.

Como parte de la auditoría también se eliminaron archivos heredados sin consumidores que todavía referenciaban Base44, se corrigieron las props JavaScript que impedían el typecheck y se alineó el test instrumentado Android con `com.crafterslogin.admin`. El workflow usa `actions/checkout@v5` y `actions/setup-node@v5`, ejecuta validaciones JavaScript antes de Gradle y limita el permiso del token a `contents: read`.

## Si el commit es rechazado porque la rama remota avanzó

Si `git push origin main` devuelve un error `non-fast-forward`, no uses `--force`. Ejecuta:

```powershell
git pull --rebase origin main
git push origin main
```

Si aparecen conflictos, detén el proceso y revisa los archivos indicados antes de continuar.

## Comandos que no debes ejecutar antes de la copia de seguridad

```text
git reset --hard
git clean -fd
git push --force
git gc --prune=now
```

Estos comandos pueden eliminar archivos locales o complicar la recuperación.
