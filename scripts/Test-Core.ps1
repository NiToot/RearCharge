param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$sourceRoot = Join-Path $projectRoot 'android/app/src/main/java/com/tgwgroup/MiRearScreenSwitcher'
$output = Join-Path $projectRoot 'build/core-tests'
New-Item -ItemType Directory -Force $output | Out-Null
$exeSuffix = if ([Environment]::OSVersion.Platform -eq [PlatformID]::Win32NT) { '.exe' } else { '' }
$javac = if ($JavaHome) { Join-Path $JavaHome "bin/javac$exeSuffix" } else { 'javac' }
$java = if ($JavaHome) { Join-Path $JavaHome "bin/java$exeSuffix" } else { 'java' }
$sources = @('CommandRunner.java', 'TaskSnapshot.java', 'PhysicalDisplayId.java', 'RearAnimationManager.java', 'TaskServiceClient.java', 'LiquidMotion.java', 'LiquidSurface.java', 'RearChargeReadings.java', 'RearChargeSettings.java', 'RearChargeSession.java') | ForEach-Object { Join-Path $sourceRoot $_ }
$sources += Join-Path $sourceRoot 'TemperatureAlert.java'
$sources += Join-Path $sourceRoot 'ControlRouter.java'
$sources += Join-Path $sourceRoot 'RearChargeLaunchWindow.java'
$sources += Join-Path $sourceRoot 'RearChargeDisplayControls.java'
$sources += Join-Path $sourceRoot 'RearCountdownStore.java'
$sources += Join-Path $sourceRoot 'RearPanelPreferences.java'
$sources += Join-Path $sourceRoot 'RearChargeMotion.java'
$sources += Join-Path $sourceRoot 'RearChargeChart.java'
$sources += Join-Path $sourceRoot 'RearCameraRingStyle.java'
$sources += Join-Path $sourceRoot 'RearCameraRingGeometry.java'
$sources += Join-Path $sourceRoot 'RearAlignmentDraft.java'
$sources += Join-Path $sourceRoot 'RearAlignmentLayout.java'
$sources += Join-Path $projectRoot 'android/rear-api/java/com/tgwgroup/rearcharge/bridge/RearEditorGestureFlags.java'
$sources += Join-Path $projectRoot 'android/rear-api/java/com/tgwgroup/rearcharge/bridge/RearModuleProtocol.java'
$sources += Join-Path $sourceRoot 'RearAlignmentState.java'
$sources += Join-Path $sourceRoot 'SupportCodeWrite.java'
$sources += Get-ChildItem (Join-Path $projectRoot 'tests/android-stubs') -Filter '*.java' -Recurse | ForEach-Object FullName
$sources += Get-ChildItem (Join-Path $projectRoot 'tests') -Filter '*Test.java' | ForEach-Object FullName
& $javac -encoding UTF-8 --release 11 -d $output $sources
if ($LASTEXITCODE -ne 0) { throw 'Core regression compilation failed' }
& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.CoreRegressionTest
if ($LASTEXITCODE -ne 0) { throw 'Core regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.ConnectionRegressionTest
if ($LASTEXITCODE -ne 0) { throw 'Connection lifecycle tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.ControlRouterTest
if ($LASTEXITCODE -ne 0) { throw 'Rear control routing tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.LiquidRegressionTest
if ($LASTEXITCODE -ne 0) { throw 'Liquid regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeRegressionTest
if ($LASTEXITCODE -ne 0) { throw 'Rear charge regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearCameraRingStyleTest
if ($LASTEXITCODE -ne 0) { throw 'Camera ring style regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearAlignmentDraftTest
if ($LASTEXITCODE -ne 0) { throw 'Rear alignment draft tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearAlignmentStateTest
if ($LASTEXITCODE -ne 0) { throw 'Rear alignment lifecycle tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeSessionTest
if ($LASTEXITCODE -ne 0) { throw 'Charge session regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeDeviceRegressionTest
if ($LASTEXITCODE -ne 0) { throw 'Device-report regression tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.TemperatureAlertTest
if ($LASTEXITCODE -ne 0) { throw 'Temperature-alert tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeLaunchWindowTest
if ($LASTEXITCODE -ne 0) { throw 'Rear launch/recovery tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeDisplayControlsTest
if ($LASTEXITCODE -ne 0) { throw 'Rear display control tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearPanelPreferencesTest
if ($LASTEXITCODE -ne 0) { throw 'Rear panel persistence tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeMotionTest
if ($LASTEXITCODE -ne 0) { throw 'Logo motion tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeChartTest
if ($LASTEXITCODE -ne 0) { throw 'Adaptive chart tests failed' }

& $java -cp $output com.tgwgroup.MiRearScreenSwitcher.RearChargeTaskTest
if ($LASTEXITCODE -ne 0) { throw 'Rear task identity tests failed' }
