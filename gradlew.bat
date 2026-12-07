@echo off
setlocal
set VERSION=8.5
if not defined GRADLE_USER_HOME set GRADLE_USER_HOME=%USERPROFILE%\.gradle
set DIST=%GRADLE_USER_HOME%\jarvis-gradle\gradle-%VERSION%
set ZIP=%GRADLE_USER_HOME%\jarvis-gradle\gradle-%VERSION%-bin.zip
if not exist "%DIST%\bin\gradle.bat" (
  if not exist "%GRADLE_USER_HOME%\jarvis-gradle" mkdir "%GRADLE_USER_HOME%\jarvis-gradle"
  if not exist "%ZIP%" powershell -NoProfile -ExecutionPolicy Bypass -Command "Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-%VERSION%-bin.zip' -OutFile '%ZIP%'"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Force '%ZIP%' '%GRADLE_USER_HOME%\jarvis-gradle'"
)
call "%DIST%\bin\gradle.bat" %*
