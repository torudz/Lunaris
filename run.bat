@ECHO OFF
SETLOCAL
IF EXIST "20.jar" (
    ECHO Starting server from 20.jar...
    java -server -Dfile.encoding=UTF-8 -cp "20.jar;lib\*" nro.models.server.ServerManager
) ELSE (
    ECHO ERROR: 20.jar not found!
    EXIT /B 1
)
PAUSE