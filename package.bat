@echo off
setlocal
cd /d "%~dp0"

where javac >nul 2>nul
if errorlevel 1 (
    echo [SFish] javac not found. Install JDK 21+ and add it to PATH.
    pause
    exit /b 1
)

echo [1/4] Compiling modular sources...
if exist "out-mod" rmdir /s /q "out-mod"
javac -encoding UTF-8 -d "out-mod" --module-path "lib\fx" -sourcepath "src" "src\sfish\module-info.java" "src\sfish\Launcher.java" "src\sfish\SfCli.java"
if errorlevel 1 (
    echo [SFish] Compile failed.
    pause
    exit /b 1
)

echo [2/4] Copying resources...
copy /Y "resources\sfish.css" "out-mod\sfish.css" >nul
copy /Y "resources\sfish.png" "out-mod\sfish.png" >nul
if exist "resources\bundled" (
    xcopy "resources\bundled" "out-mod\bundled" /E /I /Y >nul
    if errorlevel 1 (
        echo [SFish] Bundled resources copy failed.
        pause
        exit /b 1
    )
)

echo [3/4] Packaging module...
if exist "dist-input-mod" rmdir /s /q "dist-input-mod"
mkdir "dist-input-mod"
jar --create --file "dist-input-mod\SFish.jar" --main-class sfish.Launcher -C "out-mod" .
if errorlevel 1 (
    echo [SFish] jar failed.
    pause
    exit /b 1
)

echo [4/4] Building portable app image...
if exist "dist" rmdir /s /q "dist"
jpackage --type app-image --name SFish ^
    --module-path "lib\fx;dist-input-mod" ^
    --module sfish/sfish.Launcher ^
    --add-modules jdk.crypto.ec ^
    --app-version 0.1.0 ^
    --icon "resources\sfish.ico" ^
    --dest "dist" ^
    --description "SFish Minecraft Launcher" ^
    --vendor "SFish"
if errorlevel 1 (
    echo [SFish] jpackage failed. Check that JDK 21 includes jpackage.
    pause
    exit /b 1
)

echo.
echo Done. Portable build: dist\SFish\SFish.exe
pause

