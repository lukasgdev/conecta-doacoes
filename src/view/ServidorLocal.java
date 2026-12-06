package view;

import bo.ContaBO;
import bo.EstoqueDoadorBO;
import bo.SolicitacaoBO;
import dao.PainelDoacoesDAO;
import bo.ProtecaoSenhaPbkdf2;
import dao.AdaptadorSqlite;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class ServidorLocal {
    public static void main(String[] argumentos) throws IOException {
        AdaptadorSqlite sqlite = new AdaptadorSqlite(prepararBanco());
        try {
            prepararEsquema(sqlite);
        } catch (IOException excecao) {
            throw new IOException("Confira se o sqlite3 está no PATH e se o banco local está acessível.", excecao);
        }
        Map<String, List<String>> localidades = carregarLocalidades();
        ContaBO cadastro = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(), localidades);
        PainelDoacoesDAO painel = new PainelDoacoesDAO(sqlite);
        SolicitacaoBO solicitacoes = new SolicitacaoBO(painel);
        ContaWeb contas = new ContaWeb(cadastro, new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)),
                painel, solicitacoes, localidades);
        int porta = Integer.getInteger("conectadoacoes.porta", 8080);
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", porta), 0);
        servidor.createContext("/", requisicao -> {
            if (enderecoLocal(requisicao)) {
                contas.atender(requisicao);
            } else {
                try (requisicao) {
                    requisicao.sendResponseHeaders(403, -1);
                }
            }
        });
        servidor.start();
        int portaSite = servidor.getAddress().getPort();
        System.out.println("Abra http://localhost:" + portaSite
                + " no navegador. Ctrl+C encerra o servidor.");
        Supplier<String> enderecoSite = List.of(argumentos).contains("--tunel") ? iniciarTunel(portaSite) : () -> "";
        if (List.of(argumentos).contains("--whatsapp")) {
            iniciarWhatsApp(cadastro, solicitacoes, enderecoSite);
        }
    }

    private static Supplier<String> iniciarTunel(int portaSite) {
        String configurado = System.getenv("CONECTA_SITE_URL");
        if (configurado != null && !configurado.isBlank()) {
            try {
                URI url = URI.create(configurado.strip());
                if ("https".equalsIgnoreCase(url.getScheme()) && url.getHost() != null && url.getUserInfo() == null
                        && url.getQuery() == null && url.getFragment() == null
                        && (url.getPath().isEmpty() || "/".equals(url.getPath()))) {
                    System.out.println("Site para computador e celular: " + url);
                    return url::toString;
                }
            } catch (IllegalArgumentException erro) {
                // Uma URL malformada recebe o mesmo aviso abaixo.
            }
            System.err.println("CONECTA_SITE_URL inválida. Tentando abrir o túnel temporário.");
        }
        try {
            TunelSite tunel = TunelSite.iniciar(portaSite);
            Runtime.getRuntime().addShutdownHook(new Thread(tunel::close));
            return tunel::endereco;
        } catch (IOException erro) {
            System.err.println("Não foi possível iniciar o túnel. Confira se o cloudflared está no PATH. "
                    + "O site local e o WhatsApp continuam disponíveis. " + erro.getMessage());
            return () -> "";
        }
    }

    static void prepararEsquema(AdaptadorSqlite sqlite) throws IOException {
        String emailObrigatorio = sqlite.executar("""
                SELECT [notnull] FROM pragma_table_info('contas') WHERE name = 'email';
                """);
        if ("1".equals(emailObrigatorio)) {
            sqlite.executar(Files.readString(Path.of("banco", "migrar-email-opcional.sql"), StandardCharsets.UTF_8));
        }
        sqlite.executar(Files.readString(Path.of("banco", "esquema.sql"), StandardCharsets.UTF_8));
    }

    private static Map<String, List<String>> carregarLocalidades() throws IOException {
        // Fonte: API de localidades do IBGE, municipios?view=nivelado.
        Map<String, List<String>> localidades = new TreeMap<>();
        for (String linha : Files.readAllLines(Path.of("src", "view", "municipios.txt"), StandardCharsets.UTF_8)) {
            String[] par = linha.split("[|]", 2);
            localidades.computeIfAbsent(par[0], uf -> new ArrayList<>()).add(par[1]);
        }
        localidades.replaceAll((uf, municipios) -> List.copyOf(municipios));
        return localidades;
    }

    private static void iniciarWhatsApp(ContaBO cadastro, SolicitacaoBO solicitacoes, Supplier<String> enderecoSite) {
        HttpServer api;
        String token = UUID.randomUUID().toString();
        try {
            api = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException erro) {
            System.err.println("Não foi possível abrir a API local do WhatsApp. O site continua disponível.");
            return;
        }
        ContaWhatsApp rotas = new ContaWhatsApp(cadastro, solicitacoes, token, enderecoSite);
        api.createContext("/", rotas::atender);
        api.start();
        try {
            ProcessBuilder processo = new ProcessBuilder("node", "chatbot/iniciar.js").inheritIO();
            processo.environment().put("CONECTA_WHATSAPP_PORTA", Integer.toString(api.getAddress().getPort()));
            processo.environment().put("CONECTA_WHATSAPP_TOKEN", token);
            Process bot = processo.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                List<ProcessHandle> dependencias = bot.descendants().toList();
                bot.destroy();
                dependencias.forEach(ProcessHandle::destroy);
            }));
            bot.onExit().thenRun(() -> {
                api.stop(0);
                System.out.println("WhatsApp encerrado. O site continua disponível enquanto o servidor estiver ativo.");
            });
        } catch (IOException erro) {
            api.stop(0);
            System.err.println("WhatsApp indisponível. Confira se o Node.js está no PATH. "
                    + "O site continua disponível. " + erro.getMessage());
        }
    }

    private static Path prepararBanco() throws IOException {
        Path pasta = Files.createDirectories(Path.of("dados-locais"));
        Path banco = pasta.resolve("conecta-doacoes.sqlite");
        if (Files.notExists(banco)) {
            Path copia = Files.createTempFile(pasta, "banco-inicial-", ".sqlite");
            try {
                Files.copy(Path.of("banco", "banco-inicial.sqlite"), copia,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(copia, banco);
            } catch (FileAlreadyExistsException excecao) {
                // Outra instância já colocou o banco inicial no lugar.
            } finally {
                Files.deleteIfExists(copia);
            }
        }
        return banco;
    }

    private static boolean enderecoLocal(HttpExchange requisicao) {
        String endereco = requisicao.getRequestHeaders().getFirst("Host");
        int porta = requisicao.getLocalAddress().getPort();
        return ("localhost:" + porta).equalsIgnoreCase(endereco)
                || ("127.0.0.1:" + porta).equals(endereco);
    }

    static Map<String, String> lerCampos(HttpExchange requisicao) throws IOException {
        byte[] dados = requisicao.getRequestBody().readNBytes(16385);
        if (dados.length > 16384) {
            throw new IllegalArgumentException("Formulário muito grande.");
        }

        Map<String, String> campos = new HashMap<>();
        String formulario = new String(dados, StandardCharsets.UTF_8);
        for (String campo : formulario.split("&")) {
            String[] par = campo.split("=", 2);
            if (par.length == 2) {
                campos.put(URLDecoder.decode(par[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(par[1], StandardCharsets.UTF_8));
            }
        }
        return campos;
    }

    static void redirecionar(HttpExchange requisicao, String destino) throws IOException {
        requisicao.getResponseHeaders().set("Location", destino);
        requisicao.getResponseHeaders().set("Cache-Control", "no-store");
        requisicao.sendResponseHeaders(303, -1);
    }

    static void responder(HttpExchange requisicao, int codigo, String tipo, String conteudo) throws IOException {
        byte[] resposta = conteudo.getBytes(StandardCharsets.UTF_8);
        requisicao.getResponseHeaders().set("Content-Type", tipo + "; charset=UTF-8");
        requisicao.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        requisicao.getResponseHeaders().set("Content-Security-Policy", "frame-ancestors 'none'; form-action 'self'");
        requisicao.getResponseHeaders().set("Cache-Control", "no-store");
        requisicao.sendResponseHeaders(codigo, resposta.length);
        requisicao.getResponseBody().write(resposta);
    }

    static String opcoesMateriais() {
        return EstoqueDoadorBO.MATERIAIS.stream().map(ServidorLocal::escaparHtml)
                .map(material -> "<option>" + material + "</option>").collect(Collectors.joining());
    }

    static String escaparHtml(String valor) {
        return valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
