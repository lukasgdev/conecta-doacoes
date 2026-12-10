const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { EventEmitter } = require('node:events');
const { criarRecebedor } = require('./receber-mensagem');
const { registrarAtendimento } = require('./conexao-whatsapp');
const { criarCadastro } = require('./cadastro');
const { criarRascunhos } = require('./rascunhos');

const recebida = { from: '123@lid', fromMe: false, isNewMsg: true, type: 'chat', body: 'Menu' };

test('não responde a histórico ou eventos sem data válida', async () => {
  let momento = 1000;
  let processadas = 0;
  let enviadas = 0;
  const { receber, atualizarConexao } = criarRecebedor({
    agora: () => momento,
    responder: () => { processadas++; return 'Resposta inesperada'; },
    enviar: () => { enviadas++; },
  });
  atualizarConexao(true);
  momento = 1002;
  const mensagem = { ...recebida, timestamp: 1001 };
  const variacoes = [
    { timestamp: 999 },
    { timestamp: 1000 },
    { timestamp: undefined },
    { timestamp: 1003 },
    { t: 999 },
    { isMdHistoryMsg: true },
    { isNewMsg: false },
    { isNewMsg: undefined },
    { recvFresh: false },
    { fromMe: true },
    { fromMe: undefined },
    { broadcast: true },
    { isNotification: true },
    { isGroupMsg: true },
    { from: '123@g.us' },
    { type: 'ciphertext' },
    { type: 'revoked' },
  ];
  for (const [indice, variacao] of variacoes.entries()) {
    await receber({ ...mensagem, id: String(indice), ...variacao });
  }
  assert.equal(processadas, 0);
  assert.equal(enviadas, 0);
});

test('responde a mensagens novas, ignora repetições e permite voltar depois de Sair', async () => {
  const respostas = [];
  const responder = criarCadastro(async rota => {
    assert.equal(rota, '/consulta');
    return { status: 200, texto: 'cadastrada' };
  });
  let momento = 1000;
  const { receber, atualizarConexao } = criarRecebedor({
    agora: () => momento,
    responder,
    enviar: async (conversa, texto) => respostas.push({ conversa, texto }),
  });
  atualizarConexao(true);
  const mensagem = { ...recebida, t: 1001 };
  const enviar = (id, body) => receber({ ...mensagem, id, body });
  momento = 1002;
  await enviar('teste', 'teste conecta');
  await enviar('oi', 'Oi');
  await Promise.all([enviar('menu', 'Menu'), enviar('menu', 'Menu')]);
  await enviar('mensagem-sem-comando', 'Obrigado');
  await receber({ ...mensagem, from: '456@lid', id: 'outro', body: 'Oi' });
  await enviar('sair', 'Sair');
  await enviar('oi-depois', 'Oi');
  await enviar('menu-novo', 'Menu');
  assert.equal(respostas.length, 8);
  assert.match(respostas[0].texto, /conectado com sucesso/);
  assert.match(respostas[1].texto, /Ver catálogo[\s\S]*Atualizar cadastro/);
  assert.equal(respostas[2].texto, respostas[1].texto);
  assert.match(respostas[3].texto, /Escolha uma opção/);
  assert.equal(respostas[4].conversa, '456@lid');
  assert.match(respostas[5].texto, /Atendimento encerrado/);
  assert.equal(respostas[6].texto, respostas[1].texto);
  assert.equal(respostas[7].texto, respostas[1].texto);
});

test('descarta respostas pendentes ao desconectar e aguarda mensagem posterior à reconexão', async () => {
  let agora = 1000;
  const respostas = [];
  const processadas = [];
  const pendente = Promise.withResolvers();
  const iniciou = Promise.withResolvers();
  const { receber, atualizarConexao } = criarRecebedor({
    agora: () => agora,
    responder: (_conversa, texto) => {
      processadas.push(texto);
      if (texto === 'Em andamento') {
        iniciou.resolve();
        return pendente.promise;
      }
      return texto;
    },
    enviar: (_conversa, texto) => respostas.push(texto),
  });
  const evento = (id, body, timestamp = agora) => receber({ ...recebida, id, body, timestamp });
  await evento('antes-de-conectar', 'Histórico');
  atualizarConexao(true);
  agora++;
  const primeira = evento('pendente', 'Em andamento');
  await iniciou.promise;
  const fila = evento('na-fila', 'Na fila');
  atualizarConexao(false);
  agora++;
  await evento('sincronizando', 'Sincronizando');
  atualizarConexao(true);
  agora++;
  await evento('mensagem-sincronizada', 'Atrasada', agora - 1);
  const nova = evento('nova', 'Mensagem nova');
  pendente.resolve('Resposta pendente');
  await Promise.all([primeira, fila, nova]);
  assert.deepEqual(processadas, ['Em andamento', 'Mensagem nova']);
  assert.deepEqual(respostas, ['Mensagem nova']);
});

