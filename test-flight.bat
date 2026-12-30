@echo off
setlocal enabledelayedexpansion

cd /d "%~dp0"

if exist ".env" (
    for /f "usebackq tokens=1,* delims==" %%A in (".env") do (
        set "line=%%A"
        if not "!line!"=="" if not "!line:~0,1!"=="#" (
            set "val=%%B"
            if defined val (
                if "!val:~0,1!"=="^"" if "!val:~-1!"=="^"" set "val=!val:~1,-1!"
            )
            set "%%A=!val!"
        )
    )
)

echo Starting :hrms:bootRun (profile: dev)...
call gradlew.bat :hrms:bootRun --args="--spring.profiles.active=dev"
