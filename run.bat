@ECHO OFF
SETLOCAL
IF EXIST "dist\NgocRongOnline.jar" (
    ECHO Starting server from dist\NgocRongOnline.jar...
    java -server -Dfile.encoding=UTF-8 -cp "dist\lib\*;dist\NgocRongOnline.jar" nro.models.server.ServerManager
) ELSE IF EXIST "20.jar" (
    ECHO Starting fallback 20.jar...
    java -server -Dfile.encoding=UTF-8 -jar 20.jar
) ELSE (
    ECHO ERROR: No build found. Build IntelliJ/Ant first, or copy dist\NgocRongOnline.jar and dist\lib.
    EXIT /B 1
)
PAUSE