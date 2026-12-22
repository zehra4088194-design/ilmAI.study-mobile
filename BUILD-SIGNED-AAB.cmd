@echo off
setlocal
call "%~dp0build-study.bat" -Signed -BundleOnly %*
exit /b %ERRORLEVEL%
