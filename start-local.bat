@echo off
rem Starts 3 nodes on this machine (ids 0, 1, 2 from 'nodes' in config.properties).
rem Usage: start-local.bat            (build first with: mvn clean package)
rem Each node opens in its own window. Stop a node with Ctrl+C in its window so it saves
rem data\node-<id>.json; closing the window with X skips the save.
setlocal
cd /d "%~dp0"

set JAR=target\kv-store.jar
if not defined NODE_COUNT set NODE_COUNT=3

if not exist "%JAR%" (
    echo %JAR% not found. Build it first: mvn clean package
    exit /b 1
)

set /a LAST=%NODE_COUNT%-1
for /l %%i in (0,1,%LAST%) do (
    start "kv-node-%%i" java -jar "%JAR%" --id %%i %*
)

echo Started %NODE_COUNT% nodes in separate windows.
endlocal
