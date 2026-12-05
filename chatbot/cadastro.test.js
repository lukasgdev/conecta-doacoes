const assert = require('node:assert/strict');
const { test } = require('node:test');
const { criarCadastro } = require('./cadastro');

test('conclui o cadastro depois de corrigir o e-mail e reconhece o vínculo', async () => {
  const conversa = '5582999990000@c.us';
  let cadastrada = false;
  const responder = criarCadastro(async (rota, campos) => {
    assert.equal(campos.conversa, conversa);
    if (rota === '/consulta') {
      return { status: 200, texto: cadastrada ? 'cadastrada' : 'nova' };
    }
    assert.equal(campos.telefone, '+5582999990000');
    assert.equal(campos.receberAvisos, true);
    assert.equal(campos.complemento, '');
    if (campos.email === 'existente@example.com') {
      return { status: 409, texto: 'E-mail já cadastrado.' };
    }
    assert.equal(campos.email, 'ana@example.com');
    assert.equal(campos.municipio, 'Maceió');
    cadastrada = true;
    return { status: 200, texto: 'Cadastro concluído!' };
  });
  const enviar = mensagem => responder(conversa, mensagem);
  assert.match(await enviar('Oi!'), /bot do ConectaDoações.*\n.*cadastro/);
  await enviar('1');
  let resposta;
  for (const valor of ['Ana Souza', 'existente@example.com', '57000-000', 'AL', 'Maceió',
    'Rua das Flores', 'S/N', 'Centro', 'Pular', 'Sim']) {
    resposta = await enviar(valor);
  }
  assert.match(resposta, /Telefone: \+5582999990000/);
  assert.match(await enviar('Confirmar'), /E-mail já cadastrado/);
  assert.match(await enviar('Corrigir'), /Qual campo/);
  assert.match(await enviar('2'), /Qual é seu e-mail/);
  assert.match(await enviar('ana@example.com'), /Município: Maceió/);
  assert.equal(await enviar('Confirmar'), 'Cadastro concluído!');
  assert.match(await enviar('Oi'), /já está vinculada/);
});

test('pede telefone para um LID e cancela sem gravar', async () => {
  const responder = criarCadastro(async rota => {
    assert.equal(rota, '/consulta');
    return { status: 200, texto: 'nova' };
  });
  const enviar = mensagem => responder('123456789@lid', mensagem);
  await enviar('Oi');
  await enviar('1');
  await enviar('Ana Souza');
  assert.match(await enviar('ana@example.com'), /telefone com DDD/);
  assert.match(await enviar('Cancelar'), /Cadastro cancelado/);
  assert.equal(await enviar('Confirmar'), undefined);
});

test('falha na consulta permite tentar novamente', async () => {
  const responder = criarCadastro(async () => ({ status: 503 }));
  assert.match(await responder('123456789@lid', 'Oi'), /tentar de novo/);
});
