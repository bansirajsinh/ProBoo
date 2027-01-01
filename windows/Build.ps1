[CmdletBinding()]
param([switch]$Test, [switch]$Package)
if ($Package) { $Test=$true }
$ErrorActionPreference='Stop'
$net=Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
$csc=Join-Path $net 'csc.exe'
$out=Join-Path $PSScriptRoot 'build'
$null=New-Item -ItemType Directory -Force -Path (Join-Path $out 'bin')
$common=@('/nologo','/optimize+','/codepage:65001','/platform:anycpu','/r:System.Core.dll','/r:System.Xml.dll','/r:System.Xml.Linq.dll','/r:System.IO.Compression.dll')
foreach($assembly in 'PresentationCore','PresentationFramework','WindowsBase') { $common+="/r:$net\WPF\$assembly.dll" }
$common+="/r:$net\System.Xaml.dll"
Push-Location $PSScriptRoot
try {
    & $csc @common /target:exe /out:build\IconBuilder.exe IconBuilder.cs
    if ($LASTEXITCODE) { throw 'Icon tooling failed' }
    & .\build\IconBuilder.exe ..\brand\proboo.svg build\ProBoo.ico build\Logo.png
    if ($LASTEXITCODE) { throw 'Logo rendering failed' }
    & .\Content.ps1 -OutputFile (Join-Path $out Content.tsv)
    $sources=@('Courses.cs','Learning.cs','Study.cs','Studio.cs','Surfaces.cs','Library.cs','Core.cs','Glass.cs','Program.cs','Workspace.cs','Editor.cs','Sticky.cs')
    $refs=@('/resource:Course.txt,Course.txt','/resource:Outputs.txt,Outputs.txt','/resource:Reading.txt,Reading.txt','/resource:build\Content.tsv,Content.tsv','/r:Microsoft.CSharp.dll','/r:System.Drawing.dll','/r:System.Windows.Forms.dll','/resource:Styles.xaml,Styles.xaml','/resource:build\Logo.png,Logo.png','/win32icon:build\ProBoo.ico','/win32manifest:app.manifest')
    & $csc @common @refs /target:winexe /out:build\bin\ProBoo.exe @sources
    if($LASTEXITCODE) {throw 'ProBoo compilation failed'}
    if($Test) {
        & $csc @common /target:exe /win32manifest:app.manifest /r:build\bin\ProBoo.exe /out:build\bin\ProBoo.Tests.exe Tests.cs
        if($LASTEXITCODE) {throw 'Test compilation failed'}
        & .\build\bin\ProBoo.Tests.exe
        if($LASTEXITCODE) {throw 'Tests failed'}
    }
    $hash=(Get-FileHash -LiteralPath build\bin\ProBoo.exe -Algorithm SHA256).Hash.ToLowerInvariant()
    "ProBoo.exe SHA256 $hash"
    if ($Package) {
        $version=([version](Get-Item build\bin\ProBoo.exe).VersionInfo.FileVersion).ToString(3)
        $name="ProBoo-Windows-v$version"
        $dist=Join-Path $out 'release'
        $null=New-Item -ItemType Directory -Force -Path $dist
        Copy-Item -LiteralPath build\bin\ProBoo.exe -Destination "$dist\$name.exe"
        "$hash  $name.exe" | Set-Content -Encoding ASCII -LiteralPath "$dist\$name.exe.sha256"
        Copy-Item -LiteralPath README.md -Destination "$dist\README.md"
        Compress-Archive -LiteralPath "$dist\$name.exe","$dist\$name.exe.sha256","$dist\README.md" -DestinationPath "$dist\$name.zip" -Force
        "Windows package saved to $dist"
    }
} finally {Pop-Location}
