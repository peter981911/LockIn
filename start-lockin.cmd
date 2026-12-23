@echo off
title LockIn — Phone Sync Server
cd /d "%~dp0app"
node server.mjs --lan
pause
