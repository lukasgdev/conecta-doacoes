const inatividade = 30 * 60;
const agoraEmSegundos = () => Math.floor(Date.now() / 1_000);
const tiposDeUsuario = new Set([
  'chat', 'image', 'video', 'audio', 'ptt', 'sticker', 'document', 'location', 'live_location',
  'vcard', 'multi_vcard', 'poll_creation', 'groups_v4_invite', 'product', 'order', 'payment',
  'template_button_reply', 'list_response', 'buttons_response',
]);

function criarRecebedor({ responder, reiniciar = responder.reiniciar, enviar, agora = agoraEmSegundos }) {
  const atividades = new Map();
  const recebidas = new Map();
  const filas = new Map();
  let ultimaLimpeza = agora();
  let conexao;

  function atualizarConexao(pronta) {
    if (pronta) conexao ??= { inicio: agora() };
    else conexao = undefined;
  }

  async function receber(mensagem) {
    const conexaoDaMensagem = conexao;
    if (!conexaoDaMensagem || !mensagem) return;

    const { from: conversa, id, timestamp, t, type } = mensagem;
    const envio = timestamp ?? t;
    const momento = agora();
    if (mensagem.fromMe !== false || mensagem.isNewMsg !== true || mensagem.recvFresh === false ||
        mensagem.isGroupMsg || mensagem.broadcast || mensagem.isNotification || mensagem.isMdHistoryMsg ||
        !tiposDeUsuario.has(type) ||
        typeof conversa !== 'string' || !/^\d{1,32}@(c\.us|lid)$/.test(conversa) ||
        typeof id !== 'string' || !id || !Number.isInteger(envio) ||
        (timestamp != null && t != null && timestamp !== t) ||
        envio <= conexaoDaMensagem.inicio || envio > momento || momento - envio >= inatividade) {
      return;
    }

    if (momento - ultimaLimpeza >= 60) {
      for (const [chave, expiraEm] of recebidas) {
        if (expiraEm <= momento) recebidas.delete(chave);
      }
      for (const [contato, ultima] of atividades) {
        if (contato !== conversa && momento - ultima >= inatividade && !filas.has(contato)) {
          atividades.delete(contato);
          reiniciar?.(contato);
        }
      }
      ultimaLimpeza = momento;
    }
    const chave = `${conversa}/${id}`;
    if (recebidas.has(chave)) return;
    recebidas.set(chave, envio + inatividade);

    const aindaValida = () => conexao === conexaoDaMensagem && agora() - envio < inatividade;
    const tarefa = (filas.get(conversa) ?? Promise.resolve()).then(async () => {
      if (!aindaValida()) return;
      const texto = type === 'chat' && typeof mensagem.body === 'string' ? mensagem.body.trim() : '';
      const comando = texto.toLowerCase();
      const ultima = atividades.get(conversa);
      const novo = ultima === undefined || momento - ultima >= inatividade;
      if (novo) reiniciar?.(conversa);
      const ultimaMensagem = novo ? envio : Math.max(ultima, envio);
      let resposta;
      if (comando === 'teste conecta') {
        if (novo) atividades.delete(conversa);
        else atividades.set(conversa, ultimaMensagem);
        resposta = await responder(conversa, texto);
      } else if (comando === 'sair') {
        atividades.delete(conversa);
        reiniciar?.(conversa);
        resposta = 'Atendimento encerrado. Envie uma nova mensagem para voltar.';
      } else {
        atividades.set(conversa, ultimaMensagem);
        const orientacao = 'Responda por texto para continuar.';
        try {
          if (texto) resposta = await responder(conversa, texto, mensagem.sender?.id);
          else resposta = novo ? `${await responder(conversa, 'menu', mensagem.sender?.id)}\n\n${orientacao}` : orientacao;
        } catch {
          console.error('Falha ao carregar ou salvar o atendimento.');
          resposta = 'Não consegui abrir ou salvar seu progresso. Tente novamente.';
        }
      }
      if (resposta && aindaValida()) {
        await enviar(conversa, resposta, { id, envio, validade: inatividade });
      }
    }).catch(() => console.error('Falha ao processar ou responder a uma mensagem do WhatsApp.'));
    filas.set(conversa, tarefa);
    await tarefa;
    if (filas.get(conversa) === tarefa) filas.delete(conversa);
  }

  return { receber, atualizarConexao };
}

module.exports = { criarRecebedor };
