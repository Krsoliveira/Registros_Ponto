@echo off
REM Sobe a app com SQL Server + Windows Auth (DLL em lib\auth)
cd /d "%~dp0"
call mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=sqlserver" "-Dspring-boot.run.jvmArguments=-Djava.library.path=lib/auth"
