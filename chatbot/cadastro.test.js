const assert = require('node:assert/strict');
const { test } = require('node:test');
const { criarCadastro } = require('./cadastro');
const { criarIdentidadeWhatsApp } = require('./identidade-whatsapp');
const siteDisponivel = { status: 200, texto: 'https://conecta.example.com' };
const linkCatalogo = { status: 200, texto: `${siteDisponivel.texto}/acesso-whatsapp#${'a'.repeat(43)}` };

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
  assert.match(await enviar('Confirmar'), /^Cadastro concluído!\n\n1 — Ver catálogo\n2 — Minhas solicitações\n3 — Nova solicitação\n4 — Atualizar cadastro$/);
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

test('consulta o vínculo com o número do remetente resolvido pelo WhatsApp', async () => {
  const conversa = '123456789@lid';
  const consultas = [];
  const responder = criarCadastro(async (rota, dados) => {
    assert.equal(rota, '/consulta');
    consultas.push(dados);
    return dados.remetente ? { status: 200, texto: 'cadastrada' }
      : { status: 200, texto: 'nova', motivoVinculo: 'SEM_TELEFONE' };
  }, {
    resolverTelefone: async () => '5582999990000@c.us',
  });
  assert.match(await responder(conversa, 'Meu número é 5511999999999'), /cadastro de beneficiário está vinculado/);
  assert.deepEqual(consultas, [{ conversa }, { conversa, remetente: '5582999990000@c.us' }]);
});

test('usa o telefone do remetente fornecido no evento sem consultar um número digitado no chat', async () => {
  const conversa = '123456789@lid';
  const responder = criarCadastro(async (rota, dados) => {
    assert.equal(rota, '/consulta');
    assert.deepEqual(dados, { conversa, remetente: '5582999990000@c.us' });
    return { status: 200, texto: 'cadastrada' };
  }, {
    resolverTelefone: () => assert.fail('O evento já identifica o telefone'),
  });
  assert.match(await responder(conversa, 'Meu número é outro', { _serialized: '5582999990000@c.us' }),
    /cadastro de beneficiário está vinculado/);
});

function simularConsultaWhatsApp(obterResultado, consultarMapa = async () => ({})) {
  return criarIdentidadeWhatsApp({
    getPnLidEntry: consultarMapa,
    page: {
      async evaluate(operacao, id) {
        const executar = new Function('globalThis', 'id', `return (${operacao})(id);`);
        return executar({ WPP: { contact: { queryWidExists: obterResultado } } }, id);
      },
    },
  });
}

test('resolve o telefone de um LID fora do cache somente quando a consulta confirma o mesmo LID', async () => {
  const conversa = '123456789@lid';
  const remetente = '5582999990000@c.us';
  let lid = conversa;
  const identidade = simularConsultaWhatsApp(async id => {
    assert.equal(id, conversa);
    return { wid: { _serialized: remetente }, lid: { _serialized: lid } };
  });
  assert.equal(await identidade.resolverTelefone(conversa), remetente);
  lid = '987654321@lid';
  assert.equal(await identidade.resolverTelefone(conversa), undefined);
});

test('só consulta o banco pela variante brasileira se o WhatsApp confirmar o remetente', async () => {
  const conversa = '558287654321@c.us';
  const variante = '5582987654321@c.us';
  let retornoWhatsApp = variante;
  let motivo = 'SEM_CORRESPONDENCIA';
  const consultas = [];
  const identidade = simularConsultaWhatsApp(async id => {
    assert.equal(id, variante);
    return { wid: { _serialized: retornoWhatsApp } };
  });
  const responder = criarCadastro(async (rota, dados) => {
    assert.equal(rota, '/consulta');
    consultas.push(dados);
    return dados.varianteConfirmada ? { status: 200, texto: 'cadastrada' }
      : { status: 200, texto: 'nova', motivoVinculo: motivo };
  }, identidade);
  assert.match(await responder(conversa, 'Olá'), /Cadastrar pelo site/);
  assert.deepEqual(consultas.splice(0), [{ conversa }]);
  retornoWhatsApp = conversa;
  motivo = 'CORRESPONDENCIA_AMBIGUA';
  assert.match(await responder(conversa, 'Menu'), /Cadastrar pelo site/);
  assert.deepEqual(consultas.splice(0), [{ conversa }]);
  motivo = 'SEM_CORRESPONDENCIA';
  assert.match(await responder(conversa, 'Menu'), /cadastro de beneficiário está vinculado/);
  assert.deepEqual(consultas, [{ conversa }, { conversa, varianteConfirmada: variante }]);
});

