param(
    [string[]]$Only = @(),
    [switch]$List,
    [switch]$Offline,
    [string]$JavaDirectory,
    [string]$OutputDirectory = ('build/gametest-runs/' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
)

$ErrorActionPreference = 'Stop'
$repository = Split-Path -Parent $PSScriptRoot
$root = Join-Path $repository 'src/gametest/suites'
$holderPattern = '@GameTestHolder\s*\(\s*(?:"(?<namespace>[\w.-]+)"|(?<constant>\w+\.MODID))\s*\)'
$aliases = @{ 'FHMain.MODID' = 'frostedheart'; 'FRMain.MODID' = 'frostedresearch' }
$namespaceCounts = @{}
$suiteNamespaces = @{}
foreach ($suite in Get-ChildItem -LiteralPath $root -Directory | Sort-Object Name) {
    $suiteNamespaces[$suite.Name] = @()
    foreach ($source in Get-ChildItem -LiteralPath $suite.FullName -Recurse -File -Filter '*.java') {
        $java = [IO.File]::ReadAllText($source.FullName)
        $count = [regex]::Matches($java, '(?m)^\s*@GameTest\b').Count
        if ($count -eq 0) { continue }
        $holder = [regex]::Match($java, $holderPattern)
        $namespace = $holder.Groups['namespace'].Value
        if ($holder.Groups['constant'].Success) { $namespace = $aliases[$holder.Groups['constant'].Value] }
        if (!$namespace -or [regex]::Matches($java, $holderPattern).Count -ne 1) {
            throw "Add the namespace for $($source.FullName) to the GameTest inventory."
        }
        if (!$namespaceCounts.ContainsKey($namespace)) {
            $suiteNamespaces[$suite.Name] += $namespace
            $namespaceCounts[$namespace] = 0
        }
        $namespaceCounts[$namespace] += $count
    }
}

$groups = [ordered]@{
    'default' = @(@{ Namespaces = 'frostedresearch,frostedheart,frostedresearch_knowledge_login,frostedheart_thin_ice,frostedheart_icicle' })
    'calculated-sky' = @(@{ Namespaces = 'frostedheart_calculated_sky' })
    'town-baseline' = @(@{ Namespaces = 'frostedheart_town_gameplay_baseline'; Clock = 'lockstep' })
    'blocked-phase' = @(@{ Namespaces = 'frostedheart_blocked_phase'; Clock = 'lockstep' })
    'town-restart' = @(
        @{ Namespaces = 'frostedheart_persistence_restart'; Options = @('-PteamTownPersistencePhase=seed') }
        @{ Namespaces = 'frostedheart_persistence_restart'; Options = @('-PteamTownPersistencePhase=read', '-x', 'cleanResearchGameTestWorld') }
    )
    'production-restart' = @(
        @{ Namespaces = 'frostedheart_restart_production' }
        @{ Namespaces = 'frostedheart_restart_production'; Options = @('-x', 'cleanResearchGameTestWorld') }
    )
    'retirement-restart' = @(
        @{ Namespaces = 'frostedheart_retirement_restart' }
        @{ Namespaces = 'frostedheart_retirement_restart'; Options = @('-x', 'cleanResearchGameTestWorld') }
        @{ Namespaces = 'frostedheart_retirement_restart'; Options = @('-x', 'cleanResearchGameTestWorld') }
    )
    'tiled-restart' = @(
        @{ Namespaces = 'frostedheart_tiled_persistence' }
        @{ Namespaces = 'frostedheart_tiled_restart'; Options = @('-x', 'cleanResearchGameTestWorld') }
    )
    'ice-cave-sample' = @(@{ Namespaces = 'frostedheart_ice_cave_sample'; Options = @('-I', 'Scripts/ice_cave_sample_validation.init.gradle') })
}
$assigned = @($groups.Values | ForEach-Object { $_ | ForEach-Object { $_.Namespaces.Split(',') } } | Sort-Object -Unique)
foreach ($suite in $suiteNamespaces.Keys | Sort-Object) {
    $names = @($suiteNamespaces[$suite] | Where-Object { $_ -notin $assigned } | Sort-Object)
    if (!$names.Count) { continue }
    if ($suite -eq 'thermal-load') {
        foreach ($namespace in $names) {
            $groups[$namespace.Substring('frostedheart_'.Length).Replace('_', '-')] = @(@{ Namespaces = $namespace })
        }
    } else {
        $groups[$suite] = @(@{ Namespaces = ($names -join ',') })
    }
}

$selected = if ($Only.Count) { $Only } else { @($groups.Keys) }
foreach ($groupName in $selected) {
    if (!$groups.Contains($groupName)) { throw "Unknown GameTest group '$groupName'. Use -List to see the groups." }
}
if ($List) {
    foreach ($groupName in $selected) {
        $steps = $groups[$groupName]
        $names = @($steps | ForEach-Object { $_.Namespaces.Split(',') } | Sort-Object -Unique)
        $count = ($names | ForEach-Object { $namespaceCounts[$_] } | Measure-Object -Sum).Sum
        [pscustomobject]@{ Group = $groupName; Tests = $count; Launches = $steps.Count; Namespaces = $names }
    }
    return
}

$results = [Collections.Generic.List[object]]::new()
$priorJava = $env:JAVA_HOME
$priorClock = $env:FH_CONTINUOUS_AIR_TEST_CLOCK
$runRoot = [IO.Path]::GetFullPath($OutputDirectory, $repository)
[IO.Directory]::CreateDirectory($runRoot) | Out-Null
Push-Location -LiteralPath $repository
try {
    if ($JavaDirectory) { $env:JAVA_HOME = $JavaDirectory }
    $gradle = if ($IsWindows -or $env:OS -eq 'Windows_NT') { '.\gradlew.bat' } else { './gradlew' }
    $gradleArgs = @('--console=plain', '--max-workers=2')
    if ($Offline) { $gradleArgs += '--offline' }
    foreach ($groupName in $selected) {
        $runDirectory = Join-Path $runRoot $groupName
        [IO.Directory]::CreateDirectory($runDirectory) | Out-Null
        for ($index = 0; $index -lt $groups[$groupName].Count; $index++) {
            $step = $groups[$groupName][$index]
            $phase = $index + 1
            $phaseLog = Join-Path $runDirectory "phase-$phase.log"
            $expected = ($step.Namespaces.Split(',') | ForEach-Object { $namespaceCounts[$_] } | Measure-Object -Sum).Sum
            $argsForRun = $gradleArgs + @('runGameTestServer', "-PgameTestDirectory=$runDirectory", "-PgameTestNamespaces=$($step.Namespaces)")
            if ($step.Options) { $argsForRun += $step.Options }
            if ($groupName -eq 'ice-cave-sample') { $argsForRun += "-PiceCaveSampleRuntime=$runDirectory" }
            $env:FH_CONTINUOUS_AIR_TEST_CLOCK = if ($step.Clock) { $step.Clock } else { $priorClock }
            Write-Host "Running $groupName phase $phase ($expected GameTests)"
            & $gradle @argsForRun *> $phaseLog
            $gradleExit = $LASTEXITCODE
            $logText = [IO.File]::ReadAllText($phaseLog)
            $reported = [regex]::Match($logText, 'All (\d+) required tests passed')
            $passed = $gradleExit -eq 0 -and $reported.Success -and [int]$reported.Groups[1].Value -eq $expected
            $results.Add([pscustomobject]@{ Group = $groupName; Phase = $phase; Expected = $expected
                    Exit = $gradleExit; Passed = $passed; Log = $phaseLog })
            $results | ConvertTo-Json -AsArray | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
            if (!$passed) {
                Write-Host "  Failed or incomplete. See $phaseLog"
                break
            }
        }
    }
} finally {
    $env:JAVA_HOME = $priorJava
    $env:FH_CONTINUOUS_AIR_TEST_CLOCK = $priorClock
    Pop-Location
}
$results | Format-Table Group, Phase, Expected, Exit, Passed
if ($results.Passed -contains $false) { exit 1 }
