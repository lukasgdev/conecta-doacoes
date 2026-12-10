package view;

import bo.AceiteBO;
import bo.AvisoWhatsAppBO;
import bo.ContaBO;
import bo.EstoqueDoadorBO;
import bo.SolicitacaoBO;
import dao.PainelDoacoesDAO;
import bo.ProtecaoSenhaPbkdf2;
import dao.AceiteDAO;
import dao.AvisoWhatsAppDAO;
import dao.AdaptadorSqlite;
import dao.BancoLocal;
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
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class ServidorLocal {
    public static void main(String[] argumentos) throws IOException {
        AdaptadorSqlite sqlite;
        try {
            sqlite = BancoLocal.abrir(Path.of("dados-locais"));
        } catch (IOException excecao) {
            throw new IOException("Confira se o sqlite3 está no PATH e se o banco local está acessível.", excecao);
        }
        Map<String, List<String>> localidades = carregarLocalidades();
        ContaBO cadastro = new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2(), localidades);
        PainelDoacoesDAO painel = new PainelDoacoesDAO(sqlite);
        SolicitacaoBO solicitacoes = new SolicitacaoBO(painel);
        AceiteDAO aceiteDAO = new AceiteDAO(sqlite);
        AceiteBO aceiteBO = new AceiteBO(aceiteDAO);
        AvisoWhatsAppBO avisos = new AvisoWhatsAppBO(new AvisoWhatsAppDAO(sqlite));
        ContaWeb contas = new ContaWeb(cadastro, new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)),
                painel, solicitacoes, aceiteBO, avisos, localidades);
        int porta = Integer.getInteger("conectadoacoes.porta", 8080);
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", porta), 0);
        servidor.setExecutor(Executors.newFixedThreadPool(16));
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
        List<String> opcoes = List.of(argumentos);
        boolean tunelTemporario = opcoes.contains("--tunel");
        boolean whatsapp = opcoes.contains("--whatsapp");
        if (tunelTemporario || whatsapp) {
            if (whatsapp) System.out.println("Aguardando o link HTTPS para iniciar o WhatsApp. O site local já está disponível.");
            var acessoPublico = iniciarTunel(portaSite, tunelTemporario);
            if (acessoPublico.isEmpty()) {
                if (whatsapp) {
                    avisarWhatsAppSemLink();
                    iniciarWhatsApp(cadastro, solicitacoes, avisos, () -> "");
                }
                return;
            }
            TunelSite tunel = acessoPublico.get();
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(tunel::close));
            } catch (IllegalStateException encerrando) {
                tunel.close();
                return;
            }
            if (whatsapp) {
                iniciarWhatsAppQuandoPronto(tunel, endereco -> iniciarWhatsApp(cadastro, solicitacoes, avisos, endereco));
            }
        }
    }

    private static Optional<TunelSite> iniciarTunel(int portaSite, boolean tunelTemporario) {
        String configurado = System.getenv("CONECTA_SITE_URL");
        if (configurado != null && !configurado.isBlank()) {
            try {
                URI url = URI.create(configurado.strip());
                String host = url.getHost();
                if ("https".equalsIgnoreCase(url.getScheme()) && host != null && !host.equalsIgnoreCase("localhost")
                        && !host.startsWith("127.") && !host.equals("[::1]") && url.getUserInfo() == null
                        && url.getQuery() == null && url.getFragment() == null
                        && url.getPort() != 0 && url.getPort() <= 65535
                        && (url.getPath().isEmpty() || "/".equals(url.getPath()))) {
                    return Optional.of(TunelSite.verificarConfigurado(url));
                }
            } catch (IllegalArgumentException erro) {
                // Uma URL malformada recebe o mesmo aviso abaixo.
            }
            System.err.println("CONECTA_SITE_URL inválida."
                    + (tunelTemporario ? " Tentando abrir o túnel temporário." : ""));
        }
        if (!tunelTemporario) return Optional.empty();
        try {
            return Optional.of(TunelSite.iniciar(portaSite));
        } catch (IOException erro) {
            System.err.println("Não foi possível iniciar o túnel. Confira se o cloudflared está no PATH. "
                    + "O site local continua disponível. " + erro.getMessage());
            return Optional.empty();
        }
    }

    static void iniciarWhatsAppQuandoPronto(TunelSite tunel, Consumer<Supplier<String>> iniciar) {
        tunel.pronto().thenAccept(pronto -> {
            if (!pronto || tunel.endereco().isEmpty()) avisarWhatsAppSemLink();
            iniciar.accept(tunel::endereco);
        });
    }

    private static void avisarWhatsAppSemLink() {
        System.err.println("O endereço HTTPS não ficou disponível. O WhatsApp vai iniciar sem os links para o site. "
                + "O site local continua disponível.");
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

    private static void iniciarWhatsApp(ContaBO cadastro, SolicitacaoBO solicitacoes, AvisoWhatsAppBO avisos,
                                       Supplier<String> enderecoSite) {
        HttpServer api;
        String token = UUID.randomUUID().toString();
        try {
            api = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException erro) {
            System.err.println("Não foi possível abrir a API local do WhatsApp. O site continua disponível.");
            return;
        }
        ContaWhatsApp rotas = new ContaWhatsApp(cadastro, solicitacoes, avisos, token, enderecoSite);
        api.createContext("/", rotas::atender);
        api.start();
        try {
            ProcessBuilder processo = new ProcessBuilder("node", "chatbot/iniciar.js").inheritIO();
            processo.environment().put("CONECTA_WHATSAPP_PORTA", Integer.toString(api.getAddress().getPort()));
            processo.environment().put("CONECTA_WHATSAPP_TOKEN", token);
            Process bot = processo.start();
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> encerrarBot(bot)));
            } catch (IllegalStateException encerrando) {
                encerrarBot(bot);
                api.stop(0);
                return;
            }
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

    private static void encerrarBot(Process bot) {
        List<ProcessHandle> dependencias = bot.descendants().toList();
        bot.destroy();
        dependencias.forEach(ProcessHandle::destroy);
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
