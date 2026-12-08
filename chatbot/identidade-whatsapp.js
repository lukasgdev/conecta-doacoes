const { setTimeout: esperar } = require('node:timers/promises');

function idWhatsApp(wid) {
  const id = typeof wid === 'string' ? wid : wid?._serialized;
  return typeof id === 'string' && /^\d{1,32}@(c\.us|lid)$/.test(id) ? id : undefined;
}

function idDeTelefone(wid) {
  const id = idWhatsApp(wid);
  return id && /^[1-9]\d{9,14}@c\.us$/.test(id) ? id : undefined;
}

function varianteBrasileira(id) {
  const semNonoDigito = /^(55[1-9]\d)(9)(\d{8}@c\.us)$/.exec(id);
  if (semNonoDigito) return semNonoDigito[1] + semNonoDigito[3];
  const comNonoDigito = /^(55[1-9]\d)(\d{8}@c\.us)$/.exec(id);
  return comNonoDigito ? comNonoDigito[1] + '9' + comNonoDigito[2] : undefined;
}

async function consultar(operacao) {
  try {
    return await Promise.race([operacao(), esperar(3_000, undefined, { ref: false })]);
  } catch {
    return undefined;
  }
}

function criarIdentidadeWhatsApp(cliente) {
  const mapaLocal = id => consultar(() => cliente.getPnLidEntry(id));
  const consultarNoWhatsApp = id => consultar(() => cliente.page.evaluate(async identificador => {
    const resultado = await globalThis.WPP.contact.queryWidExists(identificador);
    return resultado && {
      wid: resultado.wid?._serialized ?? resultado.wid?.toString(),
      lid: resultado.lid?._serialized ?? resultado.lid?.toString(),
    };
  }, id));

  async function resolverTelefone(conversa) {
    const mapa = await mapaLocal(conversa);
    const telefone = idDeTelefone(mapa?.phoneNumber);
    if (telefone && idWhatsApp(mapa?.lid) === conversa) return telefone;

    const resultado = await consultarNoWhatsApp(conversa);
    return idWhatsApp(resultado?.lid) === conversa ? idDeTelefone(resultado?.wid) : undefined;
  }

  async function confirmarVariante(conversa, remetente) {
    const candidata = varianteBrasileira(remetente);
    if (!candidata) return undefined;
    const resultado = await consultarNoWhatsApp(candidata);
    const lid = idWhatsApp(resultado?.lid);
    const wid = idWhatsApp(resultado?.wid);

    if (conversa.endsWith('@lid') && lid) return lid === conversa ? candidata : undefined;
    if (wid === remetente || wid === conversa) return candidata;
    if (lid?.endsWith('@lid') && !conversa.endsWith('@lid')) {
      const mapa = await mapaLocal(remetente);
      if (idWhatsApp(mapa?.lid) === lid && idDeTelefone(mapa?.phoneNumber) === remetente) return candidata;
    }
    return undefined;
  }

  return { resolverTelefone, confirmarVariante };
}

module.exports = { criarIdentidadeWhatsApp, idDeTelefone };
