@echo off
rem Offline checks for Charon against the pinned game jar. No server needed.
rem Same JDK25 / GAMEJAR settings as build.bat. Exit 0 = all pass.
setlocal
if "%JDK25%"=="" set JDK25=C:\Program Files\Eclipse Adoptium\jdk-25
if "%GAMEJAR%"=="" set GAMEJAR=%~dp0..\RequiemoftheDead\PZ_Jar_42.22.2-3d39148846\projectzomboid.jar
set OUT=%~dp0build\test
if not exist "%JDK25%\bin\javac.exe" (
  echo JDK 25 not found at "%JDK25%". Set JDK25 to your JDK 25 folder and run again.
  exit /b 1
)
if not exist "%GAMEJAR%" (
  echo Game jar not found at "%GAMEJAR%". Set GAMEJAR to the pinned projectzomboid.jar and run again.
  exit /b 1
)
if exist "%OUT%" rmdir /s /q "%OUT%"
mkdir "%OUT%"
rem Replaced 2026-12-06: the Java launcher on Windows does not expand a wildcard inside quotes,
rem so javac got the literal "...\*.java" and failed with "Invalid filename".
rem "%JDK25%\bin\javac" --release 25 -Xlint:all -cp "%GAMEJAR%" -d "%OUT%" "%~dp0src\rftd\charon\*.java" "%~dp0test\rftd\charon\*.java" || exit /b 1
rem Sources are passed unquoted and repo-relative (no spaces) so the launcher expands them.
rem setlocal restores the caller's current directory when this script ends.
cd /d "%~dp0"
"%JDK25%\bin\javac" --release 25 -Xlint:all -cp "%GAMEJAR%" -d "%OUT%" src\rftd\charon\*.java test\rftd\charon\*.java || exit /b 1
"%JDK25%\bin\java" -cp "%OUT%;%GAMEJAR%;%~dp0resources" rftd.charon.CharonChecks "%GAMEJAR%"
