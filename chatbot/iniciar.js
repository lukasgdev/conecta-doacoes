const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { criarCadastro } = require('./cadastro');
const { criarRecebedor } = require('./receber-mensagem');
const { criarRascunhos } = require('./rascunhos');

async function consultarJava(rota, campos) {
  const porta = process.env.CONECTA_WHATSAPP_PORTA;
  const token = process.env.CONECTA_WHATSAPP_TOKEN;
  try {
    const resposta = await fetch(`http://127.0.0.1:${porta}${rota}`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      body: new URLSearchParams(campos),
      signal: AbortSignal.timeout(10_000),
    });
    return { status: resposta.status, texto: await resposta.text() };
  } catch {
    return { status: 503 };
  }
}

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

  const responder = criarCadastro(consultarJava, {
    rascunhos: criarRascunhos(path.join(pasta, 'rascunhos')),
    async resolverTelefone(conversa) {
      try {
        const contato = await cliente.getPnLidEntry(conversa);
        return contato?.phoneNumber?._serialized;
      } catch {
        return undefined;
      }
    },
  });
  cliente.onMessage(criarRecebedor({
    responder,
    reiniciar: responder.reiniciar,
    enviar: (conversa, texto) => cliente.sendText(conversa, texto),
  }));
  console.log('WhatsApp conectado. Envie uma mensagem nova de outro número para iniciar o atendimento.');
}

iniciar().catch((erro) => {
  console.error('WhatsApp indisponível:', erro.message ?? erro);
  process.exitCode = 1;
});
