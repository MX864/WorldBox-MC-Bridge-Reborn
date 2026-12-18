$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
$root=Join-Path $PSScriptRoot '../Fabric/assets/wbmc/textures'
foreach($t in @('block/acid_still','block/acid_flow','fx/alloy','fx/core')){
 $file="$root/$t.png";New-Item -ItemType Directory -Force (Split-Path $file)|Out-Null
 $width=if($t -match 'flow'){32}else{16}
 $n=if($t -match 'acid'){8}else{1}
 $image=[System.Drawing.Bitmap]::new($width,($n*$width))
 for($f=0;$f -lt $n;$f++){for($y=0;$y -lt $width;$y++){for($x=0;$x -lt $width;$x++){
   $a=255;$r=255;$g=255;$b=255
   if($t -match 'acid'){
    $phase=$f*[Math]::PI/4
    $v=[Math]::Sin(12.566*$x/$width+$phase)+[Math]::Cos(18.8496*$y/$width-$phase)+[Math]::Cos(6.283*($x+$y)/$width+$phase)
    $a=226;$g=[int](207+15*$v);$r=[int](118+29*$v);$b=[int](37+7*$v)
    if($v -gt 1.94){$r=223;$g=255;$b=121;$a=249}
   }elseif($t -match 'alloy'){
    $r=212+($x*17+$y*47)%32
    if($x -eq 0 -or $y -eq 0){$r=133}
    if($x -eq 15 -or $y -eq 15){$r=255}
    if(($x -in @(2,13)) -and ($y -in @(2,13))){$r=105}
    $g=$r;$b=$r
   }
   $image.SetPixel($x,($f*$width+$y),[Drawing.Color]::FromArgb($a,$r,$g,$b))
 }}}
 $image.Save($file,[Drawing.Imaging.ImageFormat]::Png);$image.Dispose()
 if($n -gt 1){'{"animation":{"frametime":3,"interpolate":true}}'|Set-Content "$file.mcmeta" -Encoding ascii}
}
