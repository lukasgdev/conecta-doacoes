const { randomUUID } = require('node:crypto');

async function listarMateriais(api) {
  const resposta = await api('/catalogo');
  if (resposta.status !== 200) return null;
  if (!resposta.texto) return [];
  return resposta.texto.split('\n').map(linha => {
    const [material, quantidade] = linha.split('|');
    return { material: decodeURIComponent(material.replace(/\+/g, ' ')), quantidade };
  });
}

function linhasMateriais(materiais) {
  return materiais.map(({ material, quantidade }, indice) => `${indice + 1} — ${material} (${quantidade} un.)`);
}

async function mostrarCatalogo(api) {
  const materiais = await listarMateriais(api);
  if (!materiais) return 'Catálogo indisponível. Envie *Voltar* e tente novamente.';
  if (!materiais.length) return 'Ainda não há materiais disponíveis para doação.';
  return ['*Materiais disponíveis para doação*', ...materiais.slice(0, 5)
    .map(({ material, quantidade }) => `• ${material} — ${quantidade} ${quantidade === '1' ? 'unidade' : 'unidades'}`)]
    .join('\n');
}

function consultaPedidos(api) {
  let pagina = 0;
  return async comando => {
    if (comando !== 'mais') return { mensagem: 'Responda *Mais* para continuar a consulta.' };
    const resposta = await api('/solicitacoes', { pagina });
    if (![200, 206].includes(resposta.status)) {
      return { mensagem: 'Solicitações indisponíveis. Responda *Mais* para tentar novamente.' };
    }
    pagina++;
    if (resposta.status === 200) return { mensagem: resposta.texto, fim: true };
    return { mensagem: `${resposta.texto}\n\nResponda *Mais* para ver os pedidos anteriores.` };
  };
}

