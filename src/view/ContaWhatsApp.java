package view;

import bo.ContaBO;
import bo.ExcecaoCadastroInvalido;
import bo.ExcecaoEmailJaCadastrado;
import com.sun.net.httpserver.HttpExchange;
import vo.CadastroContaVO;

import java.io.IOException;
import java.util.Map;

final class ContaWhatsApp {
    private final ContaBO contas;
    private final String autorizacao;

    ContaWhatsApp(ContaBO contas, String token) {
        this.contas = contas;
        this.autorizacao = "Bearer " + token;
    }

    void atender(HttpExchange requisicao) throws IOException {
        try (requisicao) {
            if (!autorizacao.equals(requisicao.getRequestHeaders().getFirst("Authorization"))) {
                responder(requisicao, 403, "Acesso negado.");
                return;
            }
            if (!"POST".equals(requisicao.getRequestMethod())) {
                responder(requisicao, 405, "Use POST.");
                return;
            }
            String caminho = requisicao.getRequestURI().getPath();
            try {
                Map<String, String> campos = ServidorLocal.lerCampos(requisicao);
                String conversa = campos.getOrDefault("conversa", "");
                if (!conversa.matches("[0-9]{1,32}@(c\\.us|lid)")) {
                    responder(requisicao, 400, "Identificador do WhatsApp inválido.");
                    return;
                }
                switch (caminho) {
                    case "/consulta" -> responder(requisicao, 200,
                            contas.conversaCadastrada(conversa) ? "cadastrada" : "nova");
                    case "/cadastro" -> {
                        CadastroContaVO dados = new CadastroContaVO(campos.get("nome"), campos.get("email"), null,
                                campos.get("telefone"), campos.get("logradouro"), campos.get("numero"),
                                campos.get("complemento"), campos.get("bairro"), campos.get("cep"),
                                campos.get("municipio"), campos.get("estado"));
                        contas.cadastrarPeloWhatsApp(conversa, dados, "true".equals(campos.get("receberAvisos")));
                        responder(requisicao, 200, "Cadastro concluído!");
                    }
                    default -> responder(requisicao, 404, "Operação inexistente.");
                }
            } catch (ExcecaoEmailJaCadastrado erro) {
                responder(requisicao, 409, erro.getMessage());
            } catch (ExcecaoCadastroInvalido erro) {
                responder(requisicao, 422, String.join("\n", erro.erros()));
            } catch (IllegalArgumentException erro) {
                responder(requisicao, 400, "Dados da requisição inválidos.");
            } catch (IOException erro) {
                responder(requisicao, 503, "Cadastro indisponível.");
            }
        }
    }

    private static void responder(HttpExchange requisicao, int codigo, String texto) throws IOException {
        ServidorLocal.responder(requisicao, codigo, "text/plain", texto);
    }
}
