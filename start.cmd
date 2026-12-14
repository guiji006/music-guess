@echo off
setlocal
cd /d "%~dp0"

set "JAVA_OK="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_OK=1"

if not defined JAVA_OK if exist "C:\Program Files\Microsoft\jdk-25.0.5.103-hotspot\bin\java.exe" (
    set "JAVA_HOME=C:\Program Files\Microsoft\jdk-25.0.5.103-hotspot"
    set "JAVA_OK=1"
)

if not defined JAVA_OK (
    where java >nul 2>nul
    if not errorlevel 1 (
        java -version >nul 2>nul
        if not errorlevel 1 set "JAVA_OK=1"
    )
)

if not defined JAVA_OK (
    echo [ERROR] Java not found. Please install JDK 17 or newer:
    echo         https://learn.microsoft.com/java/openjdk/download
    pause
    exit /b 1
)

if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"

echo.
echo ============================================================
echo   Music Guess is starting (first run may take minutes)...
echo   When you see "Started GuessSongApplication", open the
echo   http://... address printed in the log below.
echo   On your phone, open the "http://YOUR-PC-IP:8080" line
echo   printed in the log (same LAN required).
echo ============================================================
echo.

set "MVN_CMD=%~dp0mvnw.cmd"
if exist "%~dp0tools\apache-maven-3.9.16\bin\mvn.cmd" set "MVN_CMD=%~dp0tools\apache-maven-3.9.16\bin\mvn.cmd"

call "%MVN_CMD%" -f "%~dp0pom.xml" spring-boot:run
if errorlevel 1 (
    echo.
    echo [ERROR] Failed to start. Please check the messages above.
    pause
)
