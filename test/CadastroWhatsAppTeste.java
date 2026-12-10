package view;

import bo.AceiteBO;
import bo.AvisoWhatsAppBO;
import bo.ConfirmacaoAceite;
import bo.ContaBO;
import bo.EstoqueDoadorBO;
import bo.ExcecaoCadastroInvalido;
import bo.ExcecaoEmailJaCadastrado;
import bo.ItemSolicitacao;
import bo.ProtecaoSenhaPbkdf2;
import bo.SolicitacaoBO;
import bo.StatusAceite;
import bo.StatusSolicitacao;
import bo.TipoAceite;
import bo.TipoConta;
import com.sun.net.httpserver.HttpServer;
import dao.AceiteDAO;
import dao.AvisoWhatsAppDAO;
import dao.AdaptadorSqlite;
import dao.BancoLocal;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import dao.PainelDoacoesDAO;
import vo.AcessoVO;
import vo.CadastroContaVO;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class CadastroWhatsAppTeste {
    private static final String CONVERSA = "5582999990000@c.us";

    public static void main(String[] args) throws Exception {
        verificarCicloDoBancoLocal();
        Path pasta = Files.createTempDirectory("cadastro-whatsapp-");
        Path banco = pasta.resolve("conecta-doacoes.sqlite");
        try {
            AdaptadorSqlite sqlite = BancoLocal.abrir(pasta);
            Map<String, List<String>> localidades = Map.of("AL", List.of("Maceió"));
            ContaBO contas = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(), localidades);
            contas.cadastrar(TipoConta.DOADOR, dados("site@example.com", "Maceió", "senha-do-site"));
            exigir(contas.autenticar(new AcessoVO("site@example.com", "senha-do-site")).isPresent());

            try {
                contas.cadastrarPeloWhatsApp(CONVERSA, dados("chat@example.com", "Recife", null), true);
                throw new AssertionError("Município de outra UF aceito");
            } catch (ExcecaoCadastroInvalido esperado) {
                exigir(!contas.conversaCadastrada(CONVERSA));
            }
            try {
                contas.cadastrarPeloWhatsApp(CONVERSA, dados("SITE@example.com", "Maceió", null), true);
                throw new AssertionError("E-mail do site aceito novamente");
            } catch (ExcecaoEmailJaCadastrado esperado) {
                exigir(!contas.conversaCadastrada(CONVERSA));
            }

            CadastroContaVO cadastro = dados("chat@example.com", "maceio", null);
            contas.cadastrarPeloWhatsApp(CONVERSA, cadastro, true);
            contas.cadastrarPeloWhatsApp(CONVERSA, cadastro, false);
            ContaSqliteDAO reaberto = new ContaSqliteDAO(new AdaptadorSqlite(banco));
            exigir(reaberto.conversaCadastrada(CONVERSA));
            exigir(reaberto.buscarPorEmail(TipoConta.BENEFICIARIO, "chat@example.com")
                    .orElseThrow().municipio().equals("Maceió"));
            exigir("1|1".equals(sqlite.executar("SELECT COUNT(*), MAX(receber_avisos) FROM contas_whatsapp;")));
            exigir("2".equals(sqlite.executar("SELECT COUNT(*) FROM contas;")));
            exigir(contas.autenticar(new AcessoVO("chat@example.com", "qualquer-senha")).isEmpty());
            verificarApi(contas, sqlite);
            System.out.println("CadastroWhatsAppTeste passou.");
        } finally {
            Files.deleteIfExists(banco);
            Files.delete(pasta);
        }
    }

    private static void verificarCicloDoBancoLocal() throws IOException {
        Path temporaria = Files.createTempDirectory("banco-local-");
        Path pasta = temporaria.resolve("dados-locais");
        Path banco = pasta.resolve("conecta-doacoes.sqlite");
        try {
            AdaptadorSqlite sqlite = BancoLocal.abrir(pasta);
            exigir(Files.isRegularFile(banco));
            exigirBancoVazio(sqlite);
            ContaBO contas = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(),
                    Map.of("AL", List.of("Maceió")));
            contas.cadastrar(TipoConta.DOADOR, dados("doador@example.com", "Maceió", "senha-do-site"));
            contas.cadastrarPeloWhatsApp(CONVERSA, dados("beneficiario@example.com", "Maceió", null), true);
            long idConta = contas.perfilWhatsApp(CONVERSA).orElseThrow().conta().id();
            SolicitacaoBO solicitacoes = new SolicitacaoBO(new PainelDoacoesDAO(sqlite));
            var pedido = new bo.Solicitacao();
            solicitacoes.adicionarItem(pedido, "Caderno", 3);
            long idPedido = solicitacoes.confirmar(idConta, pedido, "banco-local-teste");
            sqlite.executar("""
                    INSERT INTO estoque_doador (doador_id, material, quantidade)
                    SELECT id, 'Caderno', 20 FROM contas WHERE email = 'doador@example.com';
                    """);
            simularBancoAnterior(sqlite);
            sqlite.executar("DELETE FROM preferencias_avisos;");

            AdaptadorSqlite sqliteReaberto = BancoLocal.abrir(pasta);
            ContaBO reaberto = new ContaBO(new ContaSqliteDAO(sqliteReaberto), new ProtecaoSenhaPbkdf2(),
                    Map.of("AL", List.of("Maceió")));
            SolicitacaoBO solicitacoesReabertas = new SolicitacaoBO(new PainelDoacoesDAO(sqliteReaberto));
            exigir(sqliteReaberto.executar("PRAGMA foreign_key_check;").isEmpty());
            long idDoador = reaberto.autenticar(new AcessoVO("doador@example.com", "senha-do-site")).orElseThrow().id();
            var perfil = reaberto.perfilWhatsApp(CONVERSA).orElseThrow();
            exigir(perfil.conta().id() == idConta && perfil.receberAvisos());
            exigir(solicitacoesReabertas.listar(idConta).get(0).id() == idPedido);
            exigir(solicitacoesReabertas.catalogo().get(0).quantidade() == 20);
            exigir("1".equals(sqliteReaberto.executar("SELECT COUNT(*) FROM solicitacoes_whatsapp;")));
            verificarAceite(pasta, sqliteReaberto, idPedido, idDoador, idConta);
            var avisos = new AvisoWhatsAppBO(new AvisoWhatsAppDAO(sqliteReaberto));
            var aviso = avisos.proximo().orElseThrow();
            exigir(aviso.destino().equals(CONVERSA) && aviso.texto().contains("#" + idPedido));
            exigir(reaberto.atualizarPerfilWhatsApp(CONVERSA, Map.of("receberAvisos", "false")));
            exigir(!avisos.consultar(idConta).ativa());
            exigir(reaberto.atualizarPerfilWhatsApp(CONVERSA, Map.of("receberAvisos", "true")));
            exigir(avisos.consultar(idConta).ativa());
            sqliteReaberto.executar("UPDATE contas SET telefone = '+5582999990042' WHERE id = " + idConta + ";");
            exigir(!avisos.consultar(idConta).ativa());
            exigir(!avisos.podeEnviar(aviso.chave(), aviso.tipo()));
            exigirCadastroInvalido(() -> reaberto.atualizarPerfilWhatsApp(CONVERSA, Map.of("receberAvisos", "true")));

            contas.cadastrarPeloWhatsApp("123@lid", dados("", "Maceió", null), false);
            contas.cadastrarPeloWhatsApp("124@lid", dados(null, "Maceió", null), false);
            exigir("2".equals(sqlite.executar("SELECT COUNT(*) FROM contas WHERE email IS NULL;")));
            exigir(reaberto.conversaCadastrada("123@lid") && reaberto.conversaCadastrada("124@lid"));
            exigir(reaberto.atualizarPerfilWhatsApp("123@lid", Map.of("nome", "Ana Lima")));
            exigir(reaberto.atualizarPerfilWhatsApp("124@lid", Map.of("email", "novo@example.com")));
            exigir("1".equals(sqlite.executar("SELECT COUNT(*) FROM contas WHERE email IS NULL;")));
            exigirCadastroInvalido(() -> contas.cadastrar(TipoConta.BENEFICIARIO, dados("", "Maceió", "senha-do-site")));
            exigirCadastroInvalido(() -> contas.cadastrarPeloWhatsApp("125@lid", dados("inválido", "Maceió", null), false));

            Files.delete(banco);
            AdaptadorSqlite recriado = BancoLocal.abrir(pasta);
            exigir(Files.isRegularFile(banco));
            exigirBancoVazio(recriado);
        } finally {
            Files.deleteIfExists(banco);
            Files.deleteIfExists(pasta);
            Files.delete(temporaria);
        }
    }

    private static void simularBancoAnterior(AdaptadorSqlite sqlite) throws IOException {
        String tabelaAntiga = sqlite.executar("SELECT sql FROM sqlite_schema WHERE name = 'contas';")
                .replace("CREATE TABLE contas (", "CREATE TABLE contas_anteriores (")
                .replace("email TEXT,", "email TEXT NOT NULL,");
        sqlite.executar("""
                PRAGMA foreign_keys = OFF;
                BEGIN IMMEDIATE;
                %s;
                INSERT INTO contas_anteriores SELECT * FROM contas;
                DROP TABLE contas;
                ALTER TABLE contas_anteriores RENAME TO contas;
                DROP TABLE itens_aceite;
                DROP TABLE aceites;
                ALTER TABLE solicitacoes DROP COLUMN status;
                COMMIT;
                """.formatted(tabelaAntiga));
        exigir("1".equals(sqlite.executar("SELECT [notnull] FROM pragma_table_info('contas') WHERE name = 'email';")));
        exigir(sqlite.executar("SELECT 1 FROM pragma_table_info('solicitacoes') WHERE name = 'status';").isEmpty());
    }

    private static void verificarAceite(Path pasta, AdaptadorSqlite sqlite, long idPedido, long idDoador, long idConta)
            throws IOException {
        AceiteDAO aceites = new AceiteDAO(sqlite);
        exigir(aceites.buscarEstadoSolicitacao(idPedido).orElseThrow().status() == StatusSolicitacao.ABERTA);
        var itens = List.of(new ItemSolicitacao("Caderno", 3));
        long idAceite = aceites.registrarAceite(idPedido, idDoador, TipoAceite.TOTAL, itens, false);
        exigir(idAceite > 0);
        var aceite = aceites.listarPorDoador(idDoador).get(0);
        exigir(aceite.id() == idAceite && aceite.status() == StatusAceite.RESERVADO && aceite.itens().size() == 1);
        ItemSolicitacao reservado = aceite.itens().get(0);
        exigir("Caderno".equals(reservado.material()) && reservado.quantidade() == 3);
        exigir(!aceite.criadoEm().isBlank() && aceite.confirmacaoDoador() == ConfirmacaoAceite.PENDENTE);
        exigir(aceites.buscarEstoqueDoador(idDoador).get("Caderno") == 17);
        exigir(aceites.registrarConfirmacao(idAceite, idDoador, true, ConfirmacaoAceite.ENTREGUE));
        exigir(aceites.registrarConfirmacao(idAceite, idConta, false, ConfirmacaoAceite.ENTREGUE));

        AceiteDAO reaberto = new AceiteDAO(BancoLocal.abrir(pasta));
        exigir(reaberto.listarPorSolicitacao(idPedido).get(0).status() == StatusAceite.ENTREGUE);
        exigir(reaberto.buscarEstadoSolicitacao(idPedido).orElseThrow().status() == StatusSolicitacao.ENTREGUE);
    }

    private static void exigirBancoVazio(AdaptadorSqlite sqlite) throws IOException {
        exigir("0|0|0|0|0|0|0|0".equals(sqlite.executar("""
                SELECT (SELECT COUNT(*) FROM contas),
                       (SELECT COUNT(*) FROM contas_whatsapp),
                       (SELECT COUNT(*) FROM estoque_doador),
                       (SELECT COUNT(*) FROM solicitacoes),
                       (SELECT COUNT(*) FROM itens_solicitacao),
                       (SELECT COUNT(*) FROM solicitacoes_whatsapp),
                       (SELECT COUNT(*) FROM aceites),
                       (SELECT COUNT(*) FROM itens_aceite);
                """)));
    }

    private static void exigirCadastroInvalido(AcaoCadastro cadastro) throws IOException {
        try {
            cadastro.executar();
            throw new AssertionError("Cadastro inválido foi aceito");
        } catch (ExcecaoCadastroInvalido esperado) {
            exigir(!esperado.erros().isEmpty());
        }
    }

    @FunctionalInterface
    private interface AcaoCadastro {
        void executar() throws IOException;
    }

    private static void verificarApi(ContaBO contas, AdaptadorSqlite sqlite) throws IOException, InterruptedException {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var endereco = new java.util.concurrent.atomic.AtomicReference<>("");
        ContaWhatsApp api = new ContaWhatsApp(contas, new SolicitacaoBO(new PainelDoacoesDAO(sqlite)),
                new AvisoWhatsAppBO(new AvisoWhatsAppDAO(sqlite)), "token-teste",
                endereco::get);
        servidor.createContext("/", api::atender);
        servidor.start();
        try {
            HttpClient cliente = HttpClient.newHttpClient();
            exigir(requisitar(servidor, cliente, "/site", "", "incorreto").statusCode() == 403);
            exigir(requisitar(servidor, cliente, "/site", "", "token-teste").body().isEmpty());
            endereco.set("https://conecta-teste.trycloudflare.com");
            exigir(requisitar(servidor, cliente, "/site", "", "token-teste").body().equals(endereco.get()));
            endereco.set("");
            exigir(requisitar(servidor, cliente, "/site", "", "token-teste").body().isEmpty());
            String conversa = "conversa=987654321%40lid";
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "incorreto").statusCode() == 403);
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "token-teste").body().equals("nova"));
            verificarValidacaoDeCampos(servidor, cliente, sqlite, conversa);
            exigir(requisitar(servidor, cliente, "/cadastro", conversa, "token-teste").statusCode() == 422);
            String dados = conversa + "&nome=Ana+Souza&email=lid%40example.com&telefone=%2B5582999990001"
                    + "&logradouro=Rua+das+Flores&numero=20&bairro=Centro&cep=57000-000"
                    + "&municipio=Maceio&estado=AL&receberAvisos=false";
            exigir(requisitar(servidor, cliente, "/cadastro", dados, "token-teste").statusCode() == 200);
            exigir(requisitar(servidor, cliente, "/consulta", conversa, "token-teste").body().equals("cadastrada"));
            verificarSolicitacoes(servidor, cliente, contas, sqlite, conversa);
        } finally {
            servidor.stop(0);
        }
    }

    private static void verificarValidacaoDeCampos(HttpServer servidor, HttpClient cliente, AdaptadorSqlite sqlite,
                                                   String conversa) throws IOException, InterruptedException {
        String rota = "/cadastro/validar";
        String antes = sqlite.executar("SELECT COUNT(*) FROM contas;");
        for (String invalido : List.of("campo=cep&valor=abc57000000", "campo=telefone&valor=8299",
                "campo=estado&valor=XX", "campo=municipio&estado=AL&valor=Recife",
                "campo=nome&valor=", "campo=receberAvisos&valor=talvez")) {
            exigir(requisitar(servidor, cliente, rota, conversa + "&" + invalido, "token-teste").statusCode() == 422);
        }
        exigir(requisitar(servidor, cliente, rota, conversa + "&campo=email&valor=SITE%40example.com",
                "token-teste").statusCode() == 409);
        for (String valido : List.of("campo=email&valor=", "campo=complemento&valor=",
                "campo=cep&valor=57000-000", "campo=municipio&estado=al&valor=maceio")) {
            exigir(requisitar(servidor, cliente, rota, conversa + "&" + valido, "token-teste").body().equals("valido"));
        }
        exigir(requisitar(servidor, cliente, rota, conversa + "&campo=estado&valor=PE&municipio=Maceio",
                "token-teste").body().equals("revisar-municipio"));
        exigir(antes.equals(sqlite.executar("SELECT COUNT(*) FROM contas;")));
        exigir(requisitar(servidor, cliente, "/consulta", conversa, "token-teste").body().equals("nova"));
    }

    private static void verificarSolicitacoes(HttpServer servidor, HttpClient cliente, ContaBO contas,
                                              AdaptadorSqlite sqlite, String conversa)
            throws IOException, InterruptedException {
        sqlite.executar("""
                INSERT INTO estoque_doador (doador_id, material, quantidade)
                SELECT id, 'Caderno', 20 FROM contas WHERE email = 'site@example.com';
                INSERT INTO estoque_doador (doador_id, material, quantidade)
                SELECT id, 'Caneta', 5 FROM contas WHERE email = 'site@example.com';
                """);
        exigir(requisitar(servidor, cliente, "/catalogo", conversa, "token-teste").body()
                .equals("Caderno|20\nCaneta|5"));
        exigir(requisitar(servidor, cliente, "/solicitacoes", "conversa=1%40lid", "token-teste").statusCode() == 403);

        String formulario = conversa + "&quantidadeItens=2&confirmacao=ae31e8bb-105d-41ac-ac80-60195ae51761"
                + "&material0=Caderno&quantidade0=3&material1=Caneta&quantidade1=2";
        var primeira = requisitar(servidor, cliente, "/solicitacao", formulario, "token-teste");
        String criadoEm = sqlite.executar("SELECT criado_em FROM solicitacoes;");
        var repetida = requisitar(servidor, cliente, "/solicitacao", formulario, "token-teste");
        exigir(primeira.statusCode() == 200 && primeira.body().equals(repetida.body()));
        exigir("1".equals(sqlite.executar("SELECT COUNT(*) FROM solicitacoes;")));
        exigir(criadoEm.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z"));
        exigir(criadoEm.equals(sqlite.executar("SELECT criado_em FROM solicitacoes;")));

        ContaSqliteDAO dao = new ContaSqliteDAO(sqlite);
        long contaId = dao.buscarPorEmail(TipoConta.BENEFICIARIO, "lid@example.com").orElseThrow().id();
        var regras = new SolicitacaoBO(new PainelDoacoesDAO(sqlite));
        var pedidoSite = new bo.Solicitacao();
        regras.adicionarItem(pedidoSite, "Caneta", 1);
        regras.confirmar(contaId, pedidoSite, null);
        exigir(requisitar(servidor, cliente, "/perfil", conversa + "&email=novo%40example.com", "token-teste")
                .statusCode() == 200);
        exigir(dao.buscarPorEmail(TipoConta.BENEFICIARIO, "novo@example.com").orElseThrow().id() == contaId);
        exigir(requisitar(servidor, cliente, "/perfil", conversa + "&email=site%40example.com", "token-teste")
                .statusCode() == 409);
        String historico = requisitar(servidor, cliente, "/solicitacoes", conversa, "token-teste").body();
        exigir(historico.startsWith("Solicitação #2") && historico.contains("Caderno: 3") && historico.contains("Caneta: 2"));
        exigir(requisitar(servidor, cliente, "/solicitacoes", "conversa=5582999990000%40c.us", "token-teste").body()
                .equals("Você ainda não tem solicitações."));
        exigir("20".equals(sqlite.executar("SELECT quantidade FROM estoque_doador WHERE material = 'Caderno';")));

        contas.cadastrar(TipoConta.BENEFICIARIO, dados("vinculo@example.com", "Maceió", "senha-do-site"));
        long contaSite = dao.buscarPorEmail(TipoConta.BENEFICIARIO, "vinculo@example.com").orElseThrow().id();
        String vinculo = "&codigo=" + gerarCodigoEPublicarPeloSite(contas, sqlite);
        exigir(requisitar(servidor, cliente, "/vinculo", "conversa=123%40lid" + vinculo, "token-teste").statusCode() == 200);
        exigir(requisitar(servidor, cliente, "/vinculo", "conversa=124%40lid" + vinculo, "token-teste").statusCode() == 409);
        exigir(dao.buscarPelaConversa("123@lid").orElseThrow().conta().id() == contaSite);
        exigir(requisitar(servidor, cliente, "/solicitacoes", "conversa=123%40lid", "token-teste")
                .body().contains("Caderno: 4"));
    }

    private static String gerarCodigoEPublicarPeloSite(ContaBO contas, AdaptadorSqlite sqlite)
            throws IOException, InterruptedException {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        PainelDoacoesDAO painel = new PainelDoacoesDAO(sqlite);
        ContaWeb site = new ContaWeb(contas, new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)), painel,
                new SolicitacaoBO(painel), new AceiteBO(new AceiteDAO(sqlite)), new AvisoWhatsAppBO(new AvisoWhatsAppDAO(sqlite)),
                Map.of("AL", List.of("Maceió")));
        servidor.createContext("/", site::atender);
        servidor.start();
        try {
            var cliente = HttpClient.newHttpClient();
            String base = "http://127.0.0.1:" + servidor.getAddress().getPort();
            var pagina = cliente.send(HttpRequest.newBuilder(URI.create(base + "/entrar")).build(),
                    HttpResponse.BodyHandlers.ofString());
            String formulario = pagina.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            String token = formulario.substring("formulario=".length());
            var login = enviarFormulario(cliente, base + "/entrar", formulario, token,
                    "email=vinculo%40example.com&senha=senha-do-site");
            exigir(login.statusCode() == 303);
            String sessao = login.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            String cookies = formulario + "; " + sessao;
            exigir(enviarFormulario(cliente, base + "/solicitacao", cookies, token,
                    "acao=adicionar&material=Caderno&quantidade=4").statusCode() == 303);
            exigir(enviarFormulario(cliente, base + "/solicitacao", cookies, token, "acao=confirmar").statusCode() == 303);
            String html = enviarFormulario(cliente, base + "/area-beneficiario", cookies, token, "").body();
            var codigo = java.util.regex.Pattern.compile("<code>([0-9a-f-]{36})</code>").matcher(html);
            exigir(codigo.find());
            return codigo.group(1);
        } finally {
            servidor.stop(0);
        }
    }

    private static HttpResponse<String> enviarFormulario(HttpClient cliente, String destino, String cookies,
                                                          String token, String campos)
            throws IOException, InterruptedException {
        HttpRequest requisicao = HttpRequest.newBuilder(URI.create(destino)).header("Cookie", cookies)
                .POST(HttpRequest.BodyPublishers.ofString("token=" + token + "&" + campos)).build();
        return cliente.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> requisitar(HttpServer servidor, HttpClient cliente, String rota,
                                                    String formulario, String token)
            throws IOException, InterruptedException {
        URI destino = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + rota);
        HttpRequest requisicao = HttpRequest.newBuilder(destino)
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(formulario)).build();
        return cliente.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private static CadastroContaVO dados(String email, String municipio, String senha) {
        return new CadastroContaVO("Ana Souza", email, senha, "+5582999990000",
                "Rua das Flores", "S/N", "", "Centro", "57000-000", municipio, "AL");
    }

    private static void exigir(boolean condicao) {
        if (!condicao) throw new AssertionError("Resultado inesperado no cadastro pelo WhatsApp");
    }
}
