const validadeMensagem = 300;
const inatividade = 30 * 60;
const agoraEmSegundos = () => Math.floor(Date.now() / 1_000);

function criarRecebedor({ responder, reiniciar = responder.reiniciar, enviar, agora = agoraEmSegundos }) {
  const inicio = agora();
  const atividades = new Map();
  const recebidas = new Map();
  const filas = new Map();
  let ultimaLimpeza = inicio;

  return async mensagem => {
    const { from: conversa, id, timestamp, t } = mensagem;
    const envio = timestamp ?? t;
    const momento = agora();
    if (mensagem.fromMe || mensagem.isGroupMsg || mensagem.broadcast || mensagem.isNotification ||
        mensagem.isMdHistoryMsg || mensagem.isNewMsg === false ||
        !/^\d{1,32}@(c\.us|lid)$/.test(conversa) || typeof id !== 'string' || !id ||
        !Number.isInteger(envio) || envio <= inicio || momento - envio >= validadeMensagem || envio > momento + 60) {
      return;
    }

    if (momento - ultimaLimpeza >= 60) {
      for (const [chave, expiraEm] of recebidas) {
        if (expiraEm <= momento) recebidas.delete(chave);
      }
      for (const [contato, ultima] of atividades) {
        if (momento - ultima >= inatividade && !filas.has(contato)) {
          atividades.delete(contato);
          reiniciar?.(contato);
        }
      }
      ultimaLimpeza = momento;
    }
    const chave = `${conversa}/${id}`;
    if (recebidas.has(chave)) return;
    recebidas.set(chave, envio + validadeMensagem);

    const tarefa = (filas.get(conversa) ?? Promise.resolve()).then(async () => {
      const texto = mensagem.type === 'chat' && typeof mensagem.body === 'string' ? mensagem.body.trim() : '';
      const comando = texto.toLowerCase();
      const ultima = atividades.get(conversa);
      const novo = ultima === undefined || momento - ultima >= inatividade;
      if (novo) reiniciar?.(conversa);
      if (comando === 'teste conecta') {
        if (novo) atividades.delete(conversa);
        else atividades.set(conversa, momento);
        await enviar(conversa, await responder(conversa, texto));
        return;
      }
      if (comando === 'sair') {
        atividades.delete(conversa);
        reiniciar?.(conversa);
        await enviar(conversa, 'Atendimento encerrado. Envie uma nova mensagem para voltar.');
        return;
      }
      atividades.set(conversa, momento);
      const orientacao = 'Responda por texto para continuar.';
      let resposta;
      try {
        if (texto) resposta = await responder(conversa, texto);
        else resposta = novo ? `${await responder(conversa, 'menu')}\n\n${orientacao}` : orientacao;
      } catch {
        console.error('Falha ao carregar ou salvar o atendimento.');
        resposta = 'Não consegui abrir ou salvar seu progresso. Tente novamente.';
      }
      if (resposta) await enviar(conversa, resposta);
    }).catch(() => console.error('Falha ao processar ou responder a uma mensagem do WhatsApp.'));
    filas.set(conversa, tarefa);
    await tarefa;
    if (filas.get(conversa) === tarefa) filas.delete(conversa);
  };
}

module.exports = { criarRecebedor };
