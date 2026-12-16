@echo off
rem Quick local run: in-memory H2 database plus demo accounts.
rem Data is wiped when the app stops. Local use only - never for deployment.
rem For the real demo, use MySQL: mvnw.cmd spring-boot:run (see README).
cd /d "%~dp0"
call mvnw.cmd spring-boot:run -Plocal-h2 "-Dspring-boot.run.profiles=h2" "-Dspring-boot.run.jvmArguments=-DSEED_DEMO_USERS=true"
if errorlevel 1 pause
