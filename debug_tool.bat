@echo off
chcp 65001 >nul
set ADB="%LOCALAPPDATA%\Microsoft\WinGet\Packages\Genymobile.scrcpy_Microsoft.Winget.Source_8wekyb3d8bbwe\scrcpy-win64-v3.3.3\adb.exe"
set PKG=cn.heavenlybook.app

echo ╔══════════════════════════════════════╗
echo ║       MCU 调试平台 — 调试工具箱      ║
echo ╚══════════════════════════════════════╝
echo.
echo [1] 截图 → debug_screen.png
echo [2] UI 树转储 → debug_ui.xml
echo [3] 启动 app
echo [4] 清空 app 数据 + 重启
echo [5] 实时日志（过滤 app）
echo [6] 启动模拟器服务端（Port 8500）
echo [7] 停止模拟器服务端
echo [8] 错误日志（只显示 Crash/Error）
echo [9] 截屏 + UI 树 + 错误日志 一次抓取
echo.
set /p CHOICE="请输入选项: "

if "%CHOICE%"=="1" goto screenshot
if "%CHOICE%"=="2" goto uidump
if "%CHOICE%"=="3" goto launch
if "%CHOICE%"=="4" goto wipe
if "%CHOICE%"=="5" goto logcat
if "%CHOICE%"=="6" goto startserver
if "%CHOICE%"=="7" goto stopserver
if "%CHOICE%"=="8" goto errors
if "%CHOICE%"=="9" goto allinone
goto done

:screenshot
%ADB% shell screencap /sdcard/debug_screen.png
%ADB% pull /sdcard/debug_screen.png
echo ✅ 已保存 debug_screen.png
goto done

:uidump
%ADB% shell uiautomator dump /sdcard/debug_ui.xml
%ADB% pull /sdcard/debug_ui.xml
echo ✅ 已保存 debug_ui.xml
goto done

:launch
%ADB% shell am start -n %PKG%/.MainActivity
echo ✅ app 已启动
goto done

:wipe
%ADB% shell pm clear %PKG%
%ADB% shell am start -n %PKG%/.MainActivity
echo ✅ 数据已清空，app 已重启
goto done

:logcat
echo 实时日志（Ctrl+C 退出）...
%ADB% logcat -v time | findstr "%PKG%"
goto done

:startserver
%ADB% shell am start-foreground-service -n %PKG%/mcu.server.DeviceSimulatorService --ei port 8500 --es protocol heater
echo ✅ 服务端已启动（heater, port 8500）
goto done

:stopserver
%ADB% shell am stopservice -n %PKG%/mcu.server.DeviceSimulatorService
echo ✅ 服务端已停止
goto done

:errors
%ADB% logcat -d -v time *:E | findstr "%PKG%"
goto done

:allinone
echo 截屏 + UI 树 + 最近错误日志 ...
%ADB% shell screencap /sdcard/debug_screen.png
%ADB% pull /sdcard/debug_screen.png
%ADB% shell uiautomator dump /sdcard/debug_ui.xml
%ADB% pull /sdcard/debug_ui.xml
%ADB% logcat -d -v time *:E | findstr "%PKG%" > debug_errors.txt
echo ✅ 已保存:
echo   - debug_screen.png
echo   - debug_ui.xml
echo   - debug_errors.txt
goto done

:done
echo.
echo 按任意键退出...
pause >nul
exit /b
