param(
    [string[]]$Tasks=@('testDebugUnitTest','assembleDebug')
)
$ErrorActionPreference='Stop'
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-21.0.13.9-hotspot'
$env:GRADLE_USER_HOME='D:\gradle_home'
$env:ANDROID_AVD_HOME='D:\android_avd'
$project=Split-Path $PSScriptRoot -Parent
$fallback=(Join-Path $project 'gradle.properties').Replace('\','/')
$env:JAVA_TOOL_OPTIONS="-Dhttps.protocols=TLSv1.2 -Dorg.gradle.internal.http.connectionTimeout=20000 -Dorg.gradle.internal.http.socketTimeout=20000 -Djava.net.preferIPv4Stack=true -Djdk.net.unixdomain.tmpdir=$fallback"
$gradle='D:\gradle_home\manual\gradle-9.6.0\bin\gradle.bat'
if (!(Test-Path $gradle)) { $gradle=Join-Path $project 'gradlew.bat' }
& $gradle -p $project --no-daemon --max-workers=2 --info @Tasks
if ($LASTEXITCODE -ne 0) { throw "Gradle exited $LASTEXITCODE" }
