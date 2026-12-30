@echo off
setlocal
cd /d "%~dp0"
set "BIND=127.0.0.1"
if /i "%~1"=="lan" set "BIND=0.0.0.0"
echo Open http://127.0.0.1:8080/play after the server starts.
if "%BIND%"=="0.0.0.0" echo LAN mode. Use the computer's LAN address instead of 127.0.0.1.
java -Dushu.bind=%BIND% -cp "multiplayer-server.jar;lib/*" ru.eljah.ushu.LocalGame
if errorlevel 1 pause
