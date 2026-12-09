package view;

import bo.ContaBO;
import bo.AvisoWhatsAppBO;
import bo.ExcecaoCadastroInvalido;
import bo.ExcecaoEmailJaCadastrado;
import bo.Solicitacao;
import bo.SolicitacaoBO;
import com.sun.net.httpserver.HttpExchange;
import vo.CadastroContaVO;
import vo.ResultadoVinculoWhatsApp;
import vo.SolicitacaoResumoVO;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

final class ContaWhatsApp {
    private final ContaBO contas;
    private final SolicitacaoBO solicitacoes;
    private final AvisoWhatsAppBO avisos;
    private final String autorizacao;
    private final Supplier<String> enderecoSite;

    ContaWhatsApp(ContaBO contas, SolicitacaoBO solicitacoes, AvisoWhatsAppBO avisos,
                  String token, Supplier<String> enderecoSite) {
        this.contas = contas;
        this.solicitacoes = solicitacoes;
        this.avisos = avisos;
        this.autorizacao = "Bearer " + token;
        this.enderecoSite = enderecoSite;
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
            if ("/site".equals(caminho)) {
                responder(requisicao, 200, enderecoSite.get());
                return;
            }
            try {
                Map<String, String> campos = ServidorLocal.lerCampos(requisicao);
                if (caminho.startsWith("/avisos/")) {
                    atenderAvisos(requisicao, caminho, campos);
                    return;
                }
                String conversa = campos.getOrDefault("conversa", "");
                if (!conversa.matches("[0-9]{1,32}@(c\\.us|lid)")) {
                    responder(requisicao, 400, "Identificador do WhatsApp inválido.");
                    return;
                }
                switch (caminho) {
                    case "/consulta" -> {
                        var resultado = contas.consultarOuVincularWhatsApp(
                                conversa, campos.get("remetente"), campos.get("varianteConfirmada"));
                        requisicao.getResponseHeaders().set("X-Conecta-Vinculo", resultado.name());
                        responder(requisicao, 200, resultado == ResultadoVinculoWhatsApp.CADASTRADA ? "cadastrada" : "nova");
                    }
                    case "/cadastro/validar" -> {
                        boolean revisarMunicipio = contas.validarCampoWhatsApp(campos.getOrDefault("campo", ""),
                                campos.get("valor"), campos.get("estado"), campos.get("municipio"));
                        responder(requisicao, 200, revisarMunicipio ? "revisar-municipio" : "valido");
                    }
                    case "/cadastro" -> {
                        CadastroContaVO dados = new CadastroContaVO(campos.get("nome"), campos.get("email"), null,
                                campos.get("telefone"), campos.get("logradouro"), campos.get("numero"),
                                campos.get("complemento"), campos.get("bairro"), campos.get("cep"),
                                campos.get("municipio"), campos.get("estado"));
                        String avisos = campos.get("receberAvisos");
                        contas.validarCampoWhatsApp("receberAvisos", avisos, null, null);
                        contas.cadastrarPeloWhatsApp(conversa, dados, "true".equals(avisos));
                        responder(requisicao, 200, "Cadastro concluído!");
                    }
                    case "/vinculo" -> {
                        boolean vinculado = contas.vincularWhatsApp(conversa, campos.getOrDefault("codigo", ""));
                        responder(requisicao, vinculado ? 200 : 409, vinculado ? "Conta vinculada com sucesso!"
                                : "Código inválido, expirado ou conta já vinculada.");
                    }
                    case "/perfil" -> {
                        boolean atualizado = contas.atualizarPerfilWhatsApp(conversa, campos);
                        responder(requisicao, atualizado ? 200 : 403, atualizado
                                ? "Cadastro atualizado!" : "Vincule sua conta primeiro.");
                    }
                    case "/catalogo", "/solicitacoes", "/solicitacao", "/acesso-site" ->
                            atenderBeneficiario(requisicao, caminho, conversa, campos);
                    default -> responder(requisicao, 404, "Operação inexistente.");
                }
            } catch (ExcecaoEmailJaCadastrado erro) {
                responder(requisicao, 409, erro.getMessage());
            } catch (ExcecaoCadastroInvalido erro) {
                responder(requisicao, 422, String.join("\n", erro.erros()));
            } catch (IllegalArgumentException | IllegalStateException erro) {
                responder(requisicao, 400, "Confira os materiais, as quantidades e os dados enviados.");
            } catch (IOException erro) {
                responder(requisicao, 503, "Cadastro indisponível.");
            }
        }
    }

    private void atenderAvisos(HttpExchange requisicao, String caminho, Map<String, String> campos) throws IOException {
        if ("/avisos/proximo".equals(caminho)) {
            var envio = avisos.proximo();
            if (envio.isEmpty()) {
                requisicao.sendResponseHeaders(204, -1);
            } else {
                var aviso = envio.get();
                FrontendWeb.responder(requisicao, 200, Map.of("chave", aviso.chave(), "tipo", aviso.tipo().name(),
                        "destino", aviso.destino(), "texto", aviso.texto()));
            }
            return;
        }
        String chave = campos.getOrDefault("chave", "");
        if (!chave.matches("[0-9a-f-]{36}")) throw new IllegalArgumentException();
        var tipo = AvisoWhatsAppBO.TipoEnvio.valueOf(campos.getOrDefault("tipo", ""));
        switch (caminho) {
            case "/avisos/verificar" -> responder(requisicao, avisos.podeEnviar(chave, tipo) ? 200 : 409, "");
            case "/avisos/resultado" -> {
                avisos.concluir(chave, tipo, AvisoWhatsAppBO.ResultadoEnvio.valueOf(campos.getOrDefault("resultado", "")));
                responder(requisicao, 200, "");
            }
            default -> responder(requisicao, 404, "Operação inexistente.");
        }
    }

    private void atenderBeneficiario(HttpExchange requisicao, String caminho, String conversa,
                                     Map<String, String> campos) throws IOException {
        var perfil = contas.perfilWhatsApp(conversa);
        if (perfil.isEmpty()) {
            responder(requisicao, 403, "Vincule sua conta primeiro.");
            return;
        }
        long contaId = perfil.get().conta().id();
        switch (caminho) {
            case "/acesso-site" -> {
                var link = contas.gerarAcessoWhatsApp(perfil.get(), conversa, enderecoSite.get());
                responder(requisicao, link.isPresent() ? 200 : 503, link.map(Object::toString).orElse(""));
            }
            case "/catalogo" -> responder(requisicao, 200, solicitacoes.catalogo().stream()
                    .map(item -> URLEncoder.encode(item.material(), StandardCharsets.UTF_8) + "|" + item.quantidade())
                    .collect(Collectors.joining("\n")));
            case "/solicitacoes" -> {
                int pagina = Integer.parseInt(campos.getOrDefault("pagina", "0"));
                if (pagina < 0) throw new IllegalArgumentException();
                List<SolicitacaoResumoVO> pedidos = solicitacoes.listar(contaId);
                int inicio = (int) Math.min(pedidos.size(), pagina * 5L);
                int fim = inicio + Math.min(5, pedidos.size() - inicio);
                String texto = pedidos.subList(inicio, fim).stream().map(this::formatarPedido)
                        .collect(Collectors.joining("\n\n"));
                responder(requisicao, fim < pedidos.size() ? 206 : 200,
                        texto.isEmpty() ? "Você ainda não tem solicitações." : texto);
            }
            case "/solicitacao" -> {
                String confirmacao = campos.getOrDefault("confirmacao", "");
                int quantidadeItens = Integer.parseInt(campos.getOrDefault("quantidadeItens", "0"));
                if (!confirmacao.matches("[0-9a-f-]{36}") || quantidadeItens < 1 || quantidadeItens > 20) {
                    throw new IllegalArgumentException();
                }
                Solicitacao pedido = new Solicitacao();
                for (int indice = 0; indice < quantidadeItens; indice++) {
                    solicitacoes.adicionarItem(pedido, campos.getOrDefault("material" + indice, ""),
                            Integer.parseInt(campos.getOrDefault("quantidade" + indice, "")));
                }
                long id = solicitacoes.confirmar(contaId, pedido, confirmacao);
                responder(requisicao, 200, "Solicitação #" + id + " registrada. Status: Aguardando aceite.");
            }
        }
    }

    private String formatarPedido(SolicitacaoResumoVO pedido) {
        return "Solicitação #" + pedido.id() + " — " + pedido.status() + "\n"
                + pedido.itens().stream().map(item -> "- " + item.material() + ": " + item.quantidade())
                .collect(Collectors.joining("\n"));
    }

    private static void responder(HttpExchange requisicao, int codigo, String texto) throws IOException {
        ServidorLocal.responder(requisicao, codigo, "text/plain", texto);
    }
}
