# ЛР8: запуск приймальних тестів проти кожної з 6 збірок. Результати: outputs\build_N.txt, outputs\independence_*.txt
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.5.11-hotspot"
$mvn = "C:\Users\Kertes\tools\apache-maven-3.9.9\bin\mvn.cmd"
Set-Location $PSScriptRoot
$env:JAVA_TOOL_OPTIONS = "-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
$enc = New-Object System.Text.UTF8Encoding $false
New-Item -ItemType Directory -Force outputs | Out-Null
function Run($name, $extra) {
  $a = @("-B", "-ntp", "-Dstyle.color=never") + $extra + @("clean", "test")
  $o = & $mvn @a 2>&1 | ForEach-Object { "$_" } |
       Where-Object { $_ -match "^\[(ERROR|INFO)\] (Tests run:|BUILD|Running)|^\[ERROR\] ua\.duikt|^\[ERROR\]   Trial|^org\.opentest4j|^java\.lang\.|^\[INFO\] Building" -and $_ -notmatch "Time elapsed.*-- in" }
  [IO.File]::WriteAllLines("$PWD\outputs\$name.txt", $o, $enc)
  "== $name =="; $o | Where-Object { $_ -match "Tests run:|BUILD" } | Select-Object -Last 2
}
foreach ($n in 1..6) { Run "build_$n" @("-Dbuild=$n") }
# незалежність від часового поясу комп'ютера й порядку запуску (збірка 4)
foreach ($tz in "Europe/Kyiv", "UTC", "Asia/Tokyo", "America/New_York") {
  Run ("independence_tz_" + ($tz -replace "/", "_")) @("-Dbuild=4", "-Djvm.tz=$tz")
}
foreach ($i in 1..3) {
  Run "independence_random_order_$i" @("-Dbuild=4", '-Djunit.jupiter.testmethod.order.default=org.junit.jupiter.api.MethodOrderer$Random')
}
