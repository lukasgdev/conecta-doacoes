const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { criarCadastro } = require('./cadastro');
const { registrarAtendimento } = require('./conexao-whatsapp');
const { criarRascunhos } = require('./rascunhos');
const { abrirSessaoWhatsApp } = require('./sessao-whatsapp');
const { criarIdentidadeWhatsApp } = require('./identidade-whatsapp');
const { observarAvisosWhatsApp } = require('./avisos-whatsapp');

const motivosVinculo = {
  SEM_TELEFONE: 'o WhatsApp não forneceu o telefone do remetente',
  SEM_CORRESPONDENCIA: 'nenhuma conta corresponde ao telefone do remetente',
  CORRESPONDENCIA_AMBIGUA: 'mais de uma conta corresponde ao telefone',
  CONTA_JA_VINCULADA: 'a conta correspondente já está vinculada a outra conversa',
};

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
    return { status: resposta.status, texto: await resposta.text(), motivoVinculo: resposta.headers.get('X-Conecta-Vinculo') };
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
  const cliente = await abrirSessaoWhatsApp(wppconnect, pasta);

  const responder = criarCadastro(consultarJava, {
    ...criarIdentidadeWhatsApp(cliente),
    rascunhos: criarRascunhos(path.join(pasta, 'rascunhos')),
    informarFalhaVinculo(motivo) {
      if (Object.hasOwn(motivosVinculo, motivo)) console.info(`Vínculo automático: ${motivosVinculo[motivo]}.`);
    },
  });
  await registrarAtendimento(cliente, {
    responder,
    aoConectar: () => console.log('WhatsApp conectado. Envie uma mensagem nova de outro número para iniciar o atendimento.'),
  });
  observarAvisosWhatsApp(cliente, consultarJava);
}

iniciar().catch((erro) => {
  console.error('WhatsApp indisponível:', erro.message ?? erro);
  process.exitCode = 1;
});
