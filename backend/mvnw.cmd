@echo off
setlocal
set MAVEN_PROJECTBASEDIR=%~dp0.
if not "%MAVEN_PROJECTBASEDIR%"=="" cd /d "%MAVEN_PROJECTBASEDIR%"
set WRAPPER_JAR=%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.jar
if not exist "%WRAPPER_JAR%" (
  echo Maven wrapper JAR is missing: %WRAPPER_JAR%
  exit /b 1
)
java %MAVEN_OPTS% "-Dmaven.multiModuleProjectDirectory=%MAVEN_PROJECTBASEDIR%" -classpath "%WRAPPER_JAR%" org.apache.maven.wrapper.MavenWrapperMain %*
set "WRAPPER_EXIT_CODE=%ERRORLEVEL%"
endlocal & exit /b %WRAPPER_EXIT_CODE%
