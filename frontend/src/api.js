export async function consultarApi(caminho, { campos, tokenCsrf, sinal } = {}) {
  const resposta = await fetch("/api/" + caminho, {
    method: campos ? "POST" : "GET",
    body: campos ? new URLSearchParams({ ...campos, token: tokenCsrf }) : undefined,
    signal: sinal,
  });
  const dados = await resposta.json();
  if (!resposta.ok) {
    throw Object.assign(new Error(dados.error || "Não foi possível concluir a operação."), {
      status: resposta.status, details: dados.errors,
    });
  }
  return dados;
}

export function mensagemDeErro(erro) {
  return erro.status ? erro.message : "Não foi possível acessar o servidor. Tente novamente.";
}
