#Requires -Version 7.2
param([Parameter(Mandatory)][string]$Profile,[string]$Jdk=$env:JAVA_HOME,
 [string]$Libraries=(Join-Path (Split-Path (Split-Path $Profile)) 'libraries'),
 [string]$Cache=(Join-Path $PSScriptRoot '../bin/cache'),[string]$TestSource)
$ErrorActionPreference='Stop'
$root=(Resolve-Path "$PSScriptRoot/..").Path
$ver=Split-Path $Profile -Leaf
$manifest=Get-Content "$Profile/$ver.json" -Raw|ConvertFrom-Json
$game=Get-ChildItem "$Profile/.fabric/remappedJars/minecraft-1.21.1-*/client-intermediary.jar" | Sort-Object LastWriteTime -Descending |Select-Object -First 1
if(!$game){throw "Launch MC Fabric 1.21.1 with Fabric API first"}
$dir=New-Item -ItemType Directory -Force $Cache
$Cache=$dir.FullName
function FetchDependency([string]$File,[string]$Url,[string]$Hash) {
 if(!(Test-Path $File)){Invoke-WebRequest $Url -OutFile $File}
 if((Get-FileHash $File).Hash -ne $Hash){throw "Dependency hash mismatch: $File"}
}
Push-Location $Cache
try{
FetchDependency yarn.jar 'https://maven.fabricmc.net/net/fabricmc/yarn/1.21.1+build.3/yarn-1.21.1+build.3-v2.jar' '4EC570889585CB958B7D3C9DD94CE4064B16AB797DFFEC152BC8486C59A4010B'
FetchDependency tiny.jar 'https://maven.fabricmc.net/net/fabricmc/tiny-remapper/0.10.4/tiny-remapper-0.10.4-fat.jar' 'AFF82C3E052D031BE8CBA33F97A5E4D1B0098F6A9E942F4457706F751B4032B2'
if(!(Test-Path named.jar)){
 & "$Jdk/bin/jar.exe" xf yarn.jar mappings/mappings.tiny
 New-Item -ItemType Directory -Force merge|Out-Null
 Push-Location merge
 try{
 & "$Jdk/bin/jar.exe" xf $game.FullName
 Get-ChildItem "$Profile/.fabric/processedMods" -Filter "*.jar" | Where-Object Name -match 'screen-api-v1|rendering-fluids|blockrenderlayer|rendering-v1|lifecycle|command-api-v2|entity-events|events-interaction|api-base|item-group|key-binding|networking-api-v1|object-builder|particles|resource-loader|rendering-data'|ForEach-Object {& "$Jdk/bin/jar.exe" xf $_.FullName}
 }finally{Pop-Location}
 & "$Jdk/bin/jar.exe" cf deps.jar -C merge net -C merge com
 & "$Jdk/bin/java.exe" -Xmx2g -jar tiny.jar deps.jar named.jar mappings/mappings.tiny intermediary named --ignoreConflicts
 if($LASTEXITCODE){throw 'mapping dependencies failed'}
}
$paths=foreach($entry in $manifest.libraries){
 $p=$entry.name.Split(':')
 if($p.Length -ne 3){continue}
 $path="$Libraries/"+$p[0].Replace('.','/')+"/"+$p[1]+"/"+$p[2]+"/"+$p[1]+"-"+$p[2]+".jar"
 if(Test-Path $path){$path}
}
$cp=(@("$Cache/named.jar")+$paths) -join ';'
$out=New-Item -ItemType Directory -Force "$Cache/classes-$([Guid]::NewGuid().ToString('N'))"
$files=@(Get-ChildItem "$root/Fabric/*.java"|ForEach-Object FullName)
if($TestSource){$files+=$TestSource}
& "$Jdk/bin/javac.exe" -encoding UTF-8 -proc:none --release 21 -cp $cp -d $out.FullName $files
if($LASTEXITCODE){throw "Java compilation failed"}
Copy-Item "$root/Fabric/fabric.mod.json" $out.FullName
if(Test-Path "$root/Fabric/assets"){Copy-Item "$root/Fabric/assets" $out.FullName -Recurse}
& "$Jdk/bin/jar.exe" cf local.jar -C $out.FullName .
$mapped="$Cache/mapped-$([Guid]::NewGuid().ToString('N')).jar"
& "$Jdk/bin/java.exe" -Xmx2g -jar tiny.jar local.jar $mapped mappings/mappings.tiny named intermediary named.jar --ignoreConflicts
if($LASTEXITCODE){throw "remap failed"}
New-Item -ItemType Directory "$root/bin" -Force |Out-Null
$dest=if($TestSource){"$Cache/test.jar"}else{"$root/bin/wbmc-1.2.3-beta.jar"}
if(!$TestSource -and ((& "$Jdk/bin/jar.exe" tf $mapped) -match 'QA\.class|net/minecraft/')){throw 'Unexpected test class'}
Copy-Item $mapped $dest -Force
"Built $dest"
}finally{Pop-Location}
