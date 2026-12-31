# Read the app's existing offline content at build time. Only plain text is embedded.
param([string]$OutputFile)
$ErrorActionPreference='Stop'
$dir=Join-Path $PSScriptRoot '../app/src/main/java/com/proboo/app/ui'
function Read-ProBooText([string]$Name) {
    [IO.File]::ReadAllText((Join-Path $dir $Name))
}
function Get-ProBooStrings([string]$Block) {
    foreach($token in [regex]::Matches($Block,'"([^"\\\r\n\t]*)"|\bnull\b')) {
        $token.Groups[1].Value
    }
}
$source=Read-ProBooText 'RoutineIdeas.kt'
$topics=@(Get-ProBooStrings ([regex]::Match($source,'(?s)val groups = listOf\((.*?)\)').Groups[1].Value))
$workday=([regex]::Match($source,'val workday = listOf\((.*?)\)').Groups[1].Value -split ', ' )
$items=[regex]::Matches($source,'RoutineIdea\((\d+), "([^"\\\t]+)", "([^"\\\t]+)", (\d+)\)')
if($items.Count -ne 185 -or $topics.Count -ne 15 -or $workday.Count -ne 18){throw 'Review routine content format'}
$rows=New-Object 'System.Collections.Generic.List[string]'
foreach($item in $items) {
    $g=$item.Groups
    $id=[int]$g[1].Value
    if($id -ne $rows.Count+1){throw 'Review routine IDs'}
    $topic=if($id -le 150){$topics[[math]::Floor(($id-1)/10)]}elseif($id -le 170){'Questions'}else{'Top 15'}
    $rows.Add((@('I',$id,$g[2].Value,$g[3].Value,$g[4].Value,$topic,[int]($workday -contains $g[1].Value)) -join [char]9))
}
$shelf=Read-ProBooText 'ReadingShelf.kt'
$prompts=Read-ProBooText 'MotivationPlan.kt'
$lines=@(Get-ProBooStrings ([regex]::Match($prompts,'(?s)val lines = listOf\((.*?)\r?\n    \)').Groups[1].Value))
$direct=New-Object 'System.Collections.Generic.List[string]'
$reflections=New-Object 'System.Collections.Generic.List[string]'
foreach($match in [regex]::Matches($shelf,'(?ms)^        book\((.*?)(?=^        book\(|^    \))')) {
    $fields=@(Get-ProBooStrings $match.Groups[1].Value)
    if($fields.Count -lt 5 -or $fields[2] -notlike 'https://*'){throw 'Review book fields'}
    if($fields[3]){$direct.Add((@('Q',$fields[3],$fields[0],$fields[1]) -join [char]9))}
    for($i=4;$i -lt $fields.Count;$i++){
        $reflections.Add((@('R',$fields[$i],$fields[0],$fields[1]) -join [char]9))
    }
}
if($direct.Count -ne 28 -or $reflections.Count -ne 58 -or $lines.Count -ne 25){throw "Review reading content: $($direct.Count) excerpts, $($reflections.Count) reflections and $($lines.Count) prompts"}
$half=[int][math]::Ceiling($reflections.Count/2)
for($i=0;$i -lt $half;$i++){
    if($i -lt $direct.Count){$rows.Add($direct[$i])}
    $rows.Add($reflections[$i])
    if($i -lt $lines.Count){$rows.Add((@('P',$lines[$i],'ProBoo','Daily practice') -join [char]9))}
    if($i+$half -lt $reflections.Count){$rows.Add($reflections[$i+$half])}
}
[IO.File]::WriteAllLines($OutputFile,$rows,[Text.Encoding]::UTF8)
