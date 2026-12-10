@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "temWinget="
where winget >nul 2>&1 && set "temWinget=1"

call :procurarJdk
if not defined temJdk (
    call :instalar "JDK 21" EclipseAdoptium.Temurin.21.JDK || (echo O JDK e necessario para rodar o projeto. & goto erro)
    call :procurarJdk
)
if not defined temJdk (
    echo O JDK foi instalado, mas este terminal ainda nao o encontrou. Feche e abra o terminal.
    goto erro
)

call :verificarComando sqlite3 "SQLite" SQLite.SQLite || goto erro
call :verificarComando npm.cmd "Node.js 24" OpenJS.NodeJS.24 || goto erro

set "saida=compilacao"
set "fontes=src\bo\*.java src\dao\*.java src\view\*.java src\vo\*.java"
if exist "%saida%" rmdir /s /q "%saida%"
mkdir "%saida%" || goto erro
if /i "%~1"=="testar" goto testar

call :procurarChrome
if not defined temChrome (
    call :instalar "Google Chrome" Google.Chrome
    call :procurarChrome
)
if not defined temChrome echo Aviso: sem o Google Chrome, o WhatsApp nao inicia. O site continua funcionando.

call :procurarCloudflared
where cloudflared.exe >nul 2>&1
if errorlevel 1 (
    call :instalar "cloudflared" Cloudflare.cloudflared
    call :procurarCloudflared
)
where cloudflared.exe >nul 2>&1
if errorlevel 1 echo Aviso: sem o cloudflared, o site nao abre no celular e o bot responde sem os links.

if not exist "frontend\node_modules\.bin\vite.cmd" (
    call npm.cmd --prefix frontend ci --no-audit --no-fund
    if errorlevel 1 goto erro
)
call npm.cmd --prefix frontend run build
if errorlevel 1 goto erro

"%binJdk%javac.exe" -encoding UTF-8 -d "%saida%" %fontes%
if errorlevel 1 goto erro
"%binJdk%java.exe" -cp "%saida%" view.ServidorLocal --whatsapp --tunel
exit /b %errorlevel%

:testar
set "junit=lib\junit-platform-console-standalone-1.11.4.jar"
if not exist "%junit%" (
    echo O JUnit nao foi encontrado em %junit%.
    choice /c SN /n /m "Deseja baixar o JUnit agora? [S/N] "
    if errorlevel 2 goto erro
    if not exist lib mkdir lib
    curl.exe -fsSL -o "%junit%" https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar
    if errorlevel 1 goto erro
)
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

:erro
echo.
echo Corrija o problema acima e rode o iniciar.cmd novamente.
pause
exit /b 1

:procurarJdk
set "binJdk="
set "temJdk="
if exist "%JAVA_HOME%\bin\javac.exe" set "binJdk=%JAVA_HOME%\bin\"
if not defined binJdk (
    for /d %%J in ("%ProgramFiles%\Java\jdk*" "%ProgramFiles%\Eclipse Adoptium\jdk*") do (
        if exist "%%~fJ\bin\javac.exe" set "binJdk=%%~fJ\bin\"
    )
)
if defined binJdk set "temJdk=1"
if not defined temJdk (
    where javac >nul 2>&1 && set "temJdk=1"
)
exit /b 0

:procurarChrome
set "temChrome="
for %%C in ("%ProgramFiles%\Google\Chrome\Application\chrome.exe" "%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe" "%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe") do (
    if exist %%C set "temChrome=1"
)
exit /b 0

:procurarCloudflared
where cloudflared.exe >nul 2>&1 && exit /b 0
for /d %%P in ("%LOCALAPPDATA%\Microsoft\WinGet\Packages\Cloudflare.cloudflared_*") do (
    if exist "%%~fP\cloudflared.exe" set "PATH=%%~fP;%PATH%"
)
exit /b 0

:verificarComando
where %~1 >nul 2>&1 && exit /b 0
call :instalar "%~2" %~3 || (echo %~2 e necessario para rodar o projeto. & exit /b 1)
where %~1 >nul 2>&1 && exit /b 0
echo %~2 foi instalado, mas este terminal ainda nao o encontrou. Feche e abra o terminal.
exit /b 1

:instalar
echo.
echo %~1 nao foi encontrado neste computador.
if not defined temWinget (
    echo Instale %~1 manualmente. O winget nao esta disponivel.
    exit /b 1
)
choice /c SN /n /m "Deseja instalar %~1 agora pelo winget? [S/N] "
if errorlevel 2 exit /b 1
winget install --id %~2 --exact --accept-package-agreements --accept-source-agreements
if errorlevel 1 (
    echo O winget nao concluiu a instalacao de %~1.
    exit /b 1
)
call :atualizarPath
exit /b 0

:atualizarPath
for /f "usebackq delims=" %%P in (`powershell -NoProfile -Command "[Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')"`) do set "PATH=%%P"
for /f "usebackq delims=" %%J in (`powershell -NoProfile -Command "[Environment]::GetEnvironmentVariable('JAVA_HOME','Machine')"`) do set "JAVA_HOME=%%J"
exit /b 0
