const fs = require('node:fs');
const path = require('node:path');
const { createHash, randomUUID } = require('node:crypto');

function criarRascunhos(pasta) {
  const memoria = new Map();

  function chave(conversa, tipo) {
    return createHash('sha256').update(`${conversa}/${tipo}`).digest('hex') + '.json';
  }

  return {
    ler(conversa, tipo) {
      const arquivo = chave(conversa, tipo);
      if (!pasta) return memoria.get(arquivo);
      try {
        return JSON.parse(fs.readFileSync(path.join(pasta, arquivo), 'utf8'));
      } catch (erro) {
        if (erro.code !== 'ENOENT') throw erro;
        return undefined;
      }
    },
    salvar(conversa, tipo, dados) {
      const arquivo = chave(conversa, tipo);
      if (!pasta) {
        memoria.set(arquivo, structuredClone(dados));
        return;
      }
      fs.mkdirSync(pasta, { recursive: true, mode: 0o700 });
      const temporario = path.join(pasta, `${arquivo}.${randomUUID()}.tmp`);
      try {
        fs.writeFileSync(temporario, JSON.stringify(dados), { mode: 0o600, flag: 'wx' });
        fs.renameSync(temporario, path.join(pasta, arquivo));
      } finally {
        fs.rmSync(temporario, { force: true });
      }
    },
    remover(conversa, tipo) {
      const arquivo = chave(conversa, tipo);
      if (pasta) fs.rmSync(path.join(pasta, arquivo), { force: true });
      else memoria.delete(arquivo);
    },
  };
}

module.exports = { criarRascunhos };