function novaSolicitacao(api, link, { salvo, salvar, remover }) {
  let pedido = salvo ?? { confirmacao: randomUUID(), itens: [] };
  let retomando = Boolean(salvo);
  let etapa = 'inicio';
  let materiais = [];
  let exibidos = [];
  let mostrandoOutros = false;

  function resumo() {
    if (pedido.aguardandoConfirmacao) {
      return { mensagem: ['Seu pedido aguarda confirmação da gravação.', ...linhasMateriais(pedido.itens),
        'Responda *Confirmar* para verificar e concluir.'].join('\n') };
    }
    const acoes = pedido.itens.length < 20 ? '*Adicionar*, *Confirmar* ou *Cancelar*.' : '*Confirmar* ou *Cancelar*.';
    return { mensagem: ['Confira sua solicitação', ...linhasMateriais(pedido.itens), `Responda ${acoes}`].join('\n') };
  }

  function retomar() {
    const pendente = pedido.pendente ? [`• ${pedido.pendente} — quantidade pendente`] : [];
    return { mensagem: ['Você tem uma solicitação em andamento.',
      ...pedido.itens.map(({ material, quantidade }) => `• ${material} — ${quantidade} un.`),
      ...pendente, '', '1 — Continuar solicitação', '2 — Descartar rascunho e começar outra'].join('\n') };
  }

  function opcoes(outros = false) {
    mostrandoOutros = outros;
    exibidos = outros ? materiais.slice(5) : materiais.slice(0, 5);
    const linhas = exibidos.length ? linhasMateriais(exibidos) : ['Nenhum material nesta lista.'];
    return [outros ? 'Outros materiais disponíveis' : 'Materiais com mais unidades disponíveis', ...linhas,
      `${exibidos.length + 1} — ${outros ? 'Voltar aos cinco primeiros' : 'Outros materiais'}`,
      `${exibidos.length + 2} — Abrir catálogo no site`].join('\n');
  }

  return async comando => {
    if (retomando) {
      if (comando === '1') {
        retomando = false;
        if (pedido.pendente) {
          etapa = 'quantidade';
          return { mensagem: `Quantas unidades de ${pedido.pendente} deseja solicitar?` };
        }
        if (pedido.itens.length) {
          etapa = 'revisar';
          return resumo();
        }
      } else if (comando === '2') {
        remover();
        pedido = { confirmacao: randomUUID(), itens: [] };
        retomando = false;
      } else {
        return retomar();
      }
    }
    if (etapa === 'inicio') {
      etapa = 'material';
      comando = 'principais';
    }
    if (comando === 'ver no site') {
      const endereco = await link();
      return { mensagem: etapa === 'material' ? `${endereco}\n\n${opcoes(mostrandoOutros)}` : endereco };
    }
    if (etapa === 'material') {
      if (comando === 'principais') {
        return carregarPrincipais();
      }
      const opcao = /^\d+$/.test(comando) ? Number(comando) : undefined;
      if (opcao === exibidos.length + 1) return { mensagem: opcoes(!mostrandoOutros) };
      if (opcao === exibidos.length + 2) {
        return { mensagem: `${await link()}\n\n${opcoes(mostrandoOutros)}` };
      }
      if (comando === 'outros') return { mensagem: opcoes(true) };
      const escolhido = exibidos[opcao - 1];
      if (!escolhido) return { mensagem: `Escolha um número da lista.\n\n${opcoes(mostrandoOutros)}` };
      const atualizado = { ...pedido, pendente: escolhido.material };
      salvar(atualizado);
      pedido = atualizado;
      etapa = 'quantidade';
      return { mensagem: `Quantas unidades de ${escolhido.material} deseja solicitar?` };
    }
    if (etapa === 'quantidade') {
      const quantidade = Number(comando);
      if (!/^\d+$/.test(comando) || quantidade < 1 || quantidade > 2147483647) {
        return { mensagem: 'Informe uma quantidade inteira entre 1 e 2147483647.' };
      }
      const atualizado = { confirmacao: pedido.confirmacao,
        itens: [...pedido.itens, { material: pedido.pendente, quantidade }] };
      salvar(atualizado);
      pedido = atualizado;
      etapa = 'revisar';
      return resumo();
    }
    if (comando === 'adicionar' && pedido.itens.length < 20 && !pedido.aguardandoConfirmacao) {
      etapa = 'material';
      return materiais.length ? { mensagem: opcoes() } : carregarPrincipais();
    }
    if (comando !== 'confirmar') return { mensagem: 'Revise o pedido e responda *Confirmar* ou *Cancelar*.' };
    if (!pedido.aguardandoConfirmacao) {
      const atualizado = { ...pedido, aguardandoConfirmacao: true };
      salvar(atualizado);
      pedido = atualizado;
    }
    const dados = { confirmacao: pedido.confirmacao, quantidadeItens: pedido.itens.length };
    pedido.itens.forEach(({ material, quantidade }, indice) => {
      dados[`material${indice}`] = material;
      dados[`quantidade${indice}`] = quantidade;
    });
    const resposta = await api('/solicitacao', dados);
    if (resposta.status === 200) {
      remover();
      return { mensagem: resposta.texto, fim: true };
    }
    if (resposta.status === 400 || resposta.status === 403) {
      const atualizado = { ...pedido, aguardandoConfirmacao: false };
      salvar(atualizado);
      pedido = atualizado;
      return { mensagem: resposta.texto + '\nUse *Cancelar* para começar outro pedido.' };
    }
    return { mensagem: 'Não consegui registrar o pedido. Responda *Confirmar* para tentar novamente.' };
  };

  async function carregarPrincipais() {
    const lista = await listarMateriais(api);
    if (!lista) return { mensagem: 'Estoque indisponível. Responda *Principais* para tentar novamente.' };
    materiais = lista;
    return { mensagem: opcoes() };
  }
}

module.exports = { mostrarCatalogo, consultaPedidos, novaSolicitacao };
