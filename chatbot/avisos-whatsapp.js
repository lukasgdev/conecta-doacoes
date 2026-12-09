const { setTimeout: esperar } = require('node:timers/promises');
const { operarNaPagina } = require('./conexao-whatsapp');

async function comPrazo(operacao) {
  const controlador = new AbortController();
  try {
    return await Promise.race([
      operacao(),
      esperar(10_000, undefined, { signal: controlador.signal, ref: false }).then(() => {
        throw new Error('O envio pelo WhatsApp não foi confirmado a tempo.');
      }),
    ]);
  } finally {
    controlador.abort();
  }
}

function criarObservadorAvisos(cliente, consultarJava) {
  const { page } = cliente;
  let ocupado = false;

  async function entregar(aviso, campos) {
    if (!/^\d{1,32}@(c\.us|lid)$/.test(aviso.destino)) return 'INVALIDO';
    if (aviso.tipo === 'CODIGO') {
      try {
        const contato = await comPrazo(() => cliente.checkNumberStatus(aviso.destino));
        if (!contato?.numberExists || !contato.canReceiveMessage) return 'INVALIDO';
      } catch {
        return 'DESCONECTADO';
      }
    }
    const permissao = await consultarJava('/avisos/verificar', campos);
    if (permissao.status === 409) return 'CANCELADO';
    if (permissao.status !== 200) return 'DESCONECTADO';
    try {
      const enviado = await comPrazo(() => page.evaluate(operarNaPagina, null, aviso));
      return enviado ? 'ENVIADO' : 'DESCONECTADO';
    } catch {
      // O WhatsApp pode ter enviado a mensagem antes da falha de confirmação.
      return 'INCERTO';
    }
  }

  return async function observar() {
    if (ocupado) return;
    ocupado = true;
    try {
      const conectado = await page.evaluate(operarNaPagina, null).catch(() => false);
      if (!conectado) return;
      const resposta = await consultarJava('/avisos/proximo', {});
      if (resposta.status !== 200) return;
      const aviso = JSON.parse(resposta.texto);
      const campos = { chave: aviso.chave, tipo: aviso.tipo };
      const resultado = await entregar(aviso, campos);
      await consultarJava('/avisos/resultado', { ...campos, resultado });
    } finally {
      ocupado = false;
    }
  };
}

function observarAvisosWhatsApp(cliente, consultarJava) {
  const observar = criarObservadorAvisos(cliente, consultarJava);
  function conferir() {
    void observar().catch(() => console.warn('Não foi possível consultar os avisos do WhatsApp.'));
  }
  const intervalo = setInterval(conferir, 2_000).unref();
  cliente.page.once('close', () => clearInterval(intervalo));
  conferir();
}

module.exports = { criarObservadorAvisos, observarAvisosWhatsApp };