test('reconsulta o banco depois de abrir o cadastro pelo site na mesma conversa', async () => {
  const conversa = '5582999990000@c.us';
  let cadastrada = false;
  const responder = criarCadastro(async rota => {
    if (rota === '/site') return siteDisponivel;
    assert.equal(rota, '/consulta');
    return { status: 200, texto: cadastrada ? 'cadastrada' : 'nova' };
  });
  assert.match(await responder(conversa, 'Olá'), /Cadastrar pelo site/);
  assert.match(await responder(conversa, '2'), /\/cadastro/);
  cadastrada = true;
  assert.match(await responder(conversa, 'Terminei o cadastro'), /cadastro de beneficiário está vinculado/);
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
  assert.match(await enviar('Confirmar'), /^Cadastro concluído!\n\n1 — Ver catálogo\n2 — Minhas solicitações\n3 — Nova solicitação\n4 — Atualizar cadastro$/);
});

test('abre o catálogo e conclui pedido com itens das duas listas preservando o rascunho', async () => {
  const materiais = 'Caderno|50\nCaneta|40\nR%C3%A9gua|30\nL%C3%A1pis|20\nBorracha|10\nPapel|2';
  let primeiraConfirmacao;
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/catalogo') return { status: 200, texto: materiais };
    if (rota === '/acesso-site') {
      assert.equal(dados.conversa, '123456789@lid');
      return linkCatalogo;
    }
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
  assert.match(catalogo, /Caderno — 50 unidades[\s\S]*Borracha — 10 unidades\n• Papel — 2 unidades[\s\S]*Mais opções/);
  assert.doesNotMatch(catalogo, /Minhas solicitações|Atualizar cadastro/);
  assert.match(await enviar('1'), /uso único.*5 minutos[\s\S]*\/acesso-whatsapp#[a-z]{43}[\s\S]*Mais opções/);
  assert.match(await enviar('2'), /Minhas solicitações[\s\S]*Atualizar cadastro/);
  assert.match(await enviar('2'), /Borracha \(10 un.\)\n6 — Papel \(2 un.\)\n7 — Abrir catálogo no site\n\n0 — Voltar/);
  assert.match(await enviar('7'), /acesso-whatsapp#/);
  await enviar('1');
  assert.match(await enviar('ver no site'), /acesso-whatsapp#/);
  await enviar('3');
  const lista = await enviar('Adicionar');
  assert.doesNotMatch(lista, /Outros materiais/);
  assert.match(await enviar('7'), /acesso-whatsapp#[\s\S]*6 — Papel/);
  assert.match(await enviar('6'), /Quantas unidades de Papel/);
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
  assert.match(await enviar('3'), /1 — Caderno \(10 un.\)\n2 — Abrir catálogo no site/);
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
    if (rota === '/acesso-site') return linkCatalogo;
    return { status: 200, texto: '' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');
  assert.match(await enviar('3'), /Nenhum material.*\n1 — Abrir catálogo no site/);
  assert.match(await enviar('1'), /acesso-whatsapp#/);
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

test('mostra até 10 materiais e oferece Mostrar mais no catálogo e na solicitação', async () => {
  const materiais = Array.from({ length: 12 }, (_, i) => `Item${String(i + 1).padStart(2, '0')}|${20 - i}`).join('\n');
  const responder = criarCadastro(async (rota, dados) => {
    if (rota === '/consulta') return { status: 200, texto: 'cadastrada' };
    if (rota === '/catalogo') return { status: 200, texto: materiais };
    if (rota === '/acesso-site') return linkCatalogo;
    assert.equal(rota, '/solicitacao');
    assert.deepEqual([dados.material0, dados.quantidade0], ['Item12', 1]);
    return { status: 200, texto: 'Solicitação #9 registrada.' };
  });
  const enviar = texto => responder('123456789@lid', texto);
  await enviar('Oi');

  const catalogo = await enviar('1');
  assert.match(catalogo, /Item10 — 11 unidades\n\n1 — Ver catálogo no site\n2 — Mais opções\n3 — Mostrar mais$/);
  assert.doesNotMatch(catalogo, /Item11/);
  const restante = await enviar('Mostrar mais');
  assert.match(restante, /^\*Mais materiais disponíveis\*\n• Item11 — 10 unidades\n• Item12 — 9 unidades\n\n1 — Ver/);
  assert.doesNotMatch(restante, /Item10|Mostrar mais/);
  assert.match(await enviar('2'), /Nova solicitação/);

  const lista = await enviar('2');
  assert.match(lista, /10 — Item10 \(11 un.\)\n11 — Mostrar mais\n12 — Abrir catálogo no site\n\n0 — Voltar/);
  assert.doesNotMatch(lista, /Item11/);
  assert.match(await enviar('12'), /acesso-whatsapp#[\s\S]*11 — Mostrar mais/);
  const mais = await enviar('11');
  assert.match(mais, /^Mais materiais disponíveis\n11 — Item11 \(10 un.\)\n12 — Item12 \(9 un.\)\n13 — Abrir catálogo no site/);
  assert.doesNotMatch(mais, /Item10|Mostrar mais/);
  assert.match(await enviar('12'), /Quantas unidades de Item12/);
  assert.match(await enviar('1'), /Item12 \(1 un.\)/);
  assert.match(await enviar('Adicionar'), /11 — Mostrar mais/);
  await enviar('0');
});
