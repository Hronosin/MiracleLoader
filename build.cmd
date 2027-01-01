@echo off
rem MiracleLoader build for Windows: build.cmd in cmd, .\build.cmd in PowerShell.
rem No Gradle, no Maven: javac and jar, as promised. The build itself is tools\build\Build.java,
rem the same one build.sh runs.
setlocal
cd /d "%~dp0"
call tools\find-java.cmd
if errorlevel 1 exit /b 1
"%JAVA%" tools\build\Build.java %*
if errorlevel 1 exit /b %errorlevel%
rem The native miracle (rust\, 1.52), when there's a cargo: build\miracle-cli\<target>\miracle.exe.
rem MIRACLE_NO_RUST=1 skips it; without cargo the Java tool (build\miracle.jar) is all there is.
if defined MIRACLE_NO_RUST exit /b 0
where cargo >nul 2>&1
if errorlevel 1 exit /b 0
set "HOST="
for /f "tokens=2" %%h in ('rustc -vV ^| findstr /b "host:"') do set "HOST=%%h"
if not defined HOST exit /b 0
cargo build -q --release --manifest-path rust\Cargo.toml --target %HOST% -p miracle-cli -p miracle-installer
if errorlevel 1 (
    echo the native miracle didn't build 1>&2
    exit /b 1
)
if not exist "build\miracle-cli\%HOST%" mkdir "build\miracle-cli\%HOST%"
copy /y "rust\target\%HOST%\release\miracle.exe" "build\miracle-cli\%HOST%\miracle.exe" >nul
echo ==^> native miracle: build\miracle-cli\%HOST%\miracle.exe
if not exist "build\installer\%HOST%" mkdir "build\installer\%HOST%"
copy /y "rust\target\%HOST%\release\miracle-hub.exe" "build\installer\%HOST%\miracle-hub.exe" >nul
copy /y "rust\target\%HOST%\release\miracle-hub.exe" "build\installer\%HOST%\miracle-installer.exe" >nul
echo ==^> Sacerdos Miraculi (Miracle Hub): build\installer\%HOST%\miracle-hub.exe
exit /b 0
