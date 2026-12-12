@echo off
setlocal
cd /d "%~dp0"

where javac >nul 2>nul
if errorlevel 1 (
    echo [SFish] javac not found. Install JDK 21+ and add it to PATH.
    pause
    exit /b 1
)

if not exist "out" mkdir "out"

echo [1/3] Compiling Java sources...
javac -encoding UTF-8 -d "out" --module-path "lib\fx" --add-modules javafx.controls,javafx.fxml,javafx.web -sourcepath "src" "src\sfish\Launcher.java" "src\sfish\SfCli.java"
if errorlevel 1 (
    echo [SFish] Compile failed.
    pause
    exit /b 1
)

echo [2/3] Copying resources...
copy /Y "resources\sfish.css" "out\sfish.css" >nul
copy /Y "resources\sfish.png" "out\sfish.png" >nul

echo [3/3] Packaging SFish.jar...
jar --create --file "SFish.jar" --main-class sfish.Launcher -C "out" .
if errorlevel 1 (
    echo [SFish] Packaging failed.
    pause
    exit /b 1
)

echo Done. Run run.bat to start SFish, or SFish.exe for the packaged build.
pause
