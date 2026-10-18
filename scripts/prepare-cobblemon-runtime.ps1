param(
    [string]$CobblemonPath = (Join-Path $PSScriptRoot '..\..\cobblemon-26.3-port')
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
            // Existing addon sources use this local compile coordinate. Publish
            // it from the same build as dev-runtime instead of retaining an old
            // manually copied Cobblemon JAR in Maven local.
            publishing.publications.create('addonCompile', org.gradle.api.publish.maven.MavenPublication) {
                groupId = 'com.cobblemon'
                artifactId = 'mod'
                version = '__MAVEN_VERSION__'
                artifact(tasks.named('shadowJar')) { classifier = 'dev' }
                artifact(project(':common').tasks.named('sourcesJar')) { classifier = 'sources' }
                pom { properties = [gitCommit: '__GIT_COMMIT__'] }
            }
        }
    }
}
'@.Replace('__MAVEN_VERSION__', $mavenVersion).Replace('__GIT_COMMIT__', (& git -C $repoPath rev-parse HEAD).Trim())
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

$runtimePath = Join-Path $env:USERPROFILE ".m2\repository\com\cobblemon\fabric\$mavenVersion\fabric-$mavenVersion-dev-runtime.jar"
if (-not (Test-Path -LiteralPath $runtimePath)) {
    throw "Published Cobblemon runtime missing: $runtimePath"
}
$provenance = [ordered]@{
    source = $repoPath
    commit = (& git -C $repoPath rev-parse HEAD).Trim()
    changes = @(& git -C $repoPath status --porcelain)
    version = $mavenVersion
    artifact = $runtimePath
    sha256 = (Get-FileHash -LiteralPath $runtimePath -Algorithm SHA256).Hash.ToLowerInvariant()
    compileArtifact = (Join-Path $env:USERPROFILE ".m2\repository\com\cobblemon\mod\$mavenVersion\mod-$mavenVersion-dev.jar")
    publishedUtc = [DateTime]::UtcNow.ToString('o')
}
$provenance.compileSha256 = (Get-FileHash -LiteralPath $provenance.compileArtifact -Algorithm SHA256).Hash.ToLowerInvariant()
$provenance | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $buildDirectory 'cobblemon-runtime-provenance.json') -Encoding utf8
Write-Host "Prepared canonical Cobblemon runtime: $runtimePath ($($provenance.sha256))"
