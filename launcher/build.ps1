# Builds home.apk with only the Android SDK and a JDK (no Gradle).
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$bt = "$sdk\build-tools\34.0.0"
$jar = "$sdk\platforms\android-34\android.jar"
$out = Join-Path $PSScriptRoot 'build'
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory "$out\gen", "$out\classes", "$out\dex" | Out-Null

& "$bt\aapt2.exe" compile --dir "$PSScriptRoot\res" -o "$out\res.zip"
& "$bt\aapt2.exe" link -I $jar --manifest "$PSScriptRoot\AndroidManifest.xml" --java "$out\gen" -o "$out\base.apk" "$out\res.zip"

$sources = (Get-ChildItem "$PSScriptRoot\src", "$out\gen" -Recurse -Filter *.java).FullName
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 --release 11 -Xlint:-options -classpath $jar -d "$out\classes" $sources
& "$env:JAVA_HOME\bin\jar.exe" cf "$out\classes.jar" -C "$out\classes" .
& "$bt\d8.bat" --release --min-api 33 --lib $jar --output "$out\dex" "$out\classes.jar"
& "$env:JAVA_HOME\bin\jar.exe" uf "$out\base.apk" -C "$out\dex" classes.dex

& "$bt\zipalign.exe" -f 4 "$out\base.apk" "$PSScriptRoot\home.apk"
& "$bt\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-pass pass:android --v4-signing-enabled false "$PSScriptRoot\home.apk"
& "$bt\apksigner.bat" verify "$PSScriptRoot\home.apk"
"Built $PSScriptRoot\home.apk ($([math]::Round((Get-Item "$PSScriptRoot\home.apk").Length / 1KB)) KB)"
