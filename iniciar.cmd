@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "binJdk="
if exist "%JAVA_HOME%\bin\javac.exe" set "binJdk=%JAVA_HOME%\bin\"
if not defined binJdk (
    for /d %%J in ("%ProgramFiles%\Java\jdk*") do (
        if exist "%%~fJ\bin\javac.exe" set "binJdk=%%~fJ\bin\"
    )
)
if not defined binJdk (
    where javac >nul 2>&1
    if errorlevel 1 (
        echo JDK nao encontrado. Configure JAVA_HOME ou adicione o JDK ao PATH.
        exit /b 1
    )
)

set "saida=compilacao"
set "fontes=src\bo\*.java src\dao\*.java src\view\*.java src\vo\*.java"
if not exist "%saida%" mkdir "%saida%" || exit /b 1
if /i "%~1"=="testar" goto testar

where npm.cmd >nul 2>&1
if errorlevel 1 (
    echo npm nao encontrado. Instale o Node.js 24 com npm.
    exit /b 1
)
if not exist "frontend\node_modules\.bin\vite.cmd" (
    call npm.cmd --prefix frontend ci --no-audit --no-fund
    if errorlevel 1 exit /b 1
)
call npm.cmd --prefix frontend run build
if errorlevel 1 exit /b 1

where cloudflared.exe >nul 2>&1
if errorlevel 1 (
    for /d %%P in ("%LOCALAPPDATA%\Microsoft\WinGet\Packages\Cloudflare.cloudflared_*") do (
        if exist "%%~fP\cloudflared.exe" set "PATH=%%~fP;%PATH%"
    )
)

"%binJdk%javac.exe" -encoding UTF-8 -d "%saida%" %fontes%
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -cp "%saida%" view.ServidorLocal --whatsapp --tunel
exit /b %errorlevel%

:testar
set "junit=lib\junit-platform-console-standalone-1.11.4.jar"
"%binJdk%javac.exe" -encoding UTF-8 -d "%saida%" -cp "%junit%" %fontes% test\CadastroWhatsAppTeste.java test\TunelSiteTeste.java test\AcessoWhatsAppTeste.java test\AceiteWebTeste.java test\bo\*.java test\dao\*.java
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -jar "%junit%" execute --class-path "%saida%" --select-package bo --select-package dao --include-classname ".*Teste" --details tree --disable-banner
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -cp "%saida%" view.CadastroWhatsAppTeste
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -cp "%saida%" view.AcessoWhatsAppTeste
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -cp "%saida%" view.AceiteWebTeste
if errorlevel 1 exit /b 1
"%binJdk%java.exe" -cp "%saida%" view.TunelSiteTeste
if errorlevel 1 exit /b 1
node --test chatbot/cadastro.test.js chatbot/receber-mensagem.test.js chatbot/sessao-whatsapp.test.js chatbot/avisos-whatsapp.test.js
exit /b %errorlevel%
