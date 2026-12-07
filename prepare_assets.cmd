@echo off
setlocal EnableExtensions DisableDelayedExpansion
chcp 65001 >nul 2>nul
pushd "%~dp0"
if errorlevel 1 goto bad_directory
where.exe py.exe >nul 2>nul
if errorlevel 1 goto python
py.exe -3 --version
if errorlevel 1 goto python
py.exe -3 -u "%CD%\tools\prepare_assets.py"
set "RESULT=%ERRORLEVEL%"
goto finish
:python
where.exe python.exe >nul 2>nul
if errorlevel 1 goto missing_python
python.exe -u "%CD%\tools\prepare_assets.py"
set "RESULT=%ERRORLEVEL%"
goto finish
:missing_python
echo ERROR: No working Python 3 interpreter found.
set "RESULT=1"
:finish
echo Exit code: %RESULT%
popd
pause
endlocal & exit /b %RESULT%
:bad_directory
echo ERROR: Cannot open project directory.
pause
endlocal & exit /b 1
