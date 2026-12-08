const fs = require('node:fs');
const path = require('node:path');
const { randomUUID } = require('node:crypto');
const { createInterface } = require('node:readline');
const { stdin, stdout } = require('node:process');

const sessao = 'conecta-doacoes';

async function confirmarNovoQrCode() {
  if (!stdin.isTTY) return false;

  console.log('O WhatsApp não concluiu a sincronização. Você pode preservar a sessão atual e tentar depois.');
  const terminal = createInterface({ input: stdin, output: stdout });
  try {
    stdout.write('Gerar um novo QR Code? [s/N] ');
    const { value } = await terminal[Symbol.asyncIterator]().next();
    return /^s(im)?$/i.test(value?.trim() ?? '');
  } finally {
    terminal.close();
  }
}

function guardarPerfilAnterior(pastaTokens) {
  const perfil = path.join(pastaTokens, sessao);
  const destino = path.join(pastaTokens, `${sessao}-anterior-${randomUUID()}`);
  try {
    fs.renameSync(perfil, destino);
  } catch (erro) {
    if (erro.code !== 'ENOENT') {
      throw new Error('Não foi possível guardar o perfil anterior do WhatsApp. Feche outras execuções do projeto e tente novamente.', {
        cause: erro,
      });
    }
  }
}

async function abrirSessaoWhatsApp(wppconnect, pasta, confirmar = confirmarNovoQrCode) {
  const pastaTokens = path.join(pasta, 'tokens');
  wppconnect.defaultLogger.level = 'verbose';

  const conectar = () => wppconnect.create({
    session: sessao,
    folderNameToken: pastaTokens,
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

  try {
    return await conectar();
  } catch (erro) {
    if (erro?.message !== 'Phone not connected' || !await confirmar()) throw erro;
  }

  guardarPerfilAnterior(pastaTokens);
  return conectar();
}

module.exports = { abrirSessaoWhatsApp };
