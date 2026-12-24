@echo off
rem Builds Lifemino on Windows. Double-click it, or in the project folder:  setup.bat
rem Everything it does is in scripts\Setup.java, once for every system.
setlocal
cd /d "%~dp0"
set "JAVA="
if defined JAVA_HOME call :try "%JAVA_HOME%\bin\java.exe"
call :try "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe"
call :try "%LOCALAPPDATA%\Programs\Android Studio\jbr\bin\java.exe"
for /d %%d in ("%ProgramFiles%\Eclipse Adoptium\*" "%ProgramFiles%\Java\*" "%ProgramFiles%\Microsoft\jdk*") do call :try "%%~d\bin\java.exe"
for /f "delims=" %%j in ('where java 2^>nul') do call :try "%%~j"
if not defined JAVA (
  echo Java 17 or newer was not found.
  echo The easiest way: install Android Studio from https://developer.android.com/studio, then start setup.bat again.
  pause
  exit /b 1
)
"%JAVA%" scripts\Setup.java %*
set "RESULT=%ERRORLEVEL%"
if "%~1"=="" pause
exit /b %RESULT%

:try
if defined JAVA exit /b 0
if not exist "%~1" exit /b 0
rem Class file version 61 is Java 17.
"%~1" -XshowSettings:properties -version 2>&1 | findstr /r /c:"java.class.version = 6[1-9]" /c:"java.class.version = [7-9][0-9]" >nul && set "JAVA=%~1"
exit /b 0
