@echo off
rem 拾音 · 歌曲批量下载器（双击运行）
chcp 65001 >nul
cd /d "%~dp0"

rem 设置 python 工具环境
set "PYTHON=python"
%PYTHON% --version >nul 2>&1
if errorlevel 1 (
    echo [错误] 找不到 python，请先安装 Python 3.9+ 并勾选 Add to PATH
    pause
    exit /b 1
)

if not exist "tools\dl\pylibs\yt_dlp" (
    echo [首次运行] 正在安装 yt-dlp 下载内核...
    set "TMP=%~dp0tools\dl\_tmp"
    set "TEMP=%~dp0tools\dl\_tmp"
    %PYTHON% -m pip install --quiet --target "%~dp0tools\dl\pylibs" -i https://pypi.tuna.tsinghua.edu.cn/simple yt-dlp
    if errorlevel 1 (
        echo [错误] yt-dlp 安装失败，请检查网络后重试
        pause
        exit /b 1
    )
)

%PYTHON% download_songs.py %*
echo.
pause