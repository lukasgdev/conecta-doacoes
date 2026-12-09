const assert = require('node:assert/strict');
const test = require('node:test');
const { criarObservadorAvisos } = require('./avisos-whatsapp');

function preparar({ tipo = 'ACEITE', conectado = true, permissao = 200, existe = true, enviar } = {}) {
  const aviso = { chave: 'chave-do-aviso', tipo, destino: '5582999990001@c.us', texto: 'Mensagem do projeto' };
  const chamadas = [];
  const observador = criarObservadorAvisos({
    async checkNumberStatus(destino) {
      chamadas.push(['consultar número', destino]);
      return { numberExists: existe, canReceiveMessage: existe };
    },
    page: {
      async evaluate(_funcao, _resposta, mensagem) {
        if (!mensagem) return conectado;
        chamadas.push(['enviar', mensagem]);
        return enviar ? enviar() : true;
      },
    },
  }, async (rota, campos) => {
    chamadas.push([rota, campos]);
    if (rota === '/avisos/proximo') return { status: 200, texto: JSON.stringify(aviso) };
    return { status: rota === '/avisos/verificar' ? permissao : 200 };
  });
  return { aviso, chamadas, observador };
}

test('envia o código a um número consultado sem depender de mensagem original', async () => {
  const { aviso, chamadas, observador } = preparar({ tipo: 'CODIGO' });
  await observador();
  const dados = { chave: aviso.chave, tipo: aviso.tipo };
  assert.deepEqual(chamadas, [
    ['/avisos/proximo', {}], ['consultar número', aviso.destino], ['/avisos/verificar', dados],
    ['enviar', aviso], ['/avisos/resultado', { ...dados, resultado: 'ENVIADO' }],
  ]);
});

test('não envia código a um número indisponível nem aviso após a revogação', async () => {
  const invalido = preparar({ tipo: 'CODIGO', existe: false });
  await invalido.observador();
  assert.equal(invalido.chamadas.at(-1)[1].resultado, 'INVALIDO');
  assert.ok(!invalido.chamadas.some(([acao]) => acao === 'enviar'));
  const revogado = preparar({ permissao: 409 });
  await revogado.observador();
  assert.equal(revogado.chamadas.at(-1)[1].resultado, 'CANCELADO');
  assert.ok(!revogado.chamadas.some(([acao]) => acao === 'enviar'));
});

test('só retira avisos com o WhatsApp conectado e distingue falha anterior ao envio de resultado incerto', async () => {
  const desconectado = preparar({ conectado: false });
  await desconectado.observador();
  assert.deepEqual(desconectado.chamadas, []);
  const caiuAntesDeEnviar = preparar({ enviar: () => false });
  await caiuAntesDeEnviar.observador();
  assert.equal(caiuAntesDeEnviar.chamadas.at(-1)[1].resultado, 'DESCONECTADO');
  const respostaPerdida = preparar({ enviar: () => { throw new Error('WhatsApp não confirmou o envio'); } });
  await respostaPerdida.observador();
  assert.equal(respostaPerdida.chamadas.at(-1)[1].resultado, 'INCERTO');
});
