package view;

import bo.ExcecaoCadastroInvalido;
import bo.ContaBO;
import bo.Solicitacao;
import dao.PainelDoacoesDAO;
import bo.Conta;
import bo.TipoConta;
import bo.EstoqueDoadorBO;
import bo.ExcecaoEstoqueInvalido;
import bo.ExcecaoEmailJaCadastrado;
import com.sun.net.httpserver.HttpExchange;
import vo.AcessoVO;
import vo.CadastroContaVO;
import vo.ItemEstoqueVO;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class ContaWeb {
    private static final int DURACAO_SESSAO = 1_800;
    private static final Pattern MARCADOR = Pattern.compile("\\{\\{([a-z-]+)}}");
    private final Map<String, List<String>> localidades = new java.util.TreeMap<>();
    private final String gruposMunicipios;
    private final PainelDoacoesDAO painel;
    private final ContaBO contas;
    private final EstoqueDoadorBO estoque;
    private final Map<String, String> paginas;
    private final Map<String, Sessao> sessoes = new HashMap<>();

    ContaWeb(ContaBO contas, EstoqueDoadorBO estoque, PainelDoacoesDAO painel) throws IOException {
        // Fonte: API de localidades do IBGE, municipios?view=nivelado.
        for (String linha : lerArquivo("municipios.txt").lines().toList()) {
            String[] par = linha.split("[|]", 2);
            localidades.computeIfAbsent(par[0], uf -> new java.util.ArrayList<>()).add(par[1]);
        }
        StringBuilder grupos = new StringBuilder();
        localidades.forEach((uf, nomes) -> {
            grupos.append("<optgroup label=\"").append(uf).append("\">");
            nomes.forEach(nome -> grupos.append("<option>").append(ServidorLocal.escaparHtml(nome)).append("</option>"));
            grupos.append("</optgroup>");
        });
        gruposMunicipios = grupos.toString();
        this.painel = painel;
        this.contas = contas;
        this.estoque = estoque;
        this.paginas = Map.of(
                "/solicitacao", lerArquivo("solicitacao.html"),
                "/entrar", lerArquivo("entrar.html"),
                "/cadastro", lerArquivo("cadastro.html"),
                "/area-doador", lerArquivo("area-doador.html"),
                "/area-beneficiario", lerArquivo("area-beneficiario.html"),
                "/conta.css", lerArquivo("conta.css"));
    }

    void atender(HttpExchange requisicao) throws IOException {
        try (requisicao) {
            String caminho = requisicao.getRequestURI().getPath();
            String metodo = requisicao.getRequestMethod();

            if ("/".equals(caminho) && "GET".equals(metodo)) {
                ServidorLocal.redirecionar(requisicao, "/entrar");
                return;
            }
            if (!paginas.containsKey(caminho) && !"/sair".equals(caminho)) {
                requisicao.sendResponseHeaders(404, -1);
                return;
            }
            boolean aceitaPost = List.of("/cadastro", "/entrar", "/area-doador", "/solicitacao", "/sair").contains(caminho);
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

    private void abrirPagina(HttpExchange requisicao, String caminho) throws IOException {
        if ("/conta.css".equals(caminho)) {
            ServidorLocal.responder(requisicao, 200, "text/css", paginas.get(caminho));
            return;
        }
        Sessao sessao = obterSessao(requisicao);
        if ("/solicitacao".equals(caminho)) {
            if (beneficiarioAutorizado(requisicao, sessao)) exibirSolicitacao(requisicao, sessao, 200, "");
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
                try {
                    String ofertas = linhasPainel(painel.disponiveis());
                    exibir(requisicao, caminho, 200, Map.of("nome", ServidorLocal.escaparHtml(sessao.nomeCompleto()),
                            "ofertas", ofertas, "sem-ofertas", ofertas.isEmpty() ? "" : "hidden",
                            "com-ofertas", ofertas.isEmpty() ? "hidden" : ""));
                } catch (IOException excecao) {
                    erroFormulario(requisicao, 503, "Não foi possível consultar os materiais disponíveis.");
                }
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
            sessoes.remove(lerCookie(requisicao, "sessao"));
            definirCookie(requisicao, "sessao", "", 0);
            ServidorLocal.redirecionar(requisicao, "/entrar");
            return;
        }
        Sessao sessao = obterSessao(requisicao);
        if ("/solicitacao".equals(caminho)) {
            if (beneficiarioAutorizado(requisicao, sessao)) alterarSolicitacao(requisicao, sessao, campos);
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
            int quantidade = Integer.parseInt(campos.getOrDefault("quantidade", ""));
            estoque.adicionar(sessao.email(), new ItemEstoqueVO(campos.getOrDefault("material", ""), quantidade));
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

    private void exibirEstoque(HttpExchange requisicao, Sessao sessao, int codigo, String erro, String aviso)
            throws IOException {
        String pedidos;
        List<ItemEstoqueVO> itens;
        try {
            pedidos = linhasPainel(painel.solicitados());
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

    private String linhasPainel(List<PainelDoacoesDAO.Linha> itens) {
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
                    if (!EstoqueDoadorBO.MATERIAIS.contains(material)) {
                        throw new IllegalArgumentException("Selecione um material da lista.");
                    }
                    pedido.adicionarItem(material, Integer.parseInt(campos.getOrDefault("quantidade", "")));
                }
                case "confirmar" -> {
                    if (!pedido.estaConfirmada()) {
                        if (pedido.itens().isEmpty()) throw new bo.ExcecaoSolicitacaoVazia();
                        painel.publicar(sessao.email(), pedido.itens());
                        pedido.confirmar();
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
            tipo = TipoConta.valueOf(campos.getOrDefault("tipo", ""));
        } catch (IllegalArgumentException excecao) {
            erroFormulario(requisicao, 400, "Selecione um tipo de conta válido.");
            return;
        }

        String uf = campos.getOrDefault("estado", "");
        if (!localidades.getOrDefault(uf, List.of()).contains(campos.getOrDefault("municipio", ""))) {
            exibirCadastroComErros(requisicao, tipo, campos, 400, List.of("Selecione uma UF e um município correspondente."));
            return;
        }
        CadastroContaVO cadastro = new CadastroContaVO(
                campos.get("nome"), campos.get("email"), campos.get("senha"), campos.get("telefone"),
                campos.get("logradouro"), campos.get("numero"), campos.get("complemento"),
                campos.get("bairro"), campos.get("cep"), campos.get("municipio"), campos.get("estado"));
        try {
            contas.cadastrar(tipo, cadastro);
        } catch (ExcecaoCadastroInvalido excecao) {
            exibirCadastroComErros(requisicao, tipo, campos, 400, excecao.erros());
            return;
        } catch (ExcecaoEmailJaCadastrado excecao) {
            exibirCadastroComErros(requisicao, tipo, campos, 409, List.of(excecao.getMessage()));
            return;
        }
        ServidorLocal.redirecionar(requisicao, "/entrar?cadastro=" + tipo.name());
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
        AcessoVO acesso = new AcessoVO(campos.getOrDefault("email", ""), campos.getOrDefault("senha", ""));
        Optional<Conta> conta = contas.autenticar(acesso);
        if (conta.isEmpty()) {
            exibir(requisicao, "/entrar", 401, Map.of(
                    "erro", "E-mail ou senha incorretos.",
                    "email", ServidorLocal.escaparHtml(acesso.email())));
            return;
        }
        Instant agora = Instant.now();
        sessoes.values().removeIf(sessao -> !sessao.expiraEm().isAfter(agora));
        String identificador = UUID.randomUUID().toString();
        Conta autenticada = conta.get();
        Sessao sessao = new Sessao(autenticada.email(), autenticada.nomeCompleto(),
                autenticada.tipo(), agora.plusSeconds(DURACAO_SESSAO), new Solicitacao());
        sessoes.put(identificador, sessao);
        definirCookie(requisicao, "sessao", identificador, DURACAO_SESSAO);
        ServidorLocal.redirecionar(requisicao, sessao.area());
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
        String token = lerCookie(requisicao, "formulario");
        if (!token.matches("[0-9a-f-]{36}")) {
            token = UUID.randomUUID().toString();
            definirCookie(requisicao, "formulario", token, DURACAO_SESSAO);
        }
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
        requisicao.getResponseHeaders().add("Set-Cookie", nome + "=" + valor
                + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + duracao);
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

    private record Sessao(String email, String nomeCompleto, TipoConta tipo, Instant expiraEm, Solicitacao rascunho) {
        private String area() {
            return tipo == TipoConta.DOADOR ? "/area-doador" : "/area-beneficiario";
        }
    }
}
