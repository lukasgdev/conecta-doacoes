package view;

import bo.ExcecaoCadastroInvalido;
import bo.AceiteBO;
import bo.ConfirmacaoAceite;
import bo.AvisoWhatsAppBO;
import bo.ExcecaoAvisoWhatsApp;
import bo.ContaBO;
import bo.ItemSolicitacao;
import bo.Solicitacao;
import bo.SolicitacaoBO;
import bo.StatusSolicitacao;
import bo.TipoAceite;
import bo.Conta;
import bo.TipoConta;
import bo.EstoqueDoadorBO;
import bo.ExcecaoEstoqueInvalido;
import bo.ExcecaoEmailJaCadastrado;
import com.sun.net.httpserver.HttpExchange;
import vo.AcessoVO;
import vo.AceiteVO;
import vo.CadastroContaVO;
import vo.ItemEstoqueVO;
import vo.LinhaPainelVO;
import vo.SolicitacaoResumoVO;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class ContaWeb {
    private static final int DURACAO_SESSAO = 1_800;
    private static final Pattern MARCADOR = Pattern.compile("\\{\\{([a-z-]+)}}");
    private static final Pattern CONSULTA_PEDIDO = Pattern.compile("id=([0-9]+)");
    private static final Map<String, String> ROTAS_API = Map.ofEntries(
            Map.entry("/api/sessao", "GET"), Map.entry("/api/localidades", "GET"),
            Map.entry("/api/catalogo", "GET"), Map.entry("/api/entrar", "POST"),
            Map.entry("/api/cadastro", "POST"), Map.entry("/api/sair", "POST"),
            Map.entry("/api/estoque", "GET, POST"), Map.entry("/api/solicitacoes", "GET, POST"),
            Map.entry("/api/solicitacoes/detalhe", "GET"), Map.entry("/api/solicitacoes/aceite", "POST"),
            Map.entry("/api/estoque/remover", "POST"), Map.entry("/api/solicitacoes/excluir", "POST"),
            Map.entry("/api/minhas-solicitacoes", "GET"), Map.entry("/api/minhas-doacoes", "GET"),
            Map.entry("/api/aceites/decisao", "POST"),
            Map.entry("/api/whatsapp", "POST"), Map.entry("/api/acesso-whatsapp", "POST"),
            Map.entry("/api/whatsapp/avisos", "GET, POST"));
    private final Map<String, List<String>> localidades;
    private final String gruposMunicipios;
    private final ContaBO contas;
    private final EstoqueDoadorBO estoque;
    private final SolicitacaoBO solicitacoes;
    private final AceiteBO aceites;
    private final AvisoWhatsAppBO avisos;
    private final Map<String, String> paginas;
    private final Map<String, Sessao> sessoes = new ConcurrentHashMap<>();

    ContaWeb(ContaBO contas, EstoqueDoadorBO estoque, SolicitacaoBO solicitacoes,
             AceiteBO aceites, AvisoWhatsAppBO avisos, Map<String, List<String>> localidades) throws IOException {
        this.localidades = localidades;
        StringBuilder grupos = new StringBuilder();
        localidades.forEach((uf, nomes) -> {
            grupos.append("<optgroup label=\"").append(uf).append("\">");
            nomes.forEach(nome -> grupos.append("<option>").append(ServidorLocal.escaparHtml(nome)).append("</option>"));
            grupos.append("</optgroup>");
        });
        gruposMunicipios = grupos.toString();
        this.contas = contas;
        this.estoque = estoque;
        this.solicitacoes = solicitacoes;
        this.aceites = aceites;
        this.avisos = avisos;
        this.paginas = Map.of(
                "/solicitacao", lerArquivo("solicitacao.html"),
                "/entrar", lerArquivo("entrar.html"),
                "/cadastro", lerArquivo("cadastro.html"),
                "/area-doador", lerArquivo("area-doador.html"),
                "/area-beneficiario", lerArquivo("area-beneficiario.html"),
                "/acesso-whatsapp", lerArquivo("acesso-whatsapp.html"),
                "/conta.css", lerArquivo("conta.css"));
    }

    void atender(HttpExchange requisicao) throws IOException {
        try (requisicao) {
            String caminho = requisicao.getRequestURI().getPath();
            String metodo = requisicao.getRequestMethod();

            if ("/acesso-whatsapp".equals(caminho)) {
                if ("GET".equals(metodo)) {
                    requisicao.getResponseHeaders().set("Referrer-Policy", "no-referrer");
                    exibir(requisicao, caminho, 200, Map.of());
                } else {
                    requisicao.getResponseHeaders().set("Allow", "GET");
                    requisicao.sendResponseHeaders(405, -1);
                }
                return;
            }

            if (caminho.startsWith("/api/")) {
                atenderFrontend(requisicao, caminho, metodo);
                return;
            }
            if (caminho.startsWith("/frontend/") && "GET".equals(metodo)) {
                FrontendWeb.servir(requisicao, caminho.substring("/frontend/".length()));
                return;
            }
            if ("GET".equals(metodo) && FrontendWeb.compilado() && abrirFrontend(requisicao, caminho)) {
                return;
            }
            if ("/".equals(caminho) && "GET".equals(metodo)) {
                ServidorLocal.redirecionar(requisicao, "/entrar");
                return;
            }
            if (!paginas.containsKey(caminho) && !"/sair".equals(caminho)) {
                requisicao.sendResponseHeaders(404, -1);
                return;
            }
            boolean aceitaPost = List.of("/cadastro", "/entrar", "/area-doador", "/area-beneficiario",
                    "/solicitacao", "/sair").contains(caminho);
            boolean aceitaGet = !"/sair".equals(caminho);
            if ("GET".equals(metodo) && aceitaGet) {
                abrirPagina(requisicao, caminho);
            } else if ("POST".equals(metodo) && aceitaPost) {
                enviarFormulario(requisicao, caminho);
            } else {
                requisicao.getResponseHeaders().set("Allow", aceitaGet ? (aceitaPost ? "GET, POST" : "GET") : "POST");
                requisicao.sendResponseHeaders(405, -1);
            }
        }
    }

    private boolean abrirFrontend(HttpExchange requisicao, String caminho) throws IOException {
        Sessao sessao = obterSessao(requisicao);
        String entrada = sessao == null ? "/entrar" : sessao.area();
        String destino = switch (caminho) {
            case "/" -> entrada;
            case "/solicitacao" -> sessao != null && sessao.tipo() == TipoConta.BENEFICIARIO ? "/carrinho" : entrada;
            case "/entrar", "/cadastro" -> sessao == null ? caminho : entrada;
            case "/area-doador", "/solicitacoes", "/minhas-doacoes" -> sessao != null && sessao.tipo() == TipoConta.DOADOR ? caminho : entrada;
            case "/area-beneficiario", "/carrinho", "/minhas-solicitacoes" -> sessao != null && sessao.tipo() == TipoConta.BENEFICIARIO ? caminho : entrada;
            default -> null;
        };
        if (destino == null) return false;
        if (destino.equals(caminho)) {
            tokenFormulario(requisicao);
            FrontendWeb.servir(requisicao, "index.html");
        } else {
            ServidorLocal.redirecionar(requisicao, destino);
        }
        return true;
    }

    private void atenderFrontend(HttpExchange requisicao, String caminho, String metodo) throws IOException {
        String permitido = ROTAS_API.get(caminho);
        if (permitido == null) {
            FrontendWeb.responder(requisicao, 404, Map.of("error", "Operação inexistente."));
            return;
        }
        if (!List.of(permitido.split(", ")).contains(metodo)) {
            requisicao.getResponseHeaders().set("Allow", permitido);
            FrontendWeb.responder(requisicao, 405, Map.of("error", "Método não permitido."));
            return;
        }
        Sessao sessao = obterSessao(requisicao);
        try {
            if ("GET".equals(metodo)) {
                lerFrontend(requisicao, caminho, sessao);
            } else {
                Map<String, String> campos = ServidorLocal.lerCampos(requisicao);
                String token = lerCookie(requisicao, "formulario");
                if (!token.matches("[0-9a-f-]{36}") || !token.equals(campos.get("token"))) {
                    throw new FalhaFrontend(403, "Atualize a página e tente novamente.");
                }
                gravarFrontend(requisicao, caminho, sessao, campos);
            }
        } catch (FalhaFrontend falha) {
            FrontendWeb.responder(requisicao, falha.codigo, Map.of("error", falha.getMessage()));
        } catch (ExcecaoCadastroInvalido falha) {
            FrontendWeb.responder(requisicao, 400, Map.of("error", falha.getMessage(), "errors", falha.erros()));
        } catch (ExcecaoEmailJaCadastrado falha) {
            FrontendWeb.responder(requisicao, 409, Map.of("error", falha.getMessage()));
        } catch (ExcecaoAvisoWhatsApp falha) {
            FrontendWeb.responder(requisicao, 422, Map.of("error", falha.getMessage()));
        } catch (NumberFormatException falha) {
            FrontendWeb.responder(requisicao, 400, Map.of("error", "Informe um número inteiro válido."));
        } catch (IllegalArgumentException | IllegalStateException falha) {
            FrontendWeb.responder(requisicao, 400, Map.of("error", falha.getMessage()));
        } catch (IOException falha) {
            FrontendWeb.responder(requisicao, 503, Map.of("error", "Os dados estão indisponíveis. Tente novamente."));
        }
    }

    private void lerFrontend(HttpExchange requisicao, String caminho, Sessao sessao) throws IOException {
        Object dados = switch (caminho) {
            case "/api/sessao" -> {
                String csrf = tokenFormulario(requisicao);
                yield sessao == null ? Map.of("csrf", csrf) : Map.of("csrf", csrf, "user", perfil(sessao));
            }
            case "/api/localidades" -> localidades;
            case "/api/catalogo" -> {
                exigirPerfil(sessao, TipoConta.BENEFICIARIO);
                yield solicitacoes.catalogo().stream()
                        .map(item -> Map.of("name", item.material(), "quantity", item.quantidade())).toList();
            }
            case "/api/estoque" -> estoque.listar(exigirPerfil(sessao, TipoConta.DOADOR).email()).stream()
                    .map(item -> Map.of("name", item.material(), "quantity", item.quantidade(),
                            "updatedAt", item.atualizadoEm())).toList();
            case "/api/solicitacoes" -> {
                exigirPerfil(sessao, TipoConta.DOADOR);
                yield pedidosFrontend();
            }
            case "/api/solicitacoes/detalhe" ->
                    detalharPedido(exigirPerfil(sessao, TipoConta.DOADOR), requisicao.getRequestURI().getRawQuery());
            case "/api/whatsapp/avisos" -> preferenciaAvisos(exigirPerfil(sessao, TipoConta.BENEFICIARIO).contaId());
            case "/api/minhas-solicitacoes" -> minhasSolicitacoes(exigirPerfil(sessao, TipoConta.BENEFICIARIO).contaId());
            case "/api/minhas-doacoes" -> aceites.acompanharDoacoes(exigirPerfil(sessao, TipoConta.DOADOR).contaId())
                    .stream().map(item -> aceiteFrontend(item, true)).toList();
            default -> throw new FalhaFrontend(404, "Operação inexistente.");
        };
        FrontendWeb.responder(requisicao, 200, dados);
    }

    private List<Map<String, Object>> minhasSolicitacoes(long beneficiarioId) throws IOException {
        Map<Long, List<Map<String, Object>>> aceitesPorPedido = new HashMap<>();
        for (AceiteVO.Acompanhamento item : aceites.acompanharRecebidos(beneficiarioId)) {
            aceitesPorPedido.computeIfAbsent(item.aceite().solicitacaoId(), id -> new ArrayList<>())
                    .add(aceiteFrontend(item, false));
        }
        List<Map<String, Object>> lista = new ArrayList<>();
        for (SolicitacaoResumoVO pedido : solicitacoes.listar(beneficiarioId)) {
            List<Map<String, Object>> itens = new ArrayList<>();
            for (ItemSolicitacao item : pedido.itens()) {
                itens.add(Map.of("material", item.material(), "quantidade", item.quantidade()));
            }
            lista.add(Map.of("id", pedido.id(), "status", pedido.status(), "podeExcluir", pedido.podeExcluir(),
                    "createdAt", pedido.criadoEm(), "itens", itens,
                    "aceites", aceitesPorPedido.getOrDefault(pedido.id(), List.of())));
        }
        return lista;
    }

    private static Map<String, Object> aceiteFrontend(AceiteVO.Acompanhamento item, boolean vistoPeloDoador) {
        AceiteVO aceite = item.aceite();
        AceiteVO.Contato contato = item.contraparte();
        String criadoEm = aceite.criadoEm().contains("T") ? aceite.criadoEm() : aceite.criadoEm().replace(' ', 'T') + "Z";
        return Map.of("id", aceite.id(), "pedido", aceite.solicitacaoId(), "tipo", aceite.tipo().name(),
                "status", aceite.status().name(), "createdAt", criadoEm,
                "minhaDecisao", (vistoPeloDoador ? aceite.confirmacaoDoador() : aceite.confirmacaoBeneficiario()).name(),
                "outraDecisao", (vistoPeloDoador ? aceite.confirmacaoBeneficiario() : aceite.confirmacaoDoador()).name(),
                "itens", aceite.itens().stream()
                        .map(i -> Map.of("material", i.material(), "quantidade", i.quantidade())).toList(),
                "contato", Map.of("nome", contato.nome(), "telefone", contato.telefone(), "email", contato.email()));
    }

    private void gravarFrontend(HttpExchange requisicao, String caminho, Sessao sessao, Map<String, String> campos)
            throws IOException, ExcecaoAvisoWhatsApp {
        Object dados = switch (caminho) {
            case "/api/entrar" -> {
                if (sessao != null) throw new FalhaFrontend(409, "Já existe uma sessão ativa.");
                Conta autenticada = autenticar(campos)
                        .orElseThrow(() -> new FalhaFrontend(401, "E-mail ou senha incorretos."));
                yield perfil(criarSessao(requisicao, autenticada));
            }
            case "/api/acesso-whatsapp" -> {
                Conta autenticada = contas.consumirAcessoWhatsApp(campos.get("codigo"),
                                requisicao.getRequestHeaders().getFirst("Origin"))
                        .orElseThrow(() -> new FalhaFrontend(401, "Peça um novo link de acesso pelo WhatsApp."));
                sessoes.remove(lerCookie(requisicao, "sessao"));
                yield perfil(criarSessao(requisicao, autenticada, true));
            }
            case "/api/cadastro" -> {
                if (sessao != null) throw new FalhaFrontend(409, "Saia da conta antes de se cadastrar.");
                contas.cadastrar(tipoCadastro(campos), dadosCadastro(campos));
                yield Map.of();
            }
            case "/api/sair" -> {
                encerrarSessao(requisicao);
                yield Map.of();
            }
            case "/api/estoque" -> {
                registrarMaterial(exigirPerfil(sessao, TipoConta.DOADOR), campos);
                yield Map.of();
            }
            case "/api/solicitacoes" -> Map.of("id",
                    confirmarCarrinho(exigirPerfil(sessao, TipoConta.BENEFICIARIO), campos));
            case "/api/solicitacoes/aceite" -> registrarAceite(exigirPerfil(sessao, TipoConta.DOADOR), campos);
            case "/api/estoque/remover" -> {
                estoque.remover(exigirPerfil(sessao, TipoConta.DOADOR).email(), campos.getOrDefault("material", ""));
                yield Map.of();
            }
            case "/api/solicitacoes/excluir" -> {
                solicitacoes.excluir(exigirPerfil(sessao, TipoConta.BENEFICIARIO).contaId(),
                        idPedido(campos.getOrDefault("id", "")));
                yield Map.of();
            }
            case "/api/aceites/decisao" -> {
                if (sessao == null) throw new FalhaFrontend(401, "Sua sessão expirou. Entre novamente.");
                ConfirmacaoAceite decisao = switch (campos.getOrDefault("decisao", "")) {
                    case "ENTREGUE" -> ConfirmacaoAceite.ENTREGUE;
                    case "CANCELADO" -> ConfirmacaoAceite.CANCELADO;
                    default -> throw new FalhaFrontend(400, "Escolha confirmar a entrega ou cancelar.");
                };
                aceites.decidirEntrega(idPedido(campos.getOrDefault("id", "")), sessao.contaId(),
                        sessao.tipo() == TipoConta.DOADOR, decisao);
                yield Map.of();
            }
            case "/api/whatsapp" -> Map.of("code",
                    contas.gerarCodigoVinculo(exigirPerfil(sessao, TipoConta.BENEFICIARIO).contaId()));
            case "/api/whatsapp/avisos" -> {
                long conta = exigirPerfil(sessao, TipoConta.BENEFICIARIO).contaId();
                switch (campos.getOrDefault("acao", "")) {
                    case "solicitar" -> avisos.solicitarCodigo(conta);
                    case "confirmar" -> avisos.confirmar(conta, campos.getOrDefault("codigo", "").strip());
                    case "desativar" -> avisos.desativar(conta);
                    default -> throw new FalhaFrontend(400, "Ação de avisos inválida.");
                }
                yield preferenciaAvisos(conta);
            }
            default -> throw new FalhaFrontend(404, "Operação inexistente.");
        };
        FrontendWeb.responder(requisicao, 200, dados);
    }

    private Map<String, Object> preferenciaAvisos(long conta) throws IOException {
        var preferencia = avisos.consultar(conta);
        return Map.of("telefone", preferencia.telefone(), "ativa", preferencia.ativa(),
                "conectado", preferencia.conectado(), "codigo", preferencia.codigo().name());
    }

    private long confirmarCarrinho(Sessao sessao, Map<String, String> campos) throws IOException {
        String confirmacao = campos.getOrDefault("confirmacao", "");
        if (!confirmacao.matches("[0-9a-f-]{36}")) throw new FalhaFrontend(400, "Confirmação inválida.");
        synchronized (sessao.confirmacoes()) {
            Long enviada = sessao.confirmacoes().get(confirmacao);
            if (enviada != null) return enviada;

            Solicitacao pedido = new Solicitacao();
            for (String material : EstoqueDoadorBO.MATERIAIS) {
                if (campos.containsKey(material)) {
                    solicitacoes.adicionarItem(pedido, material, Integer.parseInt(campos.get(material)));
                }
            }
            long id = solicitacoes.confirmar(sessao.contaId(), pedido, null);
            sessao.confirmacoes().put(confirmacao, id);
            return id;
        }
    }

    private Map<String, Object> detalharPedido(Sessao sessao, String consulta) throws IOException {
        Matcher id = CONSULTA_PEDIDO.matcher(consulta == null ? "" : consulta);
        if (!id.matches()) throw new FalhaFrontend(400, "Informe uma solicitação válida.");
        AceiteVO.DetalheSolicitacao detalhe = aceites.detalharParaDoador(idPedido(id.group(1)), sessao.contaId());
        return Map.of("status", detalhe.status().name(), "permiteAceiteTotal", detalhe.permiteAceiteTotal(),
                "permiteAceite", detalhe.permiteAceiteTotal()
                        || detalhe.status() == StatusSolicitacao.PARCIALMENTE_RESERVADA,
                "itens", detalhe.itens().stream().filter(item -> item.restante() > 0)
                        .map(item -> Map.of("material", item.material(), "restante", item.restante())).toList());
    }

    private Map<String, Object> registrarAceite(Sessao sessao, Map<String, String> campos) throws IOException {
        long pedido = idPedido(campos.getOrDefault("id", ""));
        TipoAceite tipo = switch (campos.getOrDefault("tipo", "")) {
            case "TOTAL" -> TipoAceite.TOTAL;
            case "PARCIAL" -> TipoAceite.PARCIAL;
            default -> throw new FalhaFrontend(400, "Escolha o aceite total ou parcial.");
        };
        String tentativa = campos.getOrDefault("tentativa", "");
        if (!tentativa.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw new FalhaFrontend(400, "Tentativa de aceite inválida.");
        }
        boolean confirmou = switch (campos.getOrDefault("confirmouSemEstoque", "false")) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new FalhaFrontend(400, "Confirmação de estoque inválida.");
        };
        List<ItemSolicitacao> itens = new ArrayList<>();
        for (var campo : campos.entrySet()) {
            if (!campo.getKey().startsWith("item:")) continue;
            String material = campo.getKey().substring("item:".length());
            if (tipo != TipoAceite.PARCIAL || !EstoqueDoadorBO.MATERIAIS.contains(material)) {
                throw new FalhaFrontend(400, "Material inválido para este aceite.");
            }
            itens.add(new ItemSolicitacao(material, Integer.parseInt(campo.getValue())));
        }
        if (tipo == TipoAceite.PARCIAL && itens.isEmpty()) {
            throw new FalhaFrontend(400, "Informe a quantidade de pelo menos um material.");
        }
        Map<String, String> dados = new HashMap<>(campos);
        dados.remove("token");
        AceiteVO.Resultado resultado;
        synchronized (sessao.aceitesConfirmados()) {
            AceiteConfirmado anterior = sessao.aceitesConfirmados().get(tentativa);
            if (anterior != null) {
                if (!anterior.dados().equals(dados)) {
                    throw new FalhaFrontend(409, "Esta tentativa já foi usada para outro aceite.");
                }
                resultado = anterior.resultado();
            } else {
                resultado = aceites.solicitarAceite(pedido, sessao.contaId(), tipo, itens, confirmou);
                if (resultado.situacao() == AceiteVO.SituacaoResultado.CONFIRMADO) {
                    sessao.aceitesConfirmados().put(tentativa, new AceiteConfirmado(Map.copyOf(dados), resultado));
                }
            }
        }
        Map<String, Object> contato = Map.of();
        if (resultado.situacao() == AceiteVO.SituacaoResultado.CONFIRMADO) {
            for (AceiteVO.Acompanhamento item : aceites.acompanharDoacoes(sessao.contaId())) {
                if (item.aceite().id() != resultado.aceiteId()) continue;
                contato = Map.of("nome", item.contraparte().nome(), "telefone", item.contraparte().telefone(),
                        "email", item.contraparte().email());
            }
        }
        return Map.of("situacao", resultado.situacao().name(), "aceiteId", resultado.aceiteId(),
                "mensagem", resultado.mensagem(), "contato", contato, "itensFaltantes", resultado.itensFaltantes().stream()
                        .map(item -> Map.of("material", item.material(), "solicitado", item.solicitado(),
                                "disponivelNoEstoque", item.disponivelNoEstoque())).toList());
    }

    private static long idPedido(String valor) {
        long id = Long.parseLong(valor);
        if (id <= 0) throw new FalhaFrontend(400, "Informe uma solicitação válida.");
        return id;
    }

    private List<Map<String, Object>> pedidosFrontend() throws IOException {
        record Pedido(String nome, String criadoEm, List<Map<String, Object>> itens) {}
        Map<String, Pedido> pedidos = new LinkedHashMap<>();
        for (var linha : solicitacoes.saldoParaAceite()) {
            Pedido pedido = pedidos.computeIfAbsent(linha.pedido(),
                    id -> new Pedido(linha.nome(), linha.criadoEm(), new ArrayList<>()));
            pedido.itens().add(Map.of("name", linha.material(), "quantity", linha.quantidade()));
        }
        return pedidos.entrySet().stream().map(entrada -> Map.<String, Object>of(
                "id", entrada.getKey(), "person", entrada.getValue().nome(), "createdAt", entrada.getValue().criadoEm(),
                "items", entrada.getValue().itens())).toList();
    }

    private static Map<String, Object> perfil(Sessao sessao) {
        return Map.of("id", sessao.contaId(), "name", sessao.nomeCompleto(), "role", sessao.tipo().name());
    }

    private static Sessao exigirPerfil(Sessao sessao, TipoConta tipo) {
        if (sessao == null) throw new FalhaFrontend(401, "Sua sessão expirou. Entre novamente.");
        if (sessao.tipo() != tipo) throw new FalhaFrontend(403, "Sua conta não pode executar esta ação.");
        return sessao;
    }

    private void abrirPagina(HttpExchange requisicao, String caminho) throws IOException {
        if ("/conta.css".equals(caminho)) {
            ServidorLocal.responder(requisicao, 200, "text/css", paginas.get(caminho));
            return;
        }
        Sessao sessao = obterSessao(requisicao);
        if ("/solicitacao".equals(caminho)) {
            if (beneficiarioAutorizado(requisicao, sessao)) {
                synchronized (sessao.rascunho()) {
                    exibirSolicitacao(requisicao, sessao, 200, "");
                }
            }
            return;
        }
        if ("/area-doador".equals(caminho) || "/area-beneficiario".equals(caminho)) {
            if (sessao == null) {
                ServidorLocal.redirecionar(requisicao, "/entrar");
            } else if (!sessao.area().equals(caminho)) {
                requisicao.sendResponseHeaders(403, -1);
            } else if (sessao.tipo() == TipoConta.DOADOR) {
                String aviso = "estoque=atualizado".equals(requisicao.getRequestURI().getRawQuery())
                        ? "Material adicionado ao estoque." : "";
                exibirEstoque(requisicao, sessao, 200, "", aviso);
            } else {
                exibirAreaBeneficiario(requisicao, sessao, "");
            }
            return;
        }
        if (sessao != null) {
            ServidorLocal.redirecionar(requisicao, sessao.area());
            return;
        }
        String consulta = requisicao.getRequestURI().getRawQuery();
        boolean beneficiario = "cadastro=BENEFICIARIO".equals(consulta);
        boolean contaCriada = "/entrar".equals(caminho) && (beneficiario || "cadastro=DOADOR".equals(consulta));
        exibir(requisicao, caminho, 200, Map.of(
                "aviso", contaCriada ? "Conta criada. Entre com seu e-mail e sua senha." : "",
                "beneficiario-selecionado", beneficiario ? "selected" : ""));
    }

    private void enviarFormulario(HttpExchange requisicao, String caminho) throws IOException {
        Map<String, String> campos;
        try {
            campos = ServidorLocal.lerCampos(requisicao);
        } catch (IllegalArgumentException excecao) {
            erroFormulario(requisicao, 400, "Não foi possível ler o formulário.");
            return;
        }

        String token = lerCookie(requisicao, "formulario");
        if (!token.matches("[0-9a-f-]{36}") || !token.equals(campos.get("token"))) {
            erroFormulario(requisicao, 403, "Reabra a página e envie o formulário novamente.");
            return;
        }

        if ("/sair".equals(caminho)) {
            encerrarSessao(requisicao);
            ServidorLocal.redirecionar(requisicao, "/entrar");
            return;
        }
        Sessao sessao = obterSessao(requisicao);
        if ("/area-beneficiario".equals(caminho)) {
            if (beneficiarioAutorizado(requisicao, sessao)) {
                exibirAreaBeneficiario(requisicao, sessao, contas.gerarCodigoVinculo(sessao.contaId()));
            }
            return;
        }
        if ("/solicitacao".equals(caminho)) {
            if (beneficiarioAutorizado(requisicao, sessao)) {
                synchronized (sessao.rascunho()) {
                    alterarSolicitacao(requisicao, sessao, campos);
                }
            }
            return;
        }
        if ("/area-doador".equals(caminho)) {
            if (sessao == null) {
                ServidorLocal.redirecionar(requisicao, "/entrar");
            } else if (sessao.tipo() != TipoConta.DOADOR) {
                requisicao.sendResponseHeaders(403, -1);
            } else {
                adicionarMaterial(requisicao, sessao, campos);
            }
            return;
        }
        if (sessao != null) {
            ServidorLocal.redirecionar(requisicao, sessao.area());
            return;
        }

        try {
            if ("/cadastro".equals(caminho)) {
                cadastrar(requisicao, campos);
            } else {
                entrar(requisicao, campos);
            }
        } catch (IOException excecao) {
            erroFormulario(requisicao, 503, "O banco está indisponível. Tente novamente.");
        }
    }

    private void adicionarMaterial(HttpExchange requisicao, Sessao sessao, Map<String, String> campos)
            throws IOException {
        try {
            registrarMaterial(sessao, campos);
        } catch (NumberFormatException excecao) {
            exibirEstoque(requisicao, sessao, 400, "Informe uma quantidade inteira válida.", "");
            return;
        } catch (ExcecaoEstoqueInvalido excecao) {
            exibirEstoque(requisicao, sessao, 400, excecao.getMessage(), "");
            return;
        } catch (IOException excecao) {
            erroFormulario(requisicao, 503, "O banco está indisponível. Tente novamente.");
            return;
        }
        ServidorLocal.redirecionar(requisicao, "/area-doador?estoque=atualizado");
    }

    private void registrarMaterial(Sessao sessao, Map<String, String> campos) throws IOException {
        int quantidade = Integer.parseInt(campos.getOrDefault("quantidade", ""));
        estoque.adicionar(sessao.email(), new ItemEstoqueVO(campos.getOrDefault("material", ""), quantidade));
    }

    private void exibirAreaBeneficiario(HttpExchange requisicao, Sessao sessao, String codigo) throws IOException {
        try {
            String ofertas = linhasPainel(solicitacoes.materiaisOferecidos());
            exibir(requisicao, "/area-beneficiario", 200, Map.of(
                    "nome", ServidorLocal.escaparHtml(sessao.nomeCompleto()), "ofertas", ofertas,
                    "sem-ofertas", ofertas.isEmpty() ? "" : "hidden", "com-ofertas", ofertas.isEmpty() ? "hidden" : "",
                    "codigo-vinculo", ServidorLocal.escaparHtml(codigo), "codigo-visivel", codigo.isEmpty() ? "hidden" : ""));
        } catch (IOException excecao) {
            erroFormulario(requisicao, 503, "Não foi possível consultar os materiais disponíveis.");
        }
    }

    private void exibirEstoque(HttpExchange requisicao, Sessao sessao, int codigo, String erro, String aviso)
            throws IOException {
        String pedidos;
        List<ItemEstoqueVO> itens;
        try {
            pedidos = linhasPainel(solicitacoes.materiaisSolicitados());
            itens = estoque.listar(sessao.email());
        } catch (IOException excecao) {
            erroFormulario(requisicao, 503, "Não foi possível consultar o estoque. Tente novamente.");
            return;
        }
        String linhas = itens.stream().map(item -> "<li>" + ServidorLocal.escaparHtml(item.material())
                + " <strong>" + item.quantidade() + " un.</strong></li>").collect(Collectors.joining());
        exibir(requisicao, "/area-doador", codigo, Map.of(
                "nome", ServidorLocal.escaparHtml(sessao.nomeCompleto()),
                "erro", ServidorLocal.escaparHtml(erro), "aviso", aviso,
                "materiais", ServidorLocal.opcoesMateriais(), "itens", linhas,
                "pedidos", pedidos, "sem-pedidos", pedidos.isEmpty() ? "" : "hidden",
                "com-pedidos", pedidos.isEmpty() ? "hidden" : "", "estoque-vazio", itens.isEmpty() ? "" : "hidden"));
    }

    private String linhasPainel(List<LinhaPainelVO> itens) {
        StringBuilder linhas = new StringBuilder();
        for (var item : itens) {
            linhas.append("<tr>");
            if (!item.pedido().isEmpty()) linhas.append("<td>#").append(item.pedido()).append("</td>");
            linhas.append("<td>").append(ServidorLocal.escaparHtml(item.material())).append("</td><td>")
                    .append(item.quantidade()).append("</td><td>")
                    .append(ServidorLocal.escaparHtml(item.nome())).append("</td></tr>");
        }
        return linhas.toString();
    }

    private boolean beneficiarioAutorizado(HttpExchange requisicao, Sessao sessao) throws IOException {
        if (sessao == null) {
            ServidorLocal.redirecionar(requisicao, "/entrar");
            return false;
        }
        if (sessao.tipo() != TipoConta.BENEFICIARIO) {
            requisicao.sendResponseHeaders(403, -1);
            return false;
        }
        return true;
    }

    private void alterarSolicitacao(HttpExchange requisicao, Sessao sessao, Map<String, String> campos)
            throws IOException {
        Solicitacao pedido = sessao.rascunho();
        try {
            switch (campos.getOrDefault("acao", "")) {
                case "adicionar" -> {
                    String material = campos.getOrDefault("material", "");
                    solicitacoes.adicionarItem(pedido, material, Integer.parseInt(campos.getOrDefault("quantidade", "")));
                }
                case "confirmar" -> {
                    if (!pedido.estaConfirmada()) {
                        solicitacoes.confirmar(sessao.contaId(), pedido, null);
                    }
                }
                case "reiniciar" -> pedido.reiniciar();
                default -> throw new IllegalArgumentException("Ação inválida.");
            }
        } catch (NumberFormatException excecao) {
            exibirSolicitacao(requisicao, sessao, 400, "Informe uma quantidade inteira válida.");
            return;
        } catch (IllegalArgumentException | IllegalStateException excecao) {
            exibirSolicitacao(requisicao, sessao, 400, excecao.getMessage());
            return;
        } catch (IOException excecao) {
            erroFormulario(requisicao, 503, "Não foi possível salvar a solicitação. Tente novamente.");
            return;
        }
        ServidorLocal.redirecionar(requisicao, "/solicitacao");
    }

    private void exibirSolicitacao(HttpExchange requisicao, Sessao sessao, int codigo, String erro)
            throws IOException {
        Solicitacao pedido = sessao.rascunho();
        String itens = pedido.itens().stream().map(item -> "<li><span>" + ServidorLocal.escaparHtml(item.material())
                + "</span><strong>" + item.quantidade() + " un.</strong></li>").collect(Collectors.joining());
        exibir(requisicao, "/solicitacao", codigo, Map.of(
                "erro", ServidorLocal.escaparHtml(erro), "itens", itens,
                "materiais", ServidorLocal.opcoesMateriais(), "lista-vazia", itens.isEmpty() ? "" : "hidden",
                "edicao", pedido.estaConfirmada() ? "hidden" : "",
                "confirmada", pedido.estaConfirmada() ? "" : "hidden"));
    }

    private void cadastrar(HttpExchange requisicao, Map<String, String> campos) throws IOException {
        TipoConta tipo;
        try {
            tipo = tipoCadastro(campos);
        } catch (IllegalArgumentException excecao) {
            erroFormulario(requisicao, 400, "Selecione um tipo de conta válido.");
            return;
        }

        try {
            contas.cadastrar(tipo, dadosCadastro(campos));
        } catch (ExcecaoCadastroInvalido excecao) {
            exibirCadastroComErros(requisicao, tipo, campos, 400, excecao.erros());
            return;
        } catch (ExcecaoEmailJaCadastrado excecao) {
            exibirCadastroComErros(requisicao, tipo, campos, 409, List.of(excecao.getMessage()));
            return;
        }
        ServidorLocal.redirecionar(requisicao, "/entrar?cadastro=" + tipo.name());
    }

    private static TipoConta tipoCadastro(Map<String, String> campos) {
        return switch (campos.getOrDefault("tipo", "")) {
            case "DOADOR" -> TipoConta.DOADOR;
            case "BENEFICIARIO" -> TipoConta.BENEFICIARIO;
            default -> throw new IllegalArgumentException("Selecione um tipo de conta válido.");
        };
    }

    private static CadastroContaVO dadosCadastro(Map<String, String> campos) {
        return new CadastroContaVO(campos.get("nome"), campos.get("email"), campos.get("senha"), campos.get("telefone"),
                campos.get("logradouro"), campos.get("numero"), campos.get("complemento"), campos.get("bairro"),
                campos.get("cep"), campos.get("municipio"), campos.get("estado"));
    }

    private void exibirCadastroComErros(HttpExchange requisicao, TipoConta tipo, Map<String, String> campos,
                                        int codigo, List<String> erros) throws IOException {
        String lista = erros.stream().map(ServidorLocal::escaparHtml)
                .map(erro -> "<li>" + erro + "</li>").collect(Collectors.joining());
        Map<String, String> valores = new HashMap<>();
        for (String campo : List.of("nome", "email", "telefone", "logradouro", "numero",
                "complemento", "bairro", "cep", "municipio", "estado")) {
            valores.put(campo, ServidorLocal.escaparHtml(campos.getOrDefault(campo, "")));
        }
        valores.put("erros", lista);
        valores.put("beneficiario-selecionado", tipo == TipoConta.BENEFICIARIO ? "selected" : "");
        exibir(requisicao, "/cadastro", codigo, valores);
    }

    private void entrar(HttpExchange requisicao, Map<String, String> campos) throws IOException {
        Optional<Conta> conta = autenticar(campos);
        if (conta.isEmpty()) {
            exibir(requisicao, "/entrar", 401, Map.of(
                    "erro", "E-mail ou senha incorretos.",
                    "email", ServidorLocal.escaparHtml(campos.getOrDefault("email", ""))));
            return;
        }
        ServidorLocal.redirecionar(requisicao, criarSessao(requisicao, conta.get()).area());
    }

    private Optional<Conta> autenticar(Map<String, String> campos) throws IOException {
        return contas.autenticar(new AcessoVO(campos.getOrDefault("email", ""), campos.getOrDefault("senha", "")));
    }

    private Sessao criarSessao(HttpExchange requisicao, Conta autenticada) {
        return criarSessao(requisicao, autenticada, false);
    }

    private Sessao criarSessao(HttpExchange requisicao, Conta autenticada, boolean seguro) {
        Instant agora = Instant.now();
        sessoes.values().removeIf(sessao -> !sessao.expiraEm().isAfter(agora));
        String identificador = UUID.randomUUID().toString();
        Sessao sessao = new Sessao(autenticada.id(), autenticada.email(), autenticada.nomeCompleto(),
                autenticada.tipo(), autenticada.areaInicial(), agora.plusSeconds(DURACAO_SESSAO), new Solicitacao(),
                new HashMap<>(), new HashMap<>());
        sessoes.put(identificador, sessao);
        definirCookie(requisicao, "sessao", identificador, DURACAO_SESSAO, seguro);
        return sessao;
    }

    private void encerrarSessao(HttpExchange requisicao) {
        sessoes.remove(lerCookie(requisicao, "sessao"));
        definirCookie(requisicao, "sessao", "", 0);
    }

    private Sessao obterSessao(HttpExchange requisicao) {
        String identificador = lerCookie(requisicao, "sessao");
        Sessao sessao = sessoes.get(identificador);
        if (sessao != null && !sessao.expiraEm().isAfter(Instant.now())) {
            sessoes.remove(identificador);
            return null;
        }
        return sessao;
    }

    private void exibir(HttpExchange requisicao, String caminho, int codigo,
                        Map<String, String> valores) throws IOException {
        Map<String, String> campos = new HashMap<>(valores);
        String token = tokenFormulario(requisicao);
        if ("/cadastro".equals(caminho)) {
            campos.put("ufs", localidades.keySet().stream().map(uf ->
                    "<option" + (uf.equals(valores.get("estado")) ? " selected" : "") + ">" + uf + "</option>")
                    .collect(Collectors.joining()));
            campos.put("municipios", gruposMunicipios);
        }
        campos.put("token", token);
        for (String campo : List.of("erro", "erros", "aviso")) {
            campos.put(campo + "-visivel", valores.getOrDefault(campo, "").isEmpty() ? "hidden" : "");
        }
        String html = MARCADOR.matcher(paginas.get(caminho))
                .replaceAll(marcador -> Matcher.quoteReplacement(campos.getOrDefault(marcador.group(1), "")));
        ServidorLocal.responder(requisicao, codigo, "text/html", html);
    }

    private String tokenFormulario(HttpExchange requisicao) {
        String token = lerCookie(requisicao, "formulario");
        if (!token.matches("[0-9a-f-]{36}")) {
            token = UUID.randomUUID().toString();
            definirCookie(requisicao, "formulario", token, DURACAO_SESSAO);
        }
        return token;
    }

    private String lerCookie(HttpExchange requisicao, String nome) {
        for (String linha : requisicao.getRequestHeaders().getOrDefault("Cookie", List.of())) {
            for (String cookie : linha.split(";")) {
                String par = cookie.strip();
                if (par.startsWith(nome + "=")) {
                    return par.substring(nome.length() + 1);
                }
            }
        }
        return "";
    }

    private void definirCookie(HttpExchange requisicao, String nome, String valor, int duracao) {
        definirCookie(requisicao, nome, valor, duracao, false);
    }

    private void definirCookie(HttpExchange requisicao, String nome, String valor, int duracao, boolean seguro) {
        requisicao.getResponseHeaders().add("Set-Cookie", nome + "=" + valor
                + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + duracao + (seguro ? "; Secure" : ""));
    }

    private void erroFormulario(HttpExchange requisicao, int codigo, String mensagem) throws IOException {
        ServidorLocal.responder(requisicao, codigo, "text/html", """
                <!doctype html>
                <html lang="pt-BR">
                <head><meta charset="utf-8"><title>Não foi possível continuar</title></head>
                <body><main><h1>Não foi possível continuar</h1><p>%s</p>
                <a href="/entrar">Voltar ao acesso</a></main></body>
                </html>
                """.formatted(mensagem));
    }

    private String lerArquivo(String nome) throws IOException {
        return Files.readString(Path.of("src", "view", nome), StandardCharsets.UTF_8);
    }

    private record Sessao(long contaId, String email, String nomeCompleto, TipoConta tipo, String area,
                          Instant expiraEm, Solicitacao rascunho, Map<String, Long> confirmacoes,
                          Map<String, AceiteConfirmado> aceitesConfirmados) {}

    private record AceiteConfirmado(Map<String, String> dados, AceiteVO.Resultado resultado) {}

    private static final class FalhaFrontend extends RuntimeException {
        private final int codigo;

        private FalhaFrontend(int codigo, String mensagem) {
            super(mensagem);
            this.codigo = codigo;
        }
    }
}
