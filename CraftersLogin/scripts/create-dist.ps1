param()

# Create dist folder and copy main plugin + optional bridge into it
Set-StrictMode -Off
$root = Split-Path -Parent $MyInvocation.MyCommand.Definition
$projectRoot = Resolve-Path "$root\.."
$dist = Join-Path $projectRoot "dist"
if (!(Test-Path $dist)) { New-Item -ItemType Directory -Path $dist | Out-Null }

# Determine version from pom.xml
[xml]$pom = Get-Content (Join-Path $projectRoot 'pom.xml')
$ns = @{m='http://maven.apache.org/POM/4.0.0'}
$version = $pom.project.version
if ([string]::IsNullOrEmpty($version)) { $version = '2.1' }

$mainJar = Join-Path $projectRoot "target\CraftersLogin-$version.jar"
if (!(Test-Path $mainJar)) { $mainJar = Join-Path $projectRoot "target\crafterslogin-$version.jar" }
if (Test-Path $mainJar) { Copy-Item -Path $mainJar -Destination $dist -Force }

# bridge is now shaded into the main JAR; we do not copy it separately

Write-Host "dist prepared at:" $dist
