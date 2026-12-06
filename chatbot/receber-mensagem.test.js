const assert = require('node:assert/strict');
const { test } = require('node:test');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { criarRecebedor } = require('./receber-mensagem');
const { criarCadastro } = require('./cadastro');
const { criarRascunhos } = require('./rascunhos');

test('não responde a histórico ou eventos sem data válida', async () => {
  let momento = 1000;
  let processadas = 0;
  let enviadas = 0;
  const receber = criarRecebedor({
    agora: () => momento,
    responder: () => { processadas++; return 'Resposta inesperada'; },
    enviar: () => { enviadas++; },
  });
  momento = 1002;
  const mensagem = { from: '123@lid', type: 'chat', body: 'Menu', timestamp: 1001 };
  const variacoes = [
    { timestamp: 999 },
    { timestamp: 1000 },
    { timestamp: undefined },
    { isMdHistoryMsg: true },
    { isNewMsg: false },
    { fromMe: true },
    { broadcast: true },
    { isNotification: true },
    { isGroupMsg: true },
    { from: '123@g.us' },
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
  const receber = criarRecebedor({
    agora: () => momento,
    responder,
    enviar: async (conversa, texto) => respostas.push({ conversa, texto }),
  });
  const mensagem = { from: '123@lid', type: 'chat', t: 1001 };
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
    receber = criarRecebedor({
      agora: () => agora,
      responder: criarCadastro(api, { rascunhos: criarRascunhos(pasta) }),
      enviar: async (conversa, texto) => respostas.push({ conversa, texto }),
    });
    agora++;
  }
  reiniciar();
  return {
    reiniciar,
    avancar: segundos => { agora += segundos; },
    respostas,
    async enviar(body, from = '5582999990000@c.us', type = 'chat') {
      await receber({ body, from, id: String(++id), type, timestamp: agora });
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
  assert.equal(await bot.enviar('Confirmar'), 'Cadastro concluído!');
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
