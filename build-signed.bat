@echo off
call "%~dp0build-study.bat" -Signed %*
exit /b %ERRORLEVEL%