test('descarta respostas após 30 minutos e reinicia sem enviar mensagem sozinho', async () => {
  let agora = 1000;
  const respostas = [];
  const reinicios = [];
  const pendente = Promise.withResolvers();
  const iniciou = Promise.withResolvers();
  const { receber, atualizarConexao } = criarRecebedor({
    agora: () => agora,
    reiniciar: conversa => reinicios.push(conversa),
    responder: (_conversa, texto) => {
      if (texto === 'Demorada') {
        iniciou.resolve();
        return pendente.promise;
      }
      return texto;
    },
    enviar: (_conversa, texto) => respostas.push(texto),
  });
  atualizarConexao(true);
  agora++;
  const primeira = receber({ ...recebida, id: 'lenta', timestamp: agora, body: 'Demorada' });
  await iniciou.promise;
  agora += 1800;
  pendente.resolve('Resposta antiga');
  await primeira;
  await receber({ ...recebida, id: 'atrasada', timestamp: agora - 1800 });
  assert.deepEqual(respostas, []);
  await receber({ ...recebida, id: 'nova', timestamp: agora, body: 'De volta' });
  assert.deepEqual(respostas, ['De volta']);
  assert.deepEqual(reinicios, [recebida.from, recebida.from]);
});

test('autoriza envio somente com sessão e mensagem original verificadas na página', async () => {
  const mensagens = new Map();
  const envios = [];
  const page = new EventEmitter();
  const socket = { state: 'CONNECTED', stream: 'SYNCING' };
  const wpp = {
    whatsapp: {
      Socket: socket,
      MsgKey: { fromString: id => ({ id }) },
      MsgStore: { get: chave => mensagens.get(chave.id) },
    },
    conn: { isRegistered: () => true, isMainReady: () => true, isOnline: () => true },
    chat: { sendTextMessage: async (conversa, texto) => envios.push({ conversa, texto }) },
  };
  // Avalia a função de produção com o WPP simulado, sem abrir o navegador.
  page.evaluate = async (operacao, ...argumentos) => {
    const executar = new Function('globalThis', 'argumentos', `return (${operacao})(...argumentos);`);
    return executar({ WPP: wpp }, argumentos);
  };
  let receber;
  let mudarFluxo;
  let agora = Math.floor(Date.now() / 1_000) - 10;
  let conexoes = 0;
  await registrarAtendimento({
    page,
    onMessage: callback => { receber = callback; },
    onStateChange() {},
    onStreamChange: callback => { mudarFluxo = callback; },
  }, {
    agora: () => agora,
    aoConectar: () => { conexoes++; },
    responder: (_conversa, texto) => texto,
  });
  await receber({ ...recebida, id: 'sincronizando', timestamp: agora });
  assert.equal(conexoes, 0);

  socket.stream = 'CONNECTED';
  mudarFluxo(socket.stream);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(conexoes, 1);
  agora++;

  const mensagem = { ...recebida, id: 'original', timestamp: agora };
  await receber({ ...mensagem, id: 'sem-original' });
  mensagens.set('historico', {
    id: { _serialized: 'historico', fromMe: false },
    t: agora,
    from: { _serialized: recebida.from },
    isMdHistoryMsg: true,
  });
  await receber({ ...mensagem, id: 'historico' });
  mensagens.set('em-reconexao', {
    id: { _serialized: 'em-reconexao', fromMe: false },
    t: agora,
    from: { _serialized: recebida.from },
  });
  socket.stream = 'RESUMING';
  await receber({ ...mensagem, id: 'em-reconexao' });
  assert.deepEqual(envios, []);

  mudarFluxo(socket.stream);
  socket.stream = 'CONNECTED';
  mudarFluxo(socket.stream);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(conexoes, 2);
  agora++;
  mensagem.timestamp = agora;
  mensagens.set(mensagem.id, {
    id: { _serialized: mensagem.id, fromMe: false },
    t: agora,
    from: { _serialized: recebida.from },
  });
  await Promise.all([receber(mensagem), receber(mensagem)]);
  assert.deepEqual(envios, [{ conversa: recebida.from, texto: 'Menu' }]);
});

