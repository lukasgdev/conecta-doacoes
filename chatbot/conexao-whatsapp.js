const { criarRecebedor } = require('./receber-mensagem');

// Executado na página do WhatsApp, com o estado da conexão e a mensagem originais.
function operarNaPagina(resposta, aviso) {
  const wpp = globalThis.WPP;
  const socket = wpp?.whatsapp?.Socket;
  if (socket?.state !== 'CONNECTED' || socket?.stream !== 'CONNECTED' ||
      !wpp.conn.isRegistered() || !wpp.conn.isOnline() ||
      !(wpp.conn.isMainReady() || wpp.whatsapp.Stream?.mode === 'MAIN')) {
    return false;
  }
  if (aviso) {
    return wpp.chat.sendTextMessage(aviso.destino, aviso.texto, { waitForAck: true }).then(resultado => {
      if (!(resultado?.ack >= 1)) throw new Error('O WhatsApp não confirmou o envio.');
      return true;
    });
  }
  if (!resposta) return true;

  const { conversa, texto, id, envio, validade } = resposta;
  const chave = wpp.whatsapp.MsgKey.fromString(id);
  const original = wpp.whatsapp.MsgStore.get(chave);
  const agora = Math.floor(Date.now() / 1_000);
  if (original?.id?._serialized !== id || original.id.fromMe !== false ||
      original.from?._serialized !== conversa || original.t !== envio ||
      original.isMdHistoryMsg || original.isNotification || original.isStatusV3 || original.recvFresh === false ||
      envio > agora || agora - envio >= validade) {
    return false;
  }
  return wpp.chat.sendTextMessage(conversa, texto, { waitForAck: true }).then(() => true);
}

async function registrarAtendimento(cliente, { responder, agora, aoConectar }) {
  const { page } = cliente;
  const atendimento = criarRecebedor({
    responder,
    agora,
    enviar: (conversa, texto, origem) => page.evaluate(operarNaPagina, { conversa, texto, ...origem }),
  });
  let revisao = 0;
  let pronta = false;
  let encerrada = false;
  let espera;

  function agendarVerificacao() {
    if (!encerrada && !espera) {
      espera = setTimeout(() => {
        espera = undefined;
        void conferirConexao();
      }, 1_000).unref();
    }
  }

  function bloquear() {
    revisao++;
    pronta = false;
    atendimento.atualizarConexao(false);
    agendarVerificacao();
  }

  function encerrar() {
    encerrada = true;
    clearTimeout(espera);
    espera = undefined;
    bloquear();
  }

  async function conferirConexao() {
    if (encerrada) return;
    clearTimeout(espera);
    espera = undefined;
    const atual = ++revisao;
    const confirmada = await page.evaluate(operarNaPagina, null).catch(() => false);
    if (atual !== revisao) return;
    if (!confirmada) {
      bloquear();
    } else if (!pronta) {
      pronta = true;
      atendimento.atualizarConexao(true);
      aoConectar?.();
    }
  }

  function acompanhar(estado) {
    if (estado === 'CONNECTED') void conferirConexao();
    else bloquear();
  }

  cliente.onStateChange(acompanhar);
  cliente.onStreamChange(acompanhar);
  page.on('framenavigated', quadro => {
    if (quadro === page.mainFrame()) bloquear();
  });
  page.on('load', () => {
    void cliente.waitForPageLoad().then(conferirConexao, bloquear);
  });
  page.on('close', encerrar);
  page.on('error', encerrar);
  cliente.onMessage(atendimento.receber);
  await conferirConexao();
}

module.exports = { registrarAtendimento, operarNaPagina };
