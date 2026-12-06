const assert = require('node:assert/strict');
const { test } = require('node:test');
const { criarCadastro } = require('./cadastro');
const siteDisponivel = { status: 200, texto: 'https://conecta.example.com' };

test('conclui o cadastro depois de corrigir o e-mail e reconhece o vínculo', async () => {
  const conversa = '5582999990000@c.us';
  let cadastrada = false;
  const responder = criarCadastro(async (rota, campos) => {
    assert.equal(campos.conversa, conversa);
    if (rota === '/consulta') {
      return { status: 200, texto: cadastrada ? 'cadastrada' : 'nova' };
    }
    if (rota === '/cadastro/validar') {
      return campos.valor === 'existente@example.com' ? { status: 409, texto: 'E-mail já cadastrado.' }
        : { status: 200, texto: 'valido' };
    }
    assert.equal(campos.telefone, '+5582999990000');
    assert.equal(campos.receberAvisos, true);
    assert.equal(campos.complemento, '');
    assert.equal(campos.email, 'ana@example.com');
    assert.equal(campos.municipio, 'Maceió');
    cadastrada = true;
    return { status: 200, texto: 'Cadastro concluído!' };
  });
  const enviar = mensagem => responder(conversa, mensagem);
  assert.match(await enviar('Bom dia'), /bot do ConectaDoações.*\n.*Cadastrar pelo WhatsApp/);
  await enviar('1');
  await enviar('Ana Souza');
  assert.match(await enviar('existente@example.com'), /E-mail já cadastrado.*\n.*Qual é seu e-mail/);
  assert.match(await enviar('ana@example.com'), /CEP/);
  let resposta;
  for (const valor of ['57000-000', 'AL', 'Maceió',
    'Rua das Flores', 'S/N', 'Centro', 'Pular', 'Sim']) {
    resposta = await enviar(valor);
  }
  assert.match(resposta, /Telefone: \+5582999990000/);
  assert.match(await enviar('Corrigir'), /Qual campo/);
  assert.match(await enviar('2'), /Qual é seu e-mail/);
  assert.match(await enviar('ana@example.com'), /Município: Maceió/);
  assert.equal(await enviar('Confirmar'), 'Cadastro concluído!');
  assert.match(await enviar('Oi'), /Seu cadastro de beneficiário está vinculado/);
});

test('pede telefone para um LID e cancela sem gravar', async () => {
  const responder = criarCadastro(async rota => {
    if (rota === '/cadastro/validar') return { status: 200, texto: 'valido' };
    assert.equal(rota, '/consulta');
    return { status: 200, texto: 'nova' };
  });
  const enviar = mensagem => responder('123456789@lid', mensagem);
  await enviar('Oi');
  await enviar('1');
  await enviar('Ana Souza');
  assert.match(await enviar('ana@example.com'), /telefone com DDD/);
  assert.match(await enviar('Cancelar'), /Cadastro cancelado/);
  assert.match(await enviar('Confirmar'), /Cadastrar pelo WhatsApp/);
});

test('falha na consulta permite tentar novamente', async () => {
  const responder = criarCadastro(async () => ({ status: 503 }));
  assert.match(await responder('123456789@lid', 'Oi'), /tentar de novo/);
});

test('oferece link de cadastro no site e usa o código para vincular uma conta', async () => {
  const codigo = 'd65845e9-7975-4196-915d-f2ed1e6f5e71';
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'nova' };
    if (rota === '/site') return siteDisponivel;
    assert.equal(rota, '/vinculo');
    assert.equal(dados.codigo, codigo);
    return { status: 200, texto: 'Conta vinculada com sucesso!' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  assert.match(await enviar('Ajuda'), /Vincular conta do site/);
  assert.match(await enviar('2'), /https:\/\/conecta.example.com\/cadastro/);
  assert.match(await enviar('3'), /gere o código[\s\S]*\n\nhttps:\/\/conecta\.example\.com\/entrar\n\n.*Voltar/);
  assert.match(await enviar(codigo), /Conta vinculada.*\n.*Ver catálogo/);
});

test('permite sair do vínculo e escolher os dois canais de cadastro', async () => {
  const responder = criarCadastro(async rota => {
    if (rota === '/vinculo') return { status: 409, texto: 'Código inválido, expirado ou conta já vinculada.' };
    if (rota === '/site') return siteDisponivel;
    assert.equal(rota, '/consulta');
    return { status: 200, texto: 'nova' };
  });
  const enviar = texto => responder('5582999990000@c.us', texto);
  await enviar('Olá');
  await enviar('3');
  assert.match(await enviar('errado'), /inválido.*\n.*Voltar/);
  assert.match(await enviar('d65845e9-7975-4196-915d-f2ed1e6f5e71'), /expirado.*\n.*Voltar/);
  assert.match(await enviar('Voltar'), /Cadastrar pelo site/);
  await enviar('3');
  assert.match(await enviar('2'), /\/cadastro/);
  await enviar('3');
  assert.match(await enviar('Menu'), /Cadastrar pelo WhatsApp/);
  await enviar('3');
  assert.match(await enviar('Cancelar'), /Vínculo cancelado/);
  await enviar('3');
  assert.match(await enviar('1'), /nome completo/);
});