test('libera o atendimento no primeiro vínculo mesmo sem novo evento de conexão', async t => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const page = new EventEmitter();
  t.after(() => page.emit('close'));
  let vinculado = false;
  let agora = Math.floor(Date.now() / 1_000) - 10;
  let conexoes = 0;
  let receber;
  let verificacoes = 0;
  const envios = [];
  const wpp = {
    conn: { isRegistered: () => vinculado, isMainReady: () => false, isOnline: () => true },
    whatsapp: {
      Socket: { state: 'CONNECTED', stream: 'CONNECTED' },
      Stream: { mode: 'SYNCING' },
      MsgKey: { fromString: id => ({ id }) },
      MsgStore: { get: ({ id }) => ({
        id: { _serialized: id, fromMe: false },
        t: agora,
        from: { _serialized: recebida.from },
      }) },
    },
    chat: { sendTextMessage: async (_conversa, texto) => envios.push(texto) },
  };
  page.evaluate = async (operacao, resposta) => {
    if (!resposta) verificacoes++;
    const executar = new Function('globalThis', 'resposta', `return (${operacao})(resposta);`);
    return executar({ WPP: wpp }, resposta);
  };
  await registrarAtendimento({
    page,
    onStateChange() {},
    onStreamChange() {},
    onMessage: callback => { receber = callback; },
  }, {
    agora: () => agora,
    aoConectar: () => { conexoes++; },
    responder: (_conversa, texto) => texto,
  });
  const anterior = { ...recebida, id: 'antes-do-vinculo', timestamp: agora };
  await receber(anterior);
  assert.equal(conexoes, 0);

  agora++;
  vinculado = true;
  wpp.whatsapp.Stream.mode = 'MAIN';
  t.mock.timers.tick(1_000);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(conexoes, 1);
  assert.deepEqual(envios, []);
  assert.equal(verificacoes, 2);

  agora++;
  await receber(anterior);
  await receber({ ...recebida, id: 'historico', timestamp: agora, isMdHistoryMsg: true });
  await receber({ ...recebida, id: 'primeira-mensagem', timestamp: agora, body: 'Oi, bot' });
  assert.deepEqual(envios, ['Oi, bot']);

  t.mock.timers.tick(5_000);
  assert.equal(verificacoes, 2);
});

function simularInstalacao(t, api) {
  const pasta = fs.mkdtempSync(path.join(os.tmpdir(), 'conecta-rascunhos-'));
  t.after(() => {
    for (const arquivo of fs.readdirSync(pasta)) fs.unlinkSync(path.join(pasta, arquivo));
    fs.rmdirSync(pasta);
  });
  let agora = 1000;
  let id = 0;
  let receber;
  const respostas = [];
  function reiniciar() {
    const atendimento = criarRecebedor({
      agora: () => agora,
      responder: criarCadastro(api, { rascunhos: criarRascunhos(pasta) }),
      enviar: async (conversa, texto) => respostas.push({ conversa, texto }),
    });
    atendimento.atualizarConexao(true);
    receber = atendimento.receber;
    agora++;
  }
  reiniciar();
  return {
    reiniciar,
    avancar: segundos => { agora += segundos; },
    respostas,
    async enviar(body, from = '5582999990000@c.us', type = 'chat') {
      await receber({ ...recebida, body, from, id: String(++id), type, timestamp: agora });
      return respostas.at(-1)?.texto;
    },
    rascunhos: criarRascunhos(pasta),
  };
}

