@echo off
setlocal
cd /d "%~dp0"
if exist "..\.re-build\jdk-21.0.13.1+2\bin\javac.exe" (
    for %%D in ("..\.re-build\jdk-21.0.13.1+2") do set "JAVA_HOME=%%~fD"
)
call gradlew.bat build
if errorlevel 1 exit /b 1
echo Mod compilado em build\libs.
endlocal
