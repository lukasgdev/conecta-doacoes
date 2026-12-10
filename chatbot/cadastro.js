const { mostrarCatalogo, consultaPedidos, novaSolicitacao } = require('./solicitacoes');
const { criarRascunhos } = require('./rascunhos');
const { idDeTelefone } = require('./identidade-whatsapp');

const apresentacao = 'Olá! Sou o bot do ConectaDoações. Aqui você pode solicitar materiais escolares doados e acompanhar seus pedidos.';
const oferta = '1 — Cadastrar pelo WhatsApp\n2 — Cadastrar pelo site\n3 — Vincular conta do site';
const menuBeneficiario = '1 — Ver catálogo\n2 — Minhas solicitações\n3 — Nova solicitação\n4 — Atualizar cadastro';
const opcoesCatalogo = '1 — Ver catálogo no site\n2 — Mais opções';
const opcoesDoCatalogo = rascunho => (rascunho.restante ? `${opcoesCatalogo}\n3 — Mostrar mais` : opcoesCatalogo);
const menuOutrasOpcoes = 'O que você quer fazer?\n\n1 — Minhas solicitações\n2 — Nova solicitação\n3 — Atualizar cadastro\n4 — Voltar ao catálogo';
const formatoEmail = /^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/;
const campos = [
  ['nome', 'Nome completo', 'Qual é seu nome completo?'],
  ['email', 'E-mail', 'Qual é seu e-mail? Se preferir continuar sem e-mail, responda *Pular*.'],
  ['telefone', 'Telefone', 'Qual é seu telefone com DDD?'],
  ['cep', 'CEP', 'Qual é o CEP do seu endereço?'],
  ['estado', 'UF', 'Qual é a sigla do seu estado? Exemplo: AL.'],
  ['municipio', 'Município', 'Qual é seu município?'],
  ['logradouro', 'Logradouro', 'Qual é o nome da sua rua ou avenida?'],
  ['numero', 'Número', 'Qual é o número do endereço? Se não tiver, responda *S/N*.'],
  ['bairro', 'Bairro', 'Qual é seu bairro?'],
  ['complemento', 'Complemento', 'Qual é o complemento? Se preferir, responda *Pular*.'],
  ['receberAvisos', 'Avisos de aceite', 'Você quer receber avisos de aceite pelo WhatsApp? Responda *Sim* ou *Não*.'],
];

function proximoCampo(rascunho) {
  return campos.find(([chave]) => !Object.hasOwn(rascunho.dados, chave));
}

function resumo(rascunho) {
  const linhas = campos.map(([chave, rotulo]) => {
    const valor = rascunho.dados[chave];
    return `${rotulo}: ${exibirValor(chave, valor)}`;
  });
  return ['Confira seu cadastro de beneficiário.', ...linhas,
    'Responda *Confirmar*, *Corrigir* ou *Cancelar*.'].join('\n');
}

function retomarCadastro(dados) {
  const preenchidos = campos.filter(([chave]) => Object.hasOwn(dados, chave) && dados[chave] !== '')
    .map(([, rotulo]) => rotulo);
  const progresso = preenchidos.length ? `\nCampos preenchidos: ${preenchidos.join(', ')}.` : '';
  return `Você já iniciou um cadastro pelo WhatsApp.${progresso}\n\n1 — Continuar cadastro\n2 — Descartar rascunho\n3 — Ver outras opções de cadastro`;
}

function opcoesDeCorrecao() {
  return ['Qual campo deseja corrigir?', ...campos.map(([, rotulo], indice) => `${indice + 1} — ${rotulo}`),
    'Responda com o número do campo ou *Voltar*.'].join('\n');
}

