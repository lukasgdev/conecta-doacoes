const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

function prepararDependencias() {
  const lock = fs.readFileSync(path.join(__dirname, 'package-lock.json'));
  const instalado = path.join(__dirname, 'node_modules', '.conecta-lock');
  if (fs.existsSync(instalado) && fs.readFileSync(instalado).equals(lock)) {
    return;
  }

  console.log('Preparando o WhatsApp. O primeiro download pode levar alguns minutos...');
  const resultado = spawnSync('cmd.exe', ['/d', '/c', 'npm.cmd ci --no-audit --no-fund'], {
    cwd: __dirname,
    stdio: 'inherit',
    env: { ...process.env, PUPPETEER_SKIP_DOWNLOAD: 'true' },
  });
  if (resultado.status !== 0) {
    throw new Error('Falha ao instalar o WPPConnect. Confira o npm e a conexão com a internet.');
  }
  fs.writeFileSync(instalado, lock);
}

async function iniciar() {
  prepararDependencias();
  const wppconnect = require('@wppconnect-team/wppconnect');
  const pasta = path.join(__dirname, '..', 'dados-locais', 'whatsapp');
  fs.mkdirSync(pasta, { recursive: true });
  process.chdir(pasta);

  console.log('Conectando o WhatsApp do projeto...');
  const cliente = await wppconnect.create({
    session: 'conecta-doacoes',
    deviceName: 'ConectaDoações',
    autoClose: 0,
    disableWelcome: true,
    updatesLog: false,
    logQR: false,
    catchQR: (_imagem, qrTerminal) => {
      console.log('No celular do bot: WhatsApp > Dispositivos conectados > Conectar um dispositivo.');
      console.log(qrTerminal);
    },
  });

  await cliente.onMessage(async (mensagem) => {
    if (mensagem.fromMe || mensagem.isGroupMsg || mensagem.broadcast ||
        mensagem.type !== 'chat' || !/@(c\.us|lid)$/.test(mensagem.from)) {
      return;
    }

    const texto = mensagem.body?.trim().toLowerCase();
    let resposta;
    if (/^oi[.!?]*$/.test(texto)) {
      resposta = 'Olá! Sou o bot do ConectaDoações. Aqui você pode solicitar materiais escolares doados e acompanhar seus pedidos.';
    } else if (texto === 'teste conecta') {
      resposta = 'ConectaDoações conectado com sucesso.';
    } else {
      return;
    }

    try {
      await cliente.sendText(mensagem.from, resposta);
    } catch (erro) {
      console.error('Falha ao enviar resposta pelo WhatsApp:', erro.message);
    }
  });
  console.log('WhatsApp conectado. De outro número, envie "Oi" ou "teste conecta" em conversa individual.');
}

iniciar().catch((erro) => {
  console.error('WhatsApp indisponível:', erro.message ?? erro);
  process.exitCode = 1;
});
