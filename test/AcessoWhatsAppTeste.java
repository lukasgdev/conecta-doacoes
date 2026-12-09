package view;

import bo.AceiteBO;
import bo.AvisoWhatsAppBO;
import bo.ContaBO;
import bo.EstoqueDoadorBO;
import bo.ProtecaoSenhaPbkdf2;
import bo.SolicitacaoBO;
import bo.TipoConta;
import com.sun.net.httpserver.HttpServer;
import dao.AdaptadorSqlite;
import dao.AceiteDAO;
import dao.AvisoWhatsAppDAO;
import dao.BancoLocal;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import dao.PainelDoacoesDAO;
import vo.CadastroContaVO;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

public final class AcessoWhatsAppTeste {
    private static final String HOST_PUBLICO = "https://conecta-teste.trycloudflare.com";
    private static final String SEM_EMAIL = "5582999991001@c.us";
    private static final Map<String, List<String>> LOCALIDADES = Map.of("AL", List.of("Maceió"));

    public static void main(String[] args) throws Exception {
        Path pasta = Files.createTempDirectory("acesso-whatsapp-");
        try {
            AdaptadorSqlite sqlite = BancoLocal.abrir(pasta);
            var relogio = new RelogioTeste();
            var contas = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(), LOCALIDADES, relogio);
            var painel = new PainelDoacoesDAO(sqlite);
            var solicitacoes = new SolicitacaoBO(painel);
            var enderecoSite = new AtomicReference<>("");
            var avisos = new AvisoWhatsAppBO(new AvisoWhatsAppDAO(sqlite));
            var bot = new ContaWhatsApp(contas, solicitacoes, avisos, "token-teste", enderecoSite::get);
            var site = new ContaWeb(contas, new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)),
                    painel, solicitacoes, new AceiteBO(new AceiteDAO(sqlite)), avisos, LOCALIDADES);
            HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            ExecutorService executor = Executors.newFixedThreadPool(2);
            servidor.setExecutor(executor);
            servidor.createContext("/", site::atender);
            HttpServer servidorBot = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            servidorBot.createContext("/", bot::atender);
            servidor.start();
            servidorBot.start();
            try {
                HttpClient cliente = HttpClient.newHttpClient();
                String web = "http://127.0.0.1:" + servidor.getAddress().getPort();
                String api = "http://127.0.0.1:" + servidorBot.getAddress().getPort();
                verificarVinculo(pasta, sqlite, contas, cliente, api, web);
                contas.cadastrarPeloWhatsApp(SEM_EMAIL, dados(null, "+5582999991001"), false);
                verificarLink(contas, relogio, enderecoSite, cliente, api, web);
            } finally {
                servidorBot.stop(0);
                servidor.stop(0);
                executor.shutdownNow();
            }
        } finally {
            Files.deleteIfExists(pasta.resolve("conecta-doacoes.sqlite"));
            Files.delete(pasta);
        }
        System.out.println("AcessoWhatsAppTeste passou.");
    }

    private static void verificarVinculo(Path pasta, AdaptadorSqlite sqlite, ContaBO contas,
                                         HttpClient cliente, String api, String web) throws Exception {
        String formulario = formulario(cliente, web + "/cadastro");
        var cadastro = enviar(cliente, web + "/api/cadastro", formulario, null,
                "tipo=BENEFICIARIO&nome=Ana+Souza&email=site%40example.com&senha=senha-do-site"
                        + "&telefone=%2882%29+99999-1002&logradouro=Rua&numero=20&bairro=Centro"
                        + "&cep=57000-000&municipio=Maceio&estado=AL");
        exigir(cadastro.statusCode() == 200, "cadastro pelo site");
        exigir("+5582999991002".equals(sqlite.executar("SELECT telefone FROM contas WHERE email = 'site@example.com';")),
                "telefone salvo no formato internacional");

        sqlite.executar("UPDATE contas SET telefone = '(82) 99999-1002' WHERE email = 'site@example.com';");
        BancoLocal.abrir(pasta);
        exigir("+5582999991002".equals(sqlite.executar("SELECT telefone FROM contas WHERE email = 'site@example.com';")),
                "normalização do telefone anterior");

        exigir("cadastrada".equals(bot(cliente, api, "/consulta",
                "conversa=123%40lid&remetente=5582999991002%40c.us").body()), "vínculo automático por número resolvido");
        var perfil = contas.perfilWhatsApp("123@lid").orElseThrow();
        exigir(!perfil.receberAvisos() && "site@example.com".equals(perfil.conta().email()), "titular e avisos do vínculo");
        exigir("cadastrada".equals(bot(cliente, api, "/consulta", "conversa=123%40lid").body()),
                "vínculo existente sem resolver telefone novamente");
        exigir("nova".equals(bot(cliente, api, "/consulta", "conversa=5582999991002%40c.us").body()),
                "conta já vinculada a outra conversa");
        contas.cadastrar(TipoConta.BENEFICIARIO, dados("direto@example.com", "(82) 99999-1005"));
        exigir("nova".equals(bot(cliente, api, "/consulta",
                "conversa=5582999991007%40c.us&remetente=5582999991005%40c.us").body()), "ignora remetente alternativo no c.us");
        exigir("cadastrada".equals(bot(cliente, api, "/consulta", "conversa=5582999991005%40c.us").body()),
                "vínculo direto com o identificador c.us");

        contas.cadastrar(TipoConta.BENEFICIARIO, dados("duplicada1@example.com", "(82) 99999-1003"));
        contas.cadastrar(TipoConta.BENEFICIARIO, dados("duplicada2@example.com", "5582999991003"));
        contas.cadastrar(TipoConta.DOADOR, dados("doador@example.com", "(82) 99999-1004"));
        exigir("nova".equals(bot(cliente, api, "/consulta", "conversa=5582999991003%40c.us").body()), "contas duplicadas");
        exigir("nova".equals(bot(cliente, api, "/consulta", "conversa=5582999991004%40c.us").body()), "perfil de doador");
        exigir("nova".equals(bot(cliente, api, "/consulta", "conversa=5582999991003%40lid").body()), "LID sem número");
        verificarVariante(contas, cliente, api);
    }

    private static void verificarVariante(ContaBO contas, HttpClient cliente, String api) throws Exception {
        contas.cadastrar(TipoConta.BENEFICIARIO, dados("variante@example.com", "+5582987654321"));
        String conversa = "conversa=558287654321%40c.us";
        var primeira = bot(cliente, api, "/consulta", conversa);
        exigir("nova".equals(primeira.body()) &&
                primeira.headers().firstValue("X-Conecta-Vinculo").orElseThrow().equals("SEM_CORRESPONDENCIA"),
                "variante só é usada com confirmação");
        exigir("nova".equals(bot(cliente, api, "/consulta",
                "conversa=558287654320%40c.us&varianteConfirmada=5582987654321%40c.us").body()),
                "variante de outro telefone é ignorada");
        exigir("cadastrada".equals(bot(cliente, api, "/consulta",
                conversa + "&varianteConfirmada=5582987654321%40c.us").body()),
                "vínculo pelo formato confirmado");
        exigir("variante@example.com".equals(contas.perfilWhatsApp("558287654321@c.us").orElseThrow().conta().email()),
                "beneficiário correto com variante");

        contas.cadastrar(TipoConta.BENEFICIARIO, dados("sem-nono@example.com", "+558287654322"));
        contas.cadastrar(TipoConta.BENEFICIARIO, dados("com-nono@example.com", "+5582987654322"));
        var ambigua = bot(cliente, api, "/consulta",
                "conversa=558287654322%40c.us&varianteConfirmada=5582987654322%40c.us");
        exigir("nova".equals(ambigua.body()) &&
                ambigua.headers().firstValue("X-Conecta-Vinculo").orElseThrow().equals("CORRESPONDENCIA_AMBIGUA"),
                "variante não é vinculada se os dois formatos corresponderem a contas distintas");
    }

    private static void verificarLink(ContaBO contas, RelogioTeste relogio, AtomicReference<String> enderecoSite,
                                      HttpClient cliente, String api, String web) throws Exception {
        String conversa = "conversa=5582999991001%40c.us";
        exigir(bot(cliente, api, "/acesso-site", conversa).statusCode() == 503, "sem endereço HTTPS");
        enderecoSite.set(HOST_PUBLICO);
        exigir(bot(cliente, api, "/acesso-site", "conversa=42%40lid").statusCode() == 403, "sem vínculo");
        String anterior = emitirLink(cliente, api, conversa);
        String codigo = emitirLink(cliente, api, conversa);
        String formulario = formulario(cliente, web + "/acesso-whatsapp");
        String resgatar = web + "/api/acesso-whatsapp";

        exigir(enviar(cliente, resgatar, formulario, HOST_PUBLICO, "codigo=" + anterior).statusCode() == 401,
                "novo link invalida o anterior");
        exigir(enviar(cliente, resgatar, formulario, "https://outro.example", "codigo=" + codigo).statusCode() == 401,
                "outra origem não pode resgatar o link");
        exigir(enviar(cliente, resgatar, formulario, HOST_PUBLICO, "codigo=" + codigo + "&token=invalido")
                .statusCode() == 403, "formulário inválido");
        exigir(cliente.send(HttpRequest.newBuilder(URI.create(web + "/acesso-whatsapp")).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode() == 200, "prévia do link");
        var pedido = requisicaoWeb(resgatar, formulario, HOST_PUBLICO, "codigo=" + codigo);
        var primeira = cliente.sendAsync(pedido, HttpResponse.BodyHandlers.ofString());
        var segunda = cliente.sendAsync(pedido, HttpResponse.BodyHandlers.ofString());
        var respostas = List.of(primeira.get(), segunda.get());
        exigir(respostas.stream().map(HttpResponse::statusCode).sorted().toList().equals(List.of(200, 401)),
                "somente uma tentativa concorrente cria sessão");
        var sucesso = respostas.stream().filter(resposta -> resposta.statusCode() == 200).findFirst().orElseThrow();
        long contaId = contas.perfilWhatsApp(SEM_EMAIL).orElseThrow().conta().id();
        exigir(sucesso.body().contains("\"id\":" + contaId), "mesma conta sem e-mail");
        String cookie = sucesso.headers().firstValue("Set-Cookie").orElseThrow();
        exigir(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict") && cookie.contains("Secure"),
                "cookie de sessão HTTPS");
        exigir(cliente.send(HttpRequest.newBuilder(URI.create(web + "/api/catalogo"))
                .header("Cookie", cookie.split(";", 2)[0]).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode() == 200, "catálogo com a sessão criada");

        String expirado = emitirLink(cliente, api, conversa);
        relogio.agora = relogio.agora.plusSeconds(300);
        exigir(enviar(cliente, resgatar, formulario, HOST_PUBLICO, "codigo=" + expirado).statusCode() == 401, "expiração");
    }

    private static String emitirLink(HttpClient cliente, String api, String conversa) throws Exception {
        var resposta = bot(cliente, api, "/acesso-site", conversa);
        exigir(resposta.statusCode() == 200, "emissão do link temporário");
        URI link = URI.create(resposta.body());
        exigir("/acesso-whatsapp".equals(link.getPath()) && "https".equals(link.getScheme())
                && link.getFragment().matches("[A-Za-z0-9_-]{43}"), "formato do link");
        return link.getFragment();
    }

    private static HttpResponse<String> bot(HttpClient cliente, String api, String caminho, String campos)
            throws IOException, InterruptedException {
        var requisicao = HttpRequest.newBuilder(URI.create(api + caminho)).header("Authorization", "Bearer token-teste")
                .POST(HttpRequest.BodyPublishers.ofString(campos)).build();
        return cliente.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private static String formulario(HttpClient cliente, String url) throws IOException, InterruptedException {
        var pagina = cliente.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
        exigir(pagina.statusCode() == 200, "página do formulário");
        return pagina.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }

    private static HttpResponse<String> enviar(HttpClient cliente, String url, String cookie, String origem, String campos)
            throws IOException, InterruptedException {
        return cliente.send(requisicaoWeb(url, cookie, origem, campos), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest requisicaoWeb(String url, String cookie, String origem, String campos) {
        var requisicao = HttpRequest.newBuilder(URI.create(url)).header("Cookie", cookie);
        if (origem != null) requisicao.header("Origin", origem);
        return requisicao.POST(HttpRequest.BodyPublishers.ofString(cookie.replace("formulario=", "token=") + "&" + campos))
                .build();
    }

    private static CadastroContaVO dados(String email, String telefone) {
        return new CadastroContaVO("Ana Souza", email, "senha-do-site", telefone,
                "Rua das Flores", "20", "", "Centro", "57000-000", "Maceió", "AL");
    }

    private static void exigir(boolean condicao, String caso) {
        if (!condicao) throw new AssertionError("Resultado inesperado: " + caso);
    }

    private static final class RelogioTeste extends Clock {
        private Instant agora = Instant.parse("2026-12-08T12:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(agora, zone); }
        @Override public Instant instant() { return agora; }
    }
}
