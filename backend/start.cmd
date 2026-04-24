@echo off
setlocal

set "BACKEND_DIR=%~dp0"
set "REPO_ROOT=%BACKEND_DIR%.."
set "BUNDLED_MAVEN=%REPO_ROOT%\.tools\apache-maven-3.9.9\bin\mvn.cmd"

if exist "%BUNDLED_MAVEN%" (
  set "MAVEN_CMD=%BUNDLED_MAVEN%"
) else (
  set "MAVEN_CMD=mvn"
)

echo Starting backend from %BACKEND_DIR%
echo Using Maven: %MAVEN_CMD%

pushd "%BACKEND_DIR%"
call "%MAVEN_CMD%" spring-boot:run %*
set "EXIT_CODE=%ERRORLEVEL%"
popd

exit /b %EXIT_CODE%
