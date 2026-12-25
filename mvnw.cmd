@REM ----------------------------------------------------------------------------
@REM Maven Wrapper for EquipFlow
@REM ----------------------------------------------------------------------------

@IF "%DEBUG%" == "" @ECHO OFF
@SETLOCAL EnableDelayedExpansion EnableExtensions

SET "DIRNAME=%~dp0"
IF "%DIRNAME%" == "" SET "DIRNAME=."
SET "MAVEN_PROJECTBASEDIR=%DIRNAME%"

@REM Find maven distribution
SET "DIST_DIR=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.6-bin"
IF EXIST "%DIST_DIR%" (
    FOR /D %%D IN ("%DIST_DIR%\*") DO (
        IF EXIST "%%D\apache-maven-3.9.6\bin\mvn.cmd" (
            SET "MVN_CMD=%%D\apache-maven-3.9.6\bin\mvn.cmd"
            GOTO :RUN_MVN
        )
    )
)

:WRAPPER_FALLBACK
IF EXIST "%DIRNAME%.mvn\wrapper\maven-wrapper.jar" (
    java -Dmaven.multiModuleProjectDirectory="%MAVEN_PROJECTBASEDIR%" -cp "%DIRNAME%.mvn\wrapper\maven-wrapper.jar" org.apache.maven.wrapper.MavenWrapperMain %*
    EXIT /B %ERRORLEVEL%
)

ECHO Error: Maven wrapper could not be executed.
EXIT /B 1

:RUN_MVN
CALL "%MVN_CMD%" %*
EXIT /B %ERRORLEVEL%
