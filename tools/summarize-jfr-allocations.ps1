param(
    [Parameter(Mandatory = $true)][string]$Recording,
    [string]$Output,
    [string]$ThreadName = 'main'
)

# New-TLAB events sample the object that triggers a refill; their byte weights
# represent TLAB sizes, not exact allocation counts for individual stack traces.
# Compare actual bytes/frame using performance.tsv, not this sampled breakdown.
$ErrorActionPreference = 'Stop'
$recordingPath = (Resolve-Path -LiteralPath $Recording).Path
$jfrPath = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/jfr.exe' } else { 'jfr' }
$json = (& $jfrPath print --json --stack-depth 40 --events 'jdk.ObjectAllocationInNewTLAB,jdk.ObjectAllocationOutsideTLAB' $recordingPath) -join "`n"
if ($LASTEXITCODE -ne 0) { throw "jfr print failed for $recordingPath" }
$events = ($json | ConvertFrom-Json).recording.events
$rows = foreach ($event in $events) {
    $value = $event.values
    if ($value.eventThread.javaName -ne $ThreadName) { continue }
    $frames = @($value.stackTrace.frames | Where-Object { $_.method.type.name -match '^com/lzt841/' })
    if ($frames.Count -eq 0) { continue }
    [pscustomobject]@{
        Site = (($frames | Select-Object -First 3 | ForEach-Object {
            $_.method.type.name + '.' + $_.method.name + ':' + $_.lineNumber
        }) -join ' <- ')
        Class = $value.objectClass.name
        Weight = $(if ($value.tlabSize) { $value.tlabSize } else { $value.allocationSize })
    }
}
$summary = @($rows | Group-Object Site | ForEach-Object {
    [pscustomobject]@{
        sampled_events = $_.Count
        weighted_bytes = ($_.Group.Weight | Measure-Object -Sum).Sum
        first_application_frames = $_.Name
        sampled_classes = ($_.Group.Class | Select-Object -Unique) -join ','
    }
} | Sort-Object weighted_bytes -Descending)
if ($summary.Count -eq 0) {
    if ($Output) {
        '"sampled_events"' + "`t" + '"weighted_bytes"' + "`t" + '"first_application_frames"' + "`t" + '"sampled_classes"' |
            Set-Content -LiteralPath $Output -Encoding utf8
    }
    Write-Host 'No matching application allocation stacks were sampled; this alone does not prove zero allocations.'
} else {
    if ($Output) { $summary | Export-Csv -LiteralPath $Output -Delimiter "`t" -NoTypeInformation -Encoding utf8 }
    $summary | Format-Table -Wrap
}
