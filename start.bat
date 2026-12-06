@echo off
rem 本文件必须以 GBK/ANSI 编码保存。改成 UTF-8 后中文会乱码，部分行还会被 cmd 截断。
cd /d "%~dp0"

echo ============================================
echo   会议室预约系统 - 后端服务
echo ============================================
echo.

where java >nul 2>nul
if errorlevel 1 goto nojava

echo Java 版本:
java -version 2>&1 | findstr /i "version"
echo.

if not exist "target\meeting-room-booking-backend-1.0.0.jar" goto nojar

netstat -ano | findstr ":3000" | findstr "LISTENING" >nul
if not errorlevel 1 goto portbusy

echo 正在启动，看到 Started MeetingRoomBookingApplication 即表示就绪。
echo 健康检查地址: http://127.0.0.1:3000/api/health
echo 小程序需确认 miniprogram/config.js 的 baseUrl 与此一致。
echo 按 Ctrl+C 或关闭本窗口即可停止服务。
echo --------------------------------------------

java -jar target\meeting-room-booking-backend-1.0.0.jar

echo.
echo 服务已退出，退出码 = %ERRORLEVEL%
echo 如果上面有 ERROR 日志，请把它连同这一段一起保存下来排查。
pause
exit /b 0

:nojava
echo [错误] 未找到 java 命令。
echo        请先安装 JDK 17，并把它的 bin 目录加入系统 PATH。
echo        安装后重开一个命令行窗口，输入 java -version 能看到版本号即成功。
echo.
pause
exit /b 1

:nojar
echo [错误] 未找到 target\meeting-room-booking-backend-1.0.0.jar
echo        首次运行或改过代码后，需要先在这个目录执行:
echo            mvn -DskipTests package
echo.
pause
exit /b 1

:portbusy
echo [警告] 端口 3000 已被占用，可能已经有一个实例在运行:
netstat -ano | findstr ":3000" | findstr "LISTENING"
echo.
echo        继续启动会因端口冲突失败。
echo        要么直接使用已运行的那个服务，要么先在任务管理器结束它，
echo        或在本窗口执行: taskkill /PID 进程号 /F
echo.
pause
exit /b 1