function editarPerfil(api) {
  const grupos = [['nome'], ['email'], ['cep', 'estado', 'municipio', 'logradouro', 'numero', 'bairro', 'complemento'],
    ['receberAvisos']];
  const menu = 'O que deseja atualizar?\n1 — Nome\n2 — E-mail\n3 — Endereço\n4 — Avisos de aceite';
  let selecao;
  let indice = 0;
  let valores = {};
  return async (comando, texto) => {
    if (!selecao) {
      const grupo = /^[1-4]$/.test(comando) ? grupos[Number(comando) - 1] : undefined;
      if (!grupo) return { mensagem: menu };
      selecao = grupo.map(chave => chave === 'email' ? ['email', 'E-mail', 'Qual é o novo e-mail?']
        : campos.find(campo => campo[0] === chave));
      return { mensagem: selecao[0][2] };
    }
    if (indice < selecao.length) {
      const [chave, , pergunta] = selecao[indice];
      if (!texto || texto.length > 254 || (chave === 'receberAvisos' && !['sim', 'não', 'nao'].includes(comando))) {
        return { mensagem: pergunta };
      }
      if (chave === 'email' && !formatoEmail.test(texto)) return { mensagem: 'Informe um e-mail válido.' };
      valores[chave] = valorDoCampo(chave, texto, comando);
      indice++;
      if (indice < selecao.length) return { mensagem: selecao[indice][2] };
      const alteracoes = selecao.map(([campo, rotulo]) => `${rotulo}: ${exibirValor(campo, valores[campo])}`);
      return { mensagem: ['Confira a alteração', ...alteracoes,
        'Responda *Confirmar*, *Corrigir* ou *Cancelar*.'].join('\n') };
    }
    if (comando === 'corrigir') {
      indice = 0;
      valores = {};
      return { mensagem: selecao[0][2] };
    }
    if (comando !== 'confirmar') return { mensagem: 'Responda *Confirmar*, *Corrigir* ou *Cancelar*.' };
    const resposta = await api('/perfil', valores);
    if (resposta.status === 200) return { mensagem: resposta.texto, fim: true };
    if ([400, 409, 422].includes(resposta.status)) {
      return { mensagem: `${resposta.texto}\nUse *Corrigir* para refazer a alteração.` };
    }
    if (resposta.status === 403) return { mensagem: resposta.texto, fim: true };
    return { mensagem: 'Cadastro indisponível. Responda *Confirmar* para tentar novamente.' };
  };
}

function valorDoCampo(chave, texto, comando) {
  if (chave === 'receberAvisos') return comando === 'sim';
  return ['complemento', 'email'].includes(chave) && comando === 'pular' ? '' : texto;
}

function exibirValor(chave, valor) {
  if (chave === 'email' && !valor) return 'não informado';
  return chave === 'receberAvisos' ? (valor ? 'Sim' : 'Não') : (valor || '—');
}

