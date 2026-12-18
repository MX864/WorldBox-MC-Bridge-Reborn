#Requires -Version 7.2
param([Parameter(Mandatory)][string]$Game, [switch]$Test)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$managed = "$Game/worldbox_Data/Managed"
$mods = "$Game/worldbox_Data/StreamingAssets/mods"
$name = 'KANAZAWA_WORLDBOX_MCBRIDGE'
$out = "$root/bin"
New-Item -ItemType Directory -Force -Path $out | Out-Null
Add-Type -Path "$PSHOME/Microsoft.CodeAnalysis.dll"
Add-Type -Path "$PSHOME/Microsoft.CodeAnalysis.CSharp.dll"
$references = @('mscorlib','netstandard','System','System.Core','System.IO.Compression',
    'UnityEngine.CoreModule','UnityEngine.TilemapModule','UnityEngine.InputLegacyModule','UnityEngine.IMGUIModule','UnityEngine.TextRenderingModule','UnityEngine.ImageConversionModule','Assembly-CSharp','Newtonsoft.Json') | ForEach-Object { "$managed/$_.dll" }
$references += "$mods/NeoModLoader.dll","$mods/NML/Assemblies/0Harmony.dll"
$refs = [Microsoft.CodeAnalysis.MetadataReference[]]($references | ForEach-Object {
    [Microsoft.CodeAnalysis.MetadataReference]::CreateFromFile((Resolve-Path $_).Path)
})
$sources = Get-ChildItem "$root/Code" -Recurse -Filter '*.cs' | Sort-Object FullName
$trees = [Microsoft.CodeAnalysis.SyntaxTree[]]($sources | ForEach-Object {
    $path = [IO.Path]::GetRelativePath($root, $_.FullName)
    [Microsoft.CodeAnalysis.CSharp.CSharpSyntaxTree]::ParseText(
        [IO.File]::ReadAllText($_.FullName), $null, $path, [Text.Encoding]::UTF8)
})
$options = [Microsoft.CodeAnalysis.CSharp.CSharpCompilationOptions]::new(
    [Microsoft.CodeAnalysis.OutputKind]::DynamicallyLinkedLibrary).WithOptimizationLevel(
    [Microsoft.CodeAnalysis.OptimizationLevel]::Release).WithDeterministic($true)
$compilation = [Microsoft.CodeAnalysis.CSharp.CSharpCompilation]::Create($name, $trees, $refs, $options)
$pe = [IO.MemoryStream]::new()
$pdb = [IO.MemoryStream]::new()
$emit = [Microsoft.CodeAnalysis.Emit.EmitOptions]::new().WithDebugInformationFormat(
    [Microsoft.CodeAnalysis.Emit.DebugInformationFormat]::PortablePdb)
$result = $compilation.Emit($pe, $pdb, $null, $null, $null, $emit)
$result.Diagnostics | Where-Object Severity -In 'Warning','Error' | ForEach-Object { $_.ToString() }
if (!$result.Success) { throw 'Compilation failed' }
[IO.File]::WriteAllBytes("$out/$name.dll", $pe.ToArray())
[IO.File]::WriteAllBytes("$out/$name.pdb", $pdb.ToArray())
"Built $out/$name.dll"