test('retoma o cadastro depois de inatividade e após reiniciar, gravando só na confirmação', async t => {
  const gravacoes = [];
  const bot = simularInstalacao(t, async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'nova' };
    if (rota === '/cadastro/validar') return { status: 200, texto: 'valido' };
    assert.equal(rota, '/cadastro');
    gravacoes.push(dados);
    return { status: 200, texto: 'Cadastro concluído!' };
  });
  assert.match(await bot.enviar('', '5582999990000@c.us', 'image'), /Cadastrar pelo WhatsApp[\s\S]*Responda por texto/);
  await bot.enviar('1');
  await bot.enviar('Ana Souza');
  bot.avancar(1799);
  assert.match(await bot.enviar('Pular'), /CEP/);
  bot.avancar(1799);
  assert.match(await bot.enviar('57000-000'), /sigla do seu estado/);
  const respostasAntes = bot.respostas.length;
  bot.avancar(1800);
  assert.equal(bot.respostas.length, respostasAntes);
  assert.match(await bot.enviar('Confirmar'), /campos preenchidos: Nome completo, Telefone, CEP/i);
  assert.equal(gravacoes.length, 0);
  bot.avancar(86400);
  bot.reiniciar();
  assert.match(await bot.enviar('Oi de novo'), /Continuar cadastro/);
  assert.doesNotMatch(await bot.enviar('Oi', '123@lid'), /Nome completo|Continuar cadastro/);
  assert.match(await bot.enviar('1'), /sigla do seu estado/);
  for (const campo of ['AL', 'Maceió', 'Rua das Flores', 'S/N', 'Centro', 'Pular', 'Não']) {
    await bot.enviar(campo);
  }
  assert.equal(gravacoes.length, 0);
  assert.match(await bot.enviar('Confirmar'), /^Cadastro concluído!\n\n1 — Ver catálogo\n2 — Minhas solicitações\n3 — Nova solicitação\n4 — Atualizar cadastro$/);
  assert.equal(gravacoes.length, 1);
  assert.equal(gravacoes[0].nome, 'Ana Souza');
  assert.equal(gravacoes[0].email, '');
  assert.equal(bot.rascunhos.ler('5582999990000@c.us', 'cadastro'), undefined);
});

test('retoma uma solicitação pendente e reutiliza a confirmação depois de uma resposta perdida', async t => {
  const chamadas = [];
  const bot = simularInstalacao(t, async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/catalogo') return { status: 200, texto: 'Caderno|10\nCaneta|8' };
    assert.equal(rota, '/solicitacao');
    chamadas.push(dados);
    return chamadas.length === 1 ? { status: 503 } : { status: 200, texto: 'Solicitação #7 registrada.' };
  });
  await bot.enviar('Vamos começar');
  await bot.enviar('3');
  await bot.enviar('1');
  await bot.enviar('2');
  await bot.enviar('Adicionar');
  await bot.enviar('2');
  bot.avancar(1800);
  assert.match(await bot.enviar('Confirmar'), /Nova solicitação/);
  bot.reiniciar();
  await bot.enviar('Boa tarde');
  assert.match(await bot.enviar('3'), /Caderno — 2 un\.[\s\S]*Caneta — quantidade pendente/);
  assert.match(await bot.enviar('1'), /Quantas unidades de Caneta/);
  await bot.enviar('4');
  assert.equal(chamadas.length, 0);
  assert.match(await bot.enviar('Confirmar'), /tentar novamente/);
  bot.reiniciar();
  await bot.enviar('Voltei');
  assert.match(await bot.enviar('3'), /Continuar solicitação/);
  assert.match(await bot.enviar('1'), /aguarda confirmação/);
  assert.match(await bot.enviar('Confirmar'), /Solicitação #7 registrada/);
  assert.equal(chamadas.length, 2);
  assert.deepEqual(chamadas[0], chamadas[1]);
  assert.equal(bot.rascunhos.ler('5582999990000@c.us', 'solicitacao'), undefined);
});

test('Sair mantém o cadastro e descartar o rascunho elimina os dados locais', async t => {
  const bot = simularInstalacao(t, async rota => {
    if (rota === '/cadastro/validar') return { status: 200, texto: 'valido' };
    assert.equal(rota, '/consulta');
    return { status: 200, texto: 'nova' };
  });
  await bot.enviar('Olá');
  await bot.enviar('1');
  await bot.enviar('Ana Souza');
  await bot.enviar('Sair');
  assert.match(await bot.enviar('Voltei'), /Continuar cadastro/);
  assert.match(await bot.enviar('2'), /Rascunho descartado/);
  assert.equal(bot.rascunhos.ler('5582999990000@c.us', 'cadastro'), undefined);
});
