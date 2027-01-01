# Run from the repository root. This release must never replace the Android Latest release.
[CmdletBinding()]
param(
    [ValidateSet('check','draft','publish','verify')][string]$Stage = 'check',
    [string]$NotesPath
)
$ErrorActionPreference = 'Stop'
$repo = 'bansirajsinh/ProBoo'
if ((git remote get-url origin) -ne "https://github.com/$repo.git") {throw 'Check GitHub origin'}
if ((Resolve-Path .).Path -ne (Split-Path $PSScriptRoot -Parent)) {throw 'Run from the ProBoo root'}
$program = Get-Content -LiteralPath windows/Program.cs -Raw
if ($program -notmatch 'AssemblyFileVersion\("(\d+\.\d+\.\d+)\.0"\)') {throw 'Windows file version missing'}
$version=$Matches[1]
$tag="windows-v$version"
$name="ProBoo-Windows-v$version"
$dist='windows/build/release'
$config=Get-Content -LiteralPath app/build.gradle.kts -Raw
if ($config -notmatch '(?m)^\s*versionName\s*=\s*"(\d+\.\d+\.\d+)"\s*$') {throw 'Android version missing'}
$android='v'+$Matches[1]
$api = "https://api.github.com/repos/$repo"
# Authenticate directly to GitHub using the repository's existing Git helper.
# Do not print credentials, save them to disk or forward them on redirects.
$auth = @{}
"protocol=https`nhost=github.com`npath=$repo.git`n`n" | git -c credential.interactive=false credential fill | ForEach-Object {
    if ($_.StartsWith('password=')) { $auth.Authorization = 'Bearer '+$_.Substring(9) }
}
if (!$auth.Authorization) {throw 'GitHub authentication unavailable'}
$auth.Accept = "application/vnd.github+json"
$auth.'User-Agent'='ProBoo-release'
function Invoke-ProjectGitHub([string]$Path, [string]$Method='GET', $Payload=$null) {
    if ($Path -notmatch '^/(commits|releases)(/|\?|$)') { throw 'Unexpected path' }
    $options = @{Uri=($api+$Path);Method=$Method;Headers=$auth;MaximumRedirection=0}
    if($Payload) {$options.Body=($Payload | ConvertTo-Json -Depth 4 -Compress);$options.ContentType='application/json; charset=utf-8'}
    Invoke-RestMethod @options
}
$head = (Invoke-ProjectGitHub '/commits/master').sha
"Remote head $head"
$releases = Invoke-ProjectGitHub '/releases?per_page=30'
$release = $releases | Where-Object { $_.tag_name -eq $tag } | Select-Object -First 1
$latest=Invoke-ProjectGitHub '/releases/latest'
"Latest is $($latest.tag_name)"
if ($latest.tag_name -ne $android) {throw 'Check Latest Android release first'}
if ($Stage -eq 'check') {
    if ($release) {"Existing release for $tag draft=$($release.draft)"} else {"No existing $tag release"}
    return
}
$assets=@("$name.exe","$name.exe.sha256","$name.zip","ProBoo-ML-Workbook.pdf")
if ($Stage -eq 'verify') {
    if (!$release -or $release.draft -or $release.prerelease) {throw 'Published Windows release not found'}
    if ((Invoke-ProjectGitHub "/commits/$tag").sha -ne (git rev-parse HEAD)) {throw 'Unexpected Windows tag target'}
} else {
    if ($head -ne (git rev-parse HEAD) -or (git status --porcelain)) {throw 'Verify release commit and clean workspace'}
    if ($release -and !$release.draft) {throw "$tag already published"}
    if (!$NotesPath) {throw 'Supply Windows release notes with -NotesPath'}
    $notes=Get-Content -LiteralPath $NotesPath -Raw -Encoding UTF8
    $hash=(Get-FileHash "$dist/$name.exe" -Algorithm SHA256).Hash.ToLowerInvariant()
    if (!(git ls-files --error-unmatch "windows/$name.exe.sha256") -or
        (Get-Content "windows/$name.exe.sha256") -ne "$hash  $name.exe" -or
        (Get-Content "$dist/$name.exe.sha256") -ne "$hash  $name.exe" -or !$notes.Contains($hash)) {throw 'Verify release checksum'}
    if (git ls-remote --tags origin "refs/tags/$tag") {throw "Tag $tag already exists"}
    if ($LASTEXITCODE -ne 0) {throw 'Could not check remote tags'}
    if (!$release -and $Stage -eq 'draft') {
        $release=Invoke-ProjectGitHub '/releases' 'POST' @{
            tag_name=$tag; target_commitish=$head; name="ProBoo for Windows 11 v$version"
            body=$notes; draft=$true; prerelease=$false; make_latest='false'
        }
    }
    if (!$release -or !$release.draft -or $release.target_commitish -ne $head -or
        ($release.body.Trim() -replace "`r`n","`n") -ne ($notes.Trim() -replace "`r`n","`n")) {throw 'Review draft before continuing'}
}
$id=[long]$release.id
foreach ($file in $assets) {
    $path="$dist/$file"
    $asset=$release.assets | Where-Object name -eq $file
    if (!$asset -and $Stage -eq 'draft') {
        $mime=switch ([IO.Path]::GetExtension($file)) {'.pdf' {'application/pdf'} '.zip' {'application/zip'} '.sha256' {'text/plain'} default {'application/octet-stream'}}
        $asset=Invoke-RestMethod -Method Post -Headers $auth -Uri "https://uploads.github.com/repos/$repo/releases/$id/assets?name=$file" -InFile $path -ContentType $mime -MaximumRedirection 0
    }
    if (!$asset -or $asset.state -ne 'uploaded' -or $asset.size -ne (Get-Item $path).Length -or
        $asset.digest -ne ('sha256:'+(Get-FileHash $path -Algorithm SHA256).Hash.ToLowerInvariant())) {throw "Review upload $file"}
    "Verified $file $($asset.digest)"
}
if ($Stage -eq 'publish') {
    if ($release.assets.Count -ne $assets.Count) {throw 'Unexpected asset count'}
    $release=Invoke-ProjectGitHub "/releases/$id" 'PATCH' @{draft=$false;prerelease=$false;make_latest='false'}
    if ($release.draft -or $release.tag_name -ne $tag) {throw 'Unexpected published release'}
    if ((Invoke-ProjectGitHub '/releases/latest').tag_name -ne $android) {throw 'Check Android Latest status'}
}
$release.html_url
