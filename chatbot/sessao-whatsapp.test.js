const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const { abrirSessaoWhatsApp } = require('./sessao-whatsapp');

const falhaSincronizacao = () => new Error('Phone not connected');

function prepararPasta(t) {
  const dados = fs.mkdtempSync(path.join(os.tmpdir(), 'conecta-sessao-'));
  t.after(() => fs.rmSync(dados, { recursive: true, force: true }));
  const pasta = path.join(dados, 'whatsapp');
  const tokens = path.join(pasta, 'tokens');
  const perfil = path.join(tokens, 'conecta-doacoes');
  fs.mkdirSync(perfil, { recursive: true });
  fs.writeFileSync(path.join(perfil, 'perfil-teste'), 'sessão anterior');
  return { dados, pasta, tokens, perfil };
}

test('reutiliza a sessão e oculta debug sem perguntar quando a conexão funciona', async t => {
  const { pasta, tokens, perfil } = prepararPasta(t);
  const cliente = {};
  const wppconnect = {
    defaultLogger: { level: 'silly' },
    async create(opcoes) {
      assert.equal(this.defaultLogger.level, 'verbose');
      assert.equal(opcoes.folderNameToken, tokens);
      assert.equal(opcoes.session, 'conecta-doacoes');
      assert.equal(opcoes.autoClose, 0);
      assert.equal(opcoes.logQR, false);
      return cliente;
    },
  };
  assert.equal(await abrirSessaoWhatsApp(wppconnect, pasta, () => assert.fail('Confirmação indevida')), cliente);
  assert.equal(fs.readFileSync(path.join(perfil, 'perfil-teste'), 'utf8'), 'sessão anterior');
  assert.deepEqual(fs.readdirSync(tokens), ['conecta-doacoes']);
});

test('gera outro QR Code após confirmação e preserva o perfil, o banco e os rascunhos', async t => {
  const { dados, pasta, tokens, perfil } = prepararPasta(t);
  const banco = path.join(dados, 'conecta-doacoes.sqlite');
  const rascunhos = path.join(pasta, 'rascunhos');
  fs.mkdirSync(rascunhos);
  fs.writeFileSync(banco, 'banco de teste');
  fs.writeFileSync(path.join(rascunhos, 'pedido'), 'rascunho de teste');
  const consoleLog = t.mock.method(console, 'log', () => {});
  const cliente = {};
  let tentativas = 0;
  let confirmacoes = 0;
  const wppconnect = {
    defaultLogger: {},
    async create(opcoes) {
      if (++tentativas === 1) throw falhaSincronizacao();
      assert.equal(fs.existsSync(perfil), false);
      fs.mkdirSync(perfil);
      opcoes.catchQR(undefined, 'QR de teste');
      return cliente;
    },
  };
  const resultado = await abrirSessaoWhatsApp(wppconnect, pasta, () => {
    confirmacoes++;
    assert.equal(fs.existsSync(perfil), true);
    return true;
  });
  assert.equal(resultado, cliente);
  assert.equal(tentativas, 2);
  assert.equal(confirmacoes, 1);
  assert.ok(consoleLog.mock.calls.some(({ arguments: args }) => args[0] === 'QR de teste'));
  const anterior = fs.readdirSync(tokens).find(nome => nome.startsWith('conecta-doacoes-anterior-'));
  assert.ok(anterior);
  assert.equal(fs.readFileSync(path.join(tokens, anterior, 'perfil-teste'), 'utf8'), 'sessão anterior');
  assert.equal(fs.readFileSync(banco, 'utf8'), 'banco de teste');
  assert.equal(fs.readFileSync(path.join(rascunhos, 'pedido'), 'utf8'), 'rascunho de teste');
});

test('preserva a sessão se o usuário recusar ou se ocorrer outro erro', async t => {
  const { pasta, tokens } = prepararPasta(t);
  const erroOutro = new Error('Falha ao abrir o navegador');
  for (const erro of [falhaSincronizacao(), erroOutro]) {
    let tentativas = 0;
    let confirmacoes = 0;
    const wppconnect = {
      defaultLogger: {},
      async create() {
        tentativas++;
        throw erro;
      },
    };
    await assert.rejects(abrirSessaoWhatsApp(wppconnect, pasta, () => {
      confirmacoes++;
      return false;
    }), erro);
    assert.equal(tentativas, 1);
    assert.equal(confirmacoes, erro === erroOutro ? 0 : 1);
    assert.deepEqual(fs.readdirSync(tokens), ['conecta-doacoes']);
  }
});

test('uma nova falha de sincronização encerra a tentativa sem repetir a pergunta', async t => {
  const { pasta } = prepararPasta(t);
  let tentativas = 0;
  let confirmacoes = 0;
  const wppconnect = {
    defaultLogger: {},
    async create() {
      tentativas++;
      throw falhaSincronizacao();
    },
  };
  await assert.rejects(abrirSessaoWhatsApp(wppconnect, pasta, () => {
    confirmacoes++;
    return true;
  }), /Phone not connected/);
  assert.equal(tentativas, 2);
  assert.equal(confirmacoes, 1);
});
