const apresentacao = 'Olá! Sou o bot do ConectaDoações. Aqui você pode solicitar materiais escolares doados e acompanhar seus pedidos.';
const oferta = 'Você quer se cadastrar como beneficiário? Responda *1* para fazer o cadastro.';
const campos = [
  ['nome', 'Nome completo', 'Qual é seu nome completo?'],
  ['email', 'E-mail', 'Qual é seu e-mail?'],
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
    const exibicao = chave === 'receberAvisos' ? (valor ? 'Sim' : 'Não') : (valor || '—');
    return `${rotulo}: ${exibicao}`;
  });
  return ['Confira seu cadastro de beneficiário.', ...linhas,
    'Responda *Confirmar*, *Corrigir* ou *Cancelar*.'].join('\n');
}

function opcoesDeCorrecao() {
  return ['Qual campo deseja corrigir?', ...campos.map(([, rotulo], indice) => `${indice + 1} — ${rotulo}`),
    'Responda com o número do campo ou *Voltar*.'].join('\n');
}

function criarCadastro(api) {
  const rascunhos = new Map();

  async function responder(conversa, mensagem) {
    const texto = mensagem.trim();
    const comando = texto.toLowerCase();
    const rascunho = rascunhos.get(conversa);
    if (comando === 'teste conecta') {
      return 'ConectaDoações conectado com sucesso.';
    }
    if (comando === 'cancelar' && rascunho) {
      rascunhos.delete(conversa);
      return 'Cadastro cancelado. Envie *Oi* para começar novamente.';
    }
    if (/^oi[.!?]*$/.test(comando) || comando === 'menu') {
      if (rascunho && rascunho.etapa !== 'menu') {
        const campo = rascunho.corrigir ?? proximoCampo(rascunho);
        const instrucao = rascunho.etapa === 'escolher' ? opcoesDeCorrecao() : campo?.[2] ?? resumo(rascunho);
        return `Seu cadastro está em andamento. Envie *Cancelar* para recomeçar.\n${instrucao}`;
      }
      const consulta = await api('/consulta', { conversa });
      if (consulta.status !== 200 || !['nova', 'cadastrada'].includes(consulta.texto)) {
        return 'Não consegui consultar o cadastro. Envie *Oi* para tentar de novo.';
      }
      if (consulta.texto === 'cadastrada') {
        rascunhos.delete(conversa);
        return `${apresentacao}\nEsta conversa já está vinculada a um cadastro de beneficiário.`;
      }
      rascunhos.set(conversa, { etapa: 'menu', dados: {} });
      return `${apresentacao}\n${oferta}`;
    }
    if (!rascunho) {
      return;
    }
    if (rascunho.etapa === 'menu') {
      if (comando !== '1') {
        return oferta;
      }
      rascunho.etapa = 'preencher';
      const telefone = /^(\d{10,15})@c\.us$/.exec(conversa);
      if (telefone) {
        rascunho.dados.telefone = `+${telefone[1]}`;
      }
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
      const limite = chave === 'email' ? 254 : 200;
      if (!texto || texto.length > limite || (chave === 'receberAvisos' && !['sim', 'não', 'nao'].includes(comando))) {
        return pergunta;
      }
      rascunho.dados[chave] = chave === 'receberAvisos'
        ? comando === 'sim' : (chave === 'complemento' && comando === 'pular' ? '' : texto);
      delete rascunho.corrigir;
      const proximo = proximoCampo(rascunho);
      if (proximo) {
        return proximo[2];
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
      rascunhos.delete(conversa);
      return resultado.texto;
    }
    if ([400, 409, 422].includes(resultado.status)) {
      return `${resultado.texto}\nResponda *Corrigir* para ajustar os dados ou *Cancelar* para sair.`;
    }
    return 'Não consegui gravar o cadastro agora. Responda *Confirmar* para tentar de novo.';
  }

  return responder;
}

module.exports = { criarCadastro };
