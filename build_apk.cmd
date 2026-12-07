@echo off
setlocal EnableExtensions DisableDelayedExpansion
chcp 65001 >nul 2>nul
echo [Shuheng 1.1.1] Build launcher started.
pushd "%~dp0"
if errorlevel 1 goto bad_directory
echo Project: "%CD%"
if not exist "tools\build_native.py" goto missing_script
if not exist "app\build.gradle" goto missing_project
where.exe py.exe >nul 2>nul
if errorlevel 1 goto python
echo Interpreter: py.exe -3
py.exe -3 --version
if errorlevel 1 goto python
py.exe -3 -u "%CD%\tools\build_native.py" %*
set "RESULT=%ERRORLEVEL%"
goto finish
:python
where.exe python.exe >nul 2>nul
if errorlevel 1 goto missing_python
echo Interpreter: python.exe
python.exe --version
if errorlevel 1 goto missing_python
python.exe -u "%CD%\tools\build_native.py" %*
set "RESULT=%ERRORLEVEL%"
goto finish
:missing_script
echo ERROR: tools\build_native.py is missing.
goto failed
:missing_project
echo ERROR: app\build.gradle is missing.
goto failed
:missing_python
echo ERROR: No working Python 3 interpreter found.
goto failed
:failed
set "RESULT=1"
goto finish
:bad_directory
echo ERROR: Cannot open project directory.
echo Exit code: 1
pause
endlocal & exit /b 1
:finish
echo.
echo Exit code: %RESULT%
if not "%RESULT%"=="0" echo Build or check failed. Please copy the output above.
popd
pause
endlocal & exit /b %RESULT%
