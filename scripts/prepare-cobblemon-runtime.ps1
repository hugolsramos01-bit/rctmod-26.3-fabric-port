param(
    [string]$CobblemonPath = (Join-Path $PSScriptRoot '..\..\cobblemon-26.3-rct-port')
)

$ErrorActionPreference = 'Stop'
$repoPath = (Resolve-Path -LiteralPath $CobblemonPath).Path
$wrapperPath = Join-Path $repoPath 'gradlew.bat'
if (-not (Test-Path -LiteralPath $wrapperPath)) {
    throw "Cobblemon checkout missing Gradle wrapper: $repoPath"
}
if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
    throw 'Set JAVA_HOME to the JDK 25 directory before running this script.'
}

$propertiesPath = Join-Path $PSScriptRoot '..\gradle.properties'
$versionLine = Get-Content -LiteralPath $propertiesPath | Where-Object { $_ -match '^cobblemon_version=' }
$mavenVersion = ($versionLine -split '=', 2)[1].Trim()
if ($mavenVersion -notmatch '^[A-Za-z0-9.+_-]+$') {
    throw 'Invalid cobblemon_version in gradle.properties.'
}

$buildDirectory = Join-Path $repoPath 'build'
New-Item -ItemType Directory -Path $buildDirectory -Force | Out-Null
$initPath = Join-Path $buildDirectory 'rct-dev-runtime.init.gradle'
$initScript = @'
allprojects {
    afterEvaluate {
        if (project.name == 'fabric') {
            publishing.publications.named('fabric') {
                version = '__MAVEN_VERSION__'
                artifact(tasks.named('releaseJar')) { classifier = 'dev-runtime' }
            }
        }
    }
}
'@.Replace('__MAVEN_VERSION__', $mavenVersion)
Set-Content -LiteralPath $initPath -Value $initScript -Encoding utf8

Push-Location -LiteralPath $repoPath
try {
    & $wrapperPath -I $initPath ':fabric:publishToMavenLocal' '--no-daemon' '--console=plain'
    if ($LASTEXITCODE -ne 0) {
        throw "Cobblemon dev runtime preparation failed ($LASTEXITCODE)."
    }
} finally {
    Pop-Location
}
