@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.  See the NOTICE file
@REM distributed with this work for additional information
@REM regarding copyright ownership.  The ASF licenses this file
@REM to you under the Apache License, Version 2.0 (the
@REM "License"); you may not use this file except in compliance
@REM with the License.  You may obtain a copy of the License at
@REM
@REM    https://www.apache.org/licenses/LICENSE-2.0
@REM
@REM Unless required by applicable law or agreed to in writing,
@REM software distributed under the License is distributed on an
@REM "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
@REM KIND, either express or implied.  See the License for the
@REM specific language governing permissions and limitations
@REM under the License.
@REM ----------------------------------------------------------------------------

@REM ----------------------------------------------------------------------------
@REM Apache Maven Wrapper startup batch script, version 3.2.0
@REM ----------------------------------------------------------------------------

@IF "%__MVNW_ARG0_NAME__%"=="" (SET __MVNW_ARG0_NAME__=%~nx0)
@SET __MVNW_CMD__=
@SET __MVNW_ERROR__=
@SET __MVNW_PSMODULEP_SAVE=%PSModulePath%
@SET PSModulePath=
@FOR /F "usebackq tokens=1* delims==" %%A IN (`powershell -noprofile "&amp;command "$ErrorActionPreference = 'Stop' ; $ProgressPreference = 'SilentlyContinue' ; &amp; { $p=Split-Path -Parent (Resolve-Path '%~f0' -ErrorAction SilentlyContinue) ; $p=Join-Path $p '.mvn\wrapper\maven-wrapper.jar' ; if (Test-Path $p) { Write-Output 'TRUE'} else { Write-Output 'FALSE' }" 2>&amp;1"`) DO (
    IF "%%A"=="TRUE" GOTO :mvnj
    SET __MVNW_ERROR__=%%B
)
@IF NOT EXIST "%HOME% GOTO :mvnnerror
@ECHO Missing maven-wrapper.jar not found. Run with Maven from a checkout
@GOTO :EOF

:mvnj
@SET "JAVACMD=%JAVA_HOME%\bin\java.exe"
@IF EXIST "%JAVACMD%" GOTO :java_ok
@ECHO WARNING: JAVA_HOME is not set correctly.
@SET JAVACMD=java
@WHERE java >nul 2>&1 || GOTO :nojava
:java_ok
@SET WRAPPER_JAR="%~dp0.mvn\wrapper\maven-wrapper.jar"
@"%JAVACMD%" %MAVEN_OPTS% -classpath %WRAPPER_JAR% "-Dmaven.multiModuleProjectDirectory="%~dp0"" "-Dmaven.home=%~dp0.mvn\wrapper" org.apache.maven.wrapper.MavenWrapperMain %*
@GOTO :EOF

:nojava
@ECHO ERROR: You don't have Java in your PATH and JAVA_HOME is not set. Please install Java 17+ and add it to PATH.
@GOTO :EOF

:mvnnerror
@ECHO ERROR: %__MVNW_ERROR__
@GOTO :EOF
