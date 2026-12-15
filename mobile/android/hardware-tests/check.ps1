param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Platform = "$env:ANDROID_HOME\platforms\android-35\android.jar"
)
$ErrorActionPreference = 'Stop'
$AndroidDir = Split-Path -Parent $PSScriptRoot
$SourceDir = Join-Path $AndroidDir 'src\cn\catrelay\pilot'
$OutDir = Join-Path $PSScriptRoot 'out'
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
& (Join-Path $Jdk 'bin\javac.exe') --release 8 -Xlint:-options -encoding UTF-8 -classpath $Platform -d $OutDir (Join-Path $PSScriptRoot 'TestHardware.java') (Join-Path $SourceDir 'PairCheckpoint.java') (Join-Path $PSScriptRoot 'CheckpointTest.java') (Join-Path $SourceDir 'SpoolProof.java') (Join-Path $SourceDir 'RelayTagPolicy.java') (Join-Path $SourceDir 'MapPolicy.java') (Join-Path $SourceDir 'SaveReceipt.java') (Join-Path $SourceDir 'PairSummary.java') (Join-Path $SourceDir 'PrepareFlow.java') (Join-Path $SourceDir 'StandardEntry.java') (Join-Path $PSScriptRoot 'TestStandardEntry.java') (Join-Path $PSScriptRoot 'TestPrepareFlow.java') (Join-Path $PSScriptRoot 'TestPairPath.java') (Join-Path $SourceDir 'TagReadback.java') (Join-Path $SourceDir 'BambuKeys.java') (Join-Path $SourceDir 'SpoolErase.java') (Join-Path $PSScriptRoot 'FakeSpool.java') (Join-Path $PSScriptRoot 'TestSpoolErase.java')
if ($LASTEXITCODE -ne 0) {throw 'Hardware compile failed'}
& (Join-Path $Jdk 'bin\java.exe') -cp $OutDir cn.catrelay.pilot.TestHardware
if ($LASTEXITCODE -ne 0) {throw 'Hardware policy tests failed'}

foreach($test in @('TestPrepareFlow','TestPairPath','TestStandardEntry','CheckpointTest','TestSpoolErase')){
    & (Join-Path $Jdk 'bin\java.exe') -cp $OutDir ('cn.catrelay.pilot.'+$test)
    if ($LASTEXITCODE -ne 0) {throw "$test failed"}
    Write-Output "PASS $test"
}
