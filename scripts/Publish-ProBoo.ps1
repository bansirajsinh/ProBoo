# Run from the repository root after pushing a tested version and its checksum.
# Use check for a read-only preview. Draft uploads the APK. Publish makes it Latest.
[CmdletBinding()]
param(
    [ValidateSet('check','draft','publish')][string]$Stage = 'check',
    [string]$NotesPath
)
$ErrorActionPreference = 'Stop'
$repo = 'bansirajsinh/ProBoo'
if ((git remote get-url origin) -ne "https://github.com/$repo.git") {throw 'Check GitHub origin'}
if ((Resolve-Path .).Path -ne (Split-Path $PSScriptRoot -Parent)) {throw 'Run from the ProBoo root'}
$config = Get-Content -LiteralPath app/build.gradle.kts -Raw
if ($config -notmatch '(?m)^\s*versionName\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+)"\s*$') {throw 'Missing release version'}
$tag = 'v' + $Matches[1]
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
if($Stage -eq 'check') {
   if($release) {"Existing release for $tag draft=$($release.draft)"} else {"No existing $tag release"}
   return
}
if ($head -ne (git rev-parse HEAD) -or (git status --porcelain)) {throw 'Verify exact release commit and clean workspace first'}
if (!(git ls-files --error-unmatch ProBoo.apk.sha256)) {throw 'Track the release hash before publishing'}
if ($release -and !$release.draft) {throw "$tag is already published. Use a new version."}
if (!$NotesPath) {throw 'Provide -NotesPath with release notes including the APK digest'}
$apk = "ProBoo-$tag.apk"
$hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
if ($hash -ne (Get-Content "$apk.sha256").Split(' ')[0] -or $hash -ne (Get-Content ProBoo.apk.sha256).Split(' ')[0]) {throw "Hash mismatch"}
$notes = Get-Content -LiteralPath $NotesPath -Raw -Encoding utf8
if (!$notes.Contains($hash)) {throw 'Check release notes'}
if (git ls-remote --tags origin "refs/tags/$tag") {throw "Tag $tag already exists"}
if ($LASTEXITCODE -ne 0) {throw 'Could not check remote tags'}
if (!$release -and $Stage -eq 'draft') {
    $release = Invoke-ProjectGitHub '/releases' 'POST' @{tag_name=$tag; target_commitish=$head;name="ProBoo $tag";body=$notes;draft=$true;prerelease=$false}
}
if (!$release -or !$release.draft -or $release.target_commitish -ne $head -or ($release.body.Trim() -replace "`r`n","`n") -ne ($notes.Trim() -replace "`r`n","`n")) {throw 'Review existing release before proceeding'}
$id=[long]$release.id
foreach($name in @($apk,"$apk.sha256")) {
    $asset=$release.assets | Where-Object name -eq $name
    if (!$asset -and $Stage -eq 'draft') {
        $mime=if ($name -eq $apk) {'application/vnd.android.package-archive'} else {'text/plain'}
        $asset=Invoke-RestMethod -Method Post -Headers $auth -Uri "https://uploads.github.com/repos/$repo/releases/$id/assets?name=$name" -InFile $name -ContentType $mime -MaximumRedirection 0
    }
    if (!$asset -or $asset.state -ne 'uploaded' -or $asset.size -ne (Get-Item $name).Length -or $asset.digest -ne ('sha256:'+(Get-FileHash $name -Algorithm SHA256).Hash.ToLowerInvariant())) {throw "Review upload $name"}
    "$name verified $($asset.digest)"
}
if($Stage -eq 'publish'){
    if ($release.assets.Count -ne 2) {throw "Unexpected asset count"}
    $published = Invoke-ProjectGitHub "/releases/$id" 'PATCH' @{draft=$false;make_latest='true'}
    if ($published.draft -or $published.tag_name -ne $tag) {throw 'Unexpected published release'}
    $published.html_url
    $published.assets | ForEach-Object {$_.browser_download_url}
}