function criarCadastro(api, {
  resolverTelefone, confirmarVariante, informarFalhaVinculo, rascunhos: armazenamento = criarRascunhos(),
} = {}) {
  const rascunhos = new Map();
  const siteIndisponivel = 'O acesso ao site pelo celular está indisponível no momento. Tente novamente mais tarde.';
  const trocarVinculo = 'Responda *Voltar* para escolher outra opção, *1* para cadastrar pelo WhatsApp ou *2* para abrir o cadastro no site.';

  function urlPublica(resposta) {
    if (resposta.status !== 200 || !resposta.texto) return null;
    try {
      const endereco = new URL(resposta.texto);
      if (endereco.protocol === 'https:' && !endereco.username && !endereco.password &&
          endereco.hostname !== 'localhost' && !endereco.hostname.startsWith('127.') && endereco.hostname !== '[::1]') {
        return endereco;
      }
    } catch {
      // Uma URL inválida recebe a mesma mensagem de indisponibilidade.
    }
    return null;
  }

  async function linkSite(instrucao, caminho) {
    const endereco = urlPublica(await api('/site', {}));
    return endereco ? `${instrucao}\n\n${new URL(caminho, endereco)}` : siteIndisponivel;
  }

  async function catalogoSite(conversa) {
    const endereco = urlPublica(await api('/acesso-site', { conversa }));
    if (endereco?.pathname === '/acesso-whatsapp' && /^#[A-Za-z0-9_-]{43}$/.test(endereco.hash)) {
      return `Toque para abrir o catálogo. Este link é de uso único e vale por 5 minutos.\n\n${endereco}`;
    }
    return siteIndisponivel;
  }

  async function identificarRemetente(conversa) {
    try {
      const remetente = conversa.endsWith('@lid') ? await resolverTelefone?.(conversa) : conversa;
      return idDeTelefone(remetente);
    } catch {
      return undefined;
    }
  }

  async function responder(conversa, mensagem, idRemetente) {
    const texto = mensagem.trim();
    const comando = texto.toLowerCase();
    const rascunho = rascunhos.get(conversa);
    if (comando === 'teste conecta') {
      return 'ConectaDoações conectado com sucesso.';
    }
    if (rascunho?.tipo === 'solicitacao' && ['0', 'voltar', 'menu'].includes(comando)) {
      rascunhos.set(conversa, { etapa: 'beneficiario' });
      return menuBeneficiario;
    }
    if (comando === 'cancelar' && rascunho) {
      if (rascunho.etapa === 'fluxo' || rascunho.etapa === 'opcoes') {
        if (rascunho.tipo === 'solicitacao') armazenamento.remover(conversa, 'solicitacao');
        const etapa = rascunho.voltar ?? 'opcoes';
        rascunhos.set(conversa, { etapa });
        return `Operação cancelada.\n\n${etapa === 'beneficiario' ? menuBeneficiario : menuOutrasOpcoes}`;
      }
      if (['retomar-cadastro', 'preencher', 'escolher', 'revisar'].includes(rascunho.etapa)) {
        armazenamento.remover(conversa, 'cadastro');
      }
      if (['catalogo', 'beneficiario'].includes(rascunho.etapa)) {
        rascunhos.set(conversa, { etapa: 'beneficiario' });
        return `Operação cancelada.\n${menuBeneficiario}`;
      }
      rascunhos.set(conversa, { etapa: 'menu', dados: {} });
      const operacao = rascunho.etapa === 'vincular' ? 'Vínculo cancelado.' : 'Cadastro cancelado.';
      return `${operacao}\n${oferta}`;
    }
    const voltarAoInicio = !rascunho || comando === 'menu' || (/^oi[.!?]*$/.test(comando) &&
      ['menu', 'beneficiario'].includes(rascunho.etapa));
    const conversaComLid = conversa.endsWith('@lid');
    let remetente = idDeTelefone(conversaComLid ? idRemetente : conversa);
    if (voltarAoInicio || rascunho.etapa === 'menu') {
      let camposConsulta = conversaComLid && remetente ? { conversa, remetente } : { conversa };
      let consulta = await api('/consulta', camposConsulta);
      if (consulta.motivoVinculo === 'SEM_TELEFONE' && conversaComLid && !remetente) {
        remetente = await identificarRemetente(conversa);
        if (remetente) {
          camposConsulta = { conversa, remetente };
          consulta = await api('/consulta', camposConsulta);
        }
      }
      if (consulta.motivoVinculo === 'SEM_CORRESPONDENCIA' && remetente) {
        const varianteConfirmada = await confirmarVariante?.(conversa, remetente);
        if (varianteConfirmada) consulta = await api('/consulta', { ...camposConsulta, varianteConfirmada });
      }
      if (consulta.status !== 200 || !['nova', 'cadastrada'].includes(consulta.texto)) {
        return 'Não consegui consultar o cadastro. Envie uma mensagem para tentar de novo.';
      }
      if (consulta.texto === 'cadastrada') {
        armazenamento.remover(conversa, 'cadastro');
        rascunhos.set(conversa, { etapa: 'beneficiario' });
        return `Olá! Seu cadastro de beneficiário está vinculado ao ConectaDoações.\n\n${menuBeneficiario}`;
      }
      informarFalhaVinculo?.(consulta.motivoVinculo);
      if (voltarAoInicio) {
        const salvo = armazenamento.ler(conversa, 'cadastro');
        if (salvo) {
          rascunhos.set(conversa, { etapa: 'retomar-cadastro', dados: salvo });
          return retomarCadastro(salvo);
        }
        rascunhos.set(conversa, { etapa: 'menu', dados: {} });
        return `${apresentacao}\n${oferta}`;
      }
    }
    const chamar = (rota, dados) => api(rota, { ...dados, conversa });
    if (rascunho.etapa === 'catalogo') {
      if (['1', 'ver no site', 'ver catálogo no site', 'ver catalogo no site'].includes(comando)) {
        return `${await catalogoSite(conversa)}\n\n${opcoesDoCatalogo(rascunho)}`;
      }
      if (rascunho.restante && ['3', 'mostrar mais'].includes(comando)) {
        const restante = rascunho.restante;
        delete rascunho.restante;
        return `${restante}\n\n${opcoesCatalogo}`;
      }
      if (['2', 'mais opções', 'mais opcoes'].includes(comando)) {
        rascunho.etapa = 'opcoes';
        return menuOutrasOpcoes;
      }
      if (comando === 'voltar') {
        rascunho.etapa = 'beneficiario';
        return menuBeneficiario;
      }
      return opcoesDoCatalogo(rascunho);
    }
    if (['beneficiario', 'opcoes'].includes(rascunho.etapa)) {
      const menuPrincipal = rascunho.etapa === 'beneficiario';
      const abrirCatalogo = menuPrincipal ? ['1', 'ver catálogo', 'ver catalogo']
        : ['4', 'voltar', 'voltar ao catálogo', 'voltar ao catalogo'];
      if (abrirCatalogo.includes(comando)) {
        const catalogo = await mostrarCatalogo(chamar);
        rascunho.etapa = 'catalogo';
        rascunho.restante = catalogo.restante;
        return `${catalogo.mensagem}\n\n${opcoesDoCatalogo(rascunho)}`;
      }
      const fluxos = {
        [menuPrincipal ? '2' : '1']: () => [consultaPedidos(chamar), 'mais'],
        [menuPrincipal ? '3' : '2']: () => [novaSolicitacao(chamar, () => catalogoSite(conversa), {
          salvo: armazenamento.ler(conversa, 'solicitacao'),
          salvar: dados => armazenamento.salvar(conversa, 'solicitacao', dados),
          remover: () => armazenamento.remover(conversa, 'solicitacao'),
        }), '', 'solicitacao'],
        [menuPrincipal ? '4' : '3']: () => [editarPerfil(chamar), ''],
      };
      const menu = menuPrincipal ? menuBeneficiario : menuOutrasOpcoes;
      if (!Object.hasOwn(fluxos, comando)) return menuPrincipal ? 'Escolha uma opção de 1 a 4 ou envie *Menu*.' : menu;
      const [fluxo, comandoInicial, tipo] = fluxos[comando]();
      const resposta = await fluxo(comandoInicial);
      if (!resposta.fim) rascunhos.set(conversa, { etapa: 'fluxo', fluxo, tipo, voltar: rascunho.etapa });
      return resposta.fim ? `${resposta.mensagem}\n\n${menu}` : mensagemDoFluxo(resposta, tipo);
    }
    if (rascunho.etapa === 'fluxo') {
      const resposta = await rascunho.fluxo(comando, texto);
      if (!resposta.fim) return mensagemDoFluxo(resposta, rascunho.tipo);
      rascunhos.set(conversa, { etapa: rascunho.voltar });
      const menu = rascunho.voltar === 'beneficiario' ? menuBeneficiario : menuOutrasOpcoes;
      return `${resposta.mensagem}\n\n${menu}`;
    }
    if (rascunho.etapa === 'vincular') {
      if (['voltar', '1', '2'].includes(comando)) {
        rascunho.etapa = 'menu';
      } else {
        if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(comando)) {
          return `Esse código é inválido. Envie o código gerado no site.\n${trocarVinculo}`;
        }
        const resultado = await chamar('/vinculo', { codigo: comando });
        if (resultado.status === 200) {
          armazenamento.remover(conversa, 'cadastro');
          rascunhos.set(conversa, { etapa: 'beneficiario' });
          return `${resultado.texto}\n${menuBeneficiario}`;
        }
        const aviso = resultado.status === 409 ? resultado.texto : 'Vínculo indisponível. Tente enviar o código novamente.';
        return `${aviso}\n${trocarVinculo}`;
      }
    }
    if (rascunho.etapa === 'retomar-cadastro') {
      if (comando === '1') {
        const proximo = proximoCampo(rascunho);
        rascunho.etapa = proximo ? 'preencher' : 'revisar';
        return proximo ? proximo[2] : resumo(rascunho);
      }
      if (comando === '2' || comando === '3') {
        if (comando === '2') armazenamento.remover(conversa, 'cadastro');
        rascunhos.set(conversa, { etapa: 'menu', dados: {} });
        return comando === '2' ? `Rascunho descartado.\n${oferta}` : oferta;
      }
      return retomarCadastro(rascunho.dados);
    }
    if (rascunho.etapa === 'menu') {
      if (comando === '2') return linkSite('Faça seu cadastro no site.', '/cadastro?cadastro=BENEFICIARIO');
      if (comando === '3') {
        rascunho.etapa = 'vincular';
        const link = await linkSite('Entre na área do beneficiário no site, gere o código e envie-o aqui.', '/entrar');
        return `${link}\n\n${trocarVinculo}`;
      }
      if (comando !== '1') {
        return oferta;
      }
      const salvo = armazenamento.ler(conversa, 'cadastro');
      if (salvo) {
        rascunhos.set(conversa, { etapa: 'retomar-cadastro', dados: salvo });
        return retomarCadastro(salvo);
      }
      remetente ??= await identificarRemetente(conversa);
      const dados = remetente ? { telefone: `+${remetente.split('@')[0]}` } : {};
      armazenamento.salvar(conversa, 'cadastro', dados);
      rascunho.dados = dados;
      rascunho.etapa = 'preencher';
      return proximoCampo(rascunho)[2];
    }
    if (rascunho.etapa === 'escolher') {
      if (comando === 'voltar') {
        rascunho.etapa = 'revisar';
        return resumo(rascunho);
      }
      const campo = /^[0-9]{1,2}$/.test(comando) ? campos[Number(comando) - 1] : undefined;
      if (!campo) {
        return opcoesDeCorrecao();
      }
      rascunho.corrigir = campo;
      rascunho.etapa = 'preencher';
      return campo[2];
    }
    if (rascunho.etapa === 'preencher') {
      const [chave, , pergunta] = rascunho.corrigir ?? proximoCampo(rascunho);
      if (!texto || (chave === 'receberAvisos' && !['sim', 'não', 'nao'].includes(comando))) {
        return pergunta;
      }
      if (texto.length > 254) return `A resposta está muito longa.\n${pergunta}`;
      const valor = valorDoCampo(chave, texto, comando);
      const validacao = await chamar('/cadastro/validar', {
        campo: chave, valor, estado: rascunho.dados.estado ?? '', municipio: rascunho.dados.municipio ?? '',
      });
      if ([409, 422].includes(validacao.status)) {
        return `${validacao.texto}\n${pergunta}`;
      }
      if (validacao.status !== 200) return `Não consegui validar agora. Envie a resposta novamente.\n${pergunta}`;
      const dados = { ...rascunho.dados, [chave]: valor };
      if (validacao.texto === 'revisar-municipio') delete dados.municipio;
      armazenamento.salvar(conversa, 'cadastro', dados);
      rascunho.dados = dados;
      delete rascunho.corrigir;
      const proximo = proximoCampo(rascunho);
      if (proximo) {
        return validacao.texto === 'revisar-municipio' ? `Informe o município da nova UF.\n${proximo[2]}` : proximo[2];
      }
      rascunho.etapa = 'revisar';
      return resumo(rascunho);
    }
    if (comando === 'corrigir') {
      rascunho.etapa = 'escolher';
      return opcoesDeCorrecao();
    }
    if (comando !== 'confirmar') {
      return 'Responda *Confirmar*, *Corrigir* ou *Cancelar*.';
    }
    const resultado = await api('/cadastro', { conversa, ...rascunho.dados });
    if (resultado.status === 200 && resultado.texto === 'Cadastro concluído!') {
      armazenamento.remover(conversa, 'cadastro');
      rascunhos.set(conversa, { etapa: 'beneficiario' });
      return `${resultado.texto}\n\n${menuBeneficiario}`;
    }
    if ([400, 409, 422].includes(resultado.status)) {
      return `${resultado.texto}\nResponda *Corrigir* para ajustar os dados ou *Cancelar* para sair.`;
    }
    return 'Não consegui gravar o cadastro agora. Responda *Confirmar* para tentar de novo.';
  }

  return Object.assign(responder, { reiniciar: conversa => rascunhos.delete(conversa) });
}

function mensagemDoFluxo(resposta, tipo) {
  return tipo === 'solicitacao' ? `${resposta.mensagem}\n\n0 — Voltar ao menu principal` : resposta.mensagem;
}

module.exports = { criarCadastro };