test('permite pular e-mail depois de corrigir a entrada e conclui o cadastro', async () => {
  const responder = criarCadastro(async (rota, campos) => {
    if (rota === '/consulta') return { status: 200, texto: 'nova' };
    if (rota === '/cadastro/validar') {
      return campos.valor === 'ana' ? { status: 422, texto: 'Informe um e-mail válido.' }
        : { status: 200, texto: 'valido' };
    }
    assert.equal(rota, '/cadastro');
    assert.equal(campos.email, '');
    assert.equal(campos.nome, 'Ana Souza');
    return { status: 200, texto: 'Cadastro concluído!' };
  });
  const enviar = texto => responder('5582999990000@c.us', texto);
  await enviar('Olá');
  await enviar('1');
  assert.match(await enviar('Ana Souza'), /e-mail.*Pular/);
  assert.match(await enviar('ana'), /e-mail válido/);
  assert.match(await enviar('Pular'), /CEP/);
  for (const valor of ['57000-000', 'AL', 'Maceió', 'Rua das Flores', 'S/N', 'Centro', 'Pular']) {
    await enviar(valor);
  }
  assert.match(await enviar('Não'), /E-mail: não informado/);
  assert.equal(await enviar('Confirmar'), 'Cadastro concluído!');
});

test('abre o catálogo e conclui pedido com itens das duas listas preservando o rascunho', async () => {
  const materiais = 'Caderno|50\nCaneta|40\nR%C3%A9gua|30\nL%C3%A1pis|20\nBorracha|10\nPapel|2';
  let primeiraConfirmacao;
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/catalogo') return { status: 200, texto: materiais };
    if (rota === '/site') return siteDisponivel;
    assert.equal(rota, '/solicitacao');
    assert.equal(dados.quantidadeItens, 2);
    assert.deepEqual([dados.material0, dados.quantidade0, dados.material1, dados.quantidade1],
      ['Caderno', 3, 'Papel', 2]);
    if (!primeiraConfirmacao) {
      primeiraConfirmacao = dados.confirmacao;
      return { status: 503 };
    }
    assert.equal(dados.confirmacao, primeiraConfirmacao);
    return { status: 200, texto: 'Solicitação #8 registrada.' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  const inicio = await enviar('Bom dia');
  assert.match(inicio, /1 — Ver catálogo/);
  assert.match(inicio, /2 — Minhas solicitações\n3 — Nova solicitação\n4 — Atualizar cadastro/);
  const catalogo = await enviar('1');
  assert.match(catalogo, /Caderno — 50 unidades[\s\S]*Borracha — 10 unidades[\s\S]*Mais opções/);
  assert.doesNotMatch(catalogo, /Papel|Minhas solicitações|Atualizar cadastro/);
  assert.match(await enviar('1'), /\/area-beneficiario[\s\S]*Mais opções/);
  assert.match(await enviar('2'), /Minhas solicitações[\s\S]*Atualizar cadastro/);
  assert.match(await enviar('2'), /Borracha[\s\S]*6 — Outros materiais\n7 — Abrir catálogo no site\n\n0 — Voltar/);
  assert.match(await enviar('7'), /area-beneficiario/);
  await enviar('1');
  assert.match(await enviar('ver no site'), /area-beneficiario/);
  await enviar('3');
  await enviar('Adicionar');
  assert.match(await enviar('6'), /1 — Papel.*\n2 — Voltar aos cinco primeiros\n3 — Abrir catálogo no site/);
  assert.match(await enviar('3'), /area-beneficiario[\s\S]*1 — Papel/);
  await enviar('1');
  assert.match(await enviar('2'), /Caderno \(3 un.\)/);
  assert.match(await enviar('Confirmar'), /tentar novamente/);
  assert.match(await enviar('Confirmar'), /Solicitação #8 registrada/);
});

test('mantém a etapa quando o Java rejeita o campo e pede município ao mudar a UF', async () => {
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'nova' };
    assert.equal(rota, '/cadastro/validar');
    if (dados.valor === 'falha') return { status: 503 };
    if (['123', 'XX', 'Recife'].includes(dados.valor) && dados.estado !== 'PE') {
      return { status: 422, texto: 'Campo inválido.' };
    }
    if (dados.campo === 'estado' && dados.valor === 'PE' && dados.municipio === 'Maceió') {
      return { status: 200, texto: 'revisar-municipio' };
    }
    return { status: 200, texto: 'valido' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');
  await enviar('1');
  for (const resposta of ['Ana Souza', 'Pular']) await enviar(resposta);
  assert.match(await enviar('123'), /inválido.*\n.*telefone/);
  await enviar('82999990000');
  assert.match(await enviar('falha'), /validar agora.*\n.*CEP/);
  assert.match(await enviar('123'), /inválido.*\n.*CEP/);
  await enviar('57000000');
  assert.match(await enviar('XX'), /inválido.*\n.*estado/);
  await enviar('AL');
  assert.match(await enviar('Recife'), /inválido.*\n.*município/);
  for (const resposta of ['Maceió', 'Rua A', '5', 'Centro', 'Pular', 'Não']) await enviar(resposta);
  await enviar('Corrigir');
  await enviar('5');
  assert.match(await enviar('PE'), /município da nova UF/);
  const resumo = await enviar('Recife');
  assert.match(resumo, /UF: PE\nMunicípio: Recife\nLogradouro: Rua A/);
});

test('volta ao menu durante a quantidade e retoma o item sem gravar', async () => {
  const responder = criarCadastro(async rota => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    assert.equal(rota, '/catalogo');
    return { status: 200, texto: 'Caderno|10' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');
  assert.match(await enviar('3'), /2 — Outros materiais\n3 — Abrir catálogo no site/);
  assert.match(await enviar('2'), /Nenhum material.*\n1 — Voltar aos cinco primeiros\n2 — Abrir catálogo no site/);
  await enviar('1');
  assert.match(await enviar('1'), /Quantas unidades de Caderno/);
  assert.match(await enviar('0'), /3 — Nova solicitação/);
  assert.match(await enviar('3'), /Caderno — quantidade pendente/);
  await enviar('1');
  await enviar('2');
  assert.match(await enviar('Voltar'), /3 — Nova solicitação/);
  assert.match(await enviar('3'), /Caderno — 2 un./);
  assert.match(await enviar('Menu'), /3 — Nova solicitação/);
});

test('oferece atalhos numerados mesmo quando o estoque está vazio', async () => {
  const responder = criarCadastro(async rota => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/site') return siteDisponivel;
    return { status: 200, texto: '' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');
  assert.match(await enviar('3'), /Nenhum material.*\n1 — Outros materiais\n2 — Abrir catálogo no site/);
  assert.match(await enviar('2'), /area-beneficiario/);
  assert.match(await enviar('0'), /1 — Ver catálogo/);
});

test('usa o endereço atual e nunca envia localhost quando o túnel cai', async () => {
  let endereco = '';
  const responder = criarCadastro(async rota => {
    if (rota === '/consulta') return { status: 200, texto: 'nova' };
    assert.equal(rota, '/site');
    return { status: 200, texto: endereco };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');
  assert.match(await enviar('2'), /indisponível/);
  endereco = 'https://primeiro.trycloudflare.com';
  assert.match(await enviar('2'), /\n\nhttps:\/\/primeiro\.trycloudflare\.com\/cadastro\?cadastro=BENEFICIARIO$/);
  endereco = 'https://novo.trycloudflare.com';
  assert.match(await enviar('2'), /\n\nhttps:\/\/novo\.trycloudflare\.com\/cadastro/);
  endereco = 'http://localhost:8080';
  const resposta = await enviar('2');
  assert.match(resposta, /indisponível/);
  assert.doesNotMatch(resposta, /localhost/);
});

test('pagina o histórico e envia só o campo editado no perfil', async () => {
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/catalogo') return { status: 200, texto: 'Caderno|1' };
    if (rota === '/solicitacoes') {
      return { status: dados.pagina === 0 ? 206 : 200, texto: 'Pedido ' + dados.pagina };
    }
    assert.equal(rota, '/perfil');
    assert.deepEqual(dados, { conversa: '123456789@lid', email: 'novo@example.com' });
    return { status: 200, texto: 'Cadastro atualizado!' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Bom dia');
  assert.match(await enviar('1'), /Caderno — 1 unidade\n/);
  await enviar('2');
  assert.match(await enviar('1'), /Pedido 0.*\n\nResponda \*Mais\*/);
  assert.match(await enviar('Mais'), /Pedido 1/);
  await enviar('3');
  await enviar('2');
  assert.match(await enviar('novo@example.com'), /Confira a alteração/);
  assert.match(await enviar('Confirmar'), /Cadastro atualizado/);
});

test('catálogo vazio mantém as opções e voltar atualiza o estoque', async () => {
  let consultas = 0;
  const responder = criarCadastro(async rota => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    assert.equal(rota, '/catalogo');
    consultas++;
    return { status: 200, texto: consultas === 1 ? '' : 'Caderno|2' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Olá');
  assert.match(await enviar('1'), /Ainda não há materiais[\s\S]*Ver catálogo no site[\s\S]*Mais opções/);
  await enviar('2');
  assert.match(await enviar('4'), /Caderno — 2 unidades/);
});

test('permite abrir histórico, novo pedido e edição direto pelo menu inicial', async () => {
  const responder = criarCadastro(async rota => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/solicitacoes') return { status: 200, texto: 'Você ainda não tem solicitações.' };
    assert.equal(rota, '/catalogo');
    return { status: 200, texto: 'Caderno|2' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Olá');
  assert.match(await enviar('2'), /ainda não tem solicitações/);
  assert.match(await enviar('3'), /Caderno/);
  assert.match(await enviar('Cancelar'), /1 — Ver catálogo/);
  assert.match(await enviar('4'), /O que deseja atualizar/);
});
