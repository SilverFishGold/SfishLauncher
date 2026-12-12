@echo off
setlocal
cd /d "%~dp0"

set "JAVA=javaw"
where javaw >nul 2>nul
if errorlevel 1 set "JAVA=java"
if exist "jre\bin\javaw.exe" set "JAVA=jre\bin\javaw.exe"
if exist "jre\bin\java.exe" if not exist "jre\bin\javaw.exe" set "JAVA=jre\bin\java.exe"

start "" "%JAVA%" --module-path "lib\fx" --add-modules javafx.controls,javafx.fxml,javafx.web -cp "out" sfish.Launcher %*
