package view;

import bo.ContaBO;
import bo.EstoqueDoadorBO;
import dao.PainelDoacoesDAO;
import bo.ProtecaoSenhaPbkdf2;
import dao.AdaptadorSqlite;
import dao.ContaSqliteDAO;
import dao.EstoqueDoadorDAO;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

public final class ServidorLocal {
    public static void main(String[] argumentos) throws IOException {
        AdaptadorSqlite sqlite = new AdaptadorSqlite(prepararBanco());
        try {
            sqlite.executar(Files.readString(Path.of("banco", "esquema.sql"), StandardCharsets.UTF_8));
        } catch (IOException excecao) {
            throw new IOException("Confira se o sqlite3 está no PATH e se o banco local está acessível.", excecao);
        }
        ContaWeb contas = new ContaWeb(
                new ContaBO(new ContaSqliteDAO(sqlite), new ProtecaoSenhaPbkdf2()),
                new EstoqueDoadorBO(new EstoqueDoadorDAO(sqlite)), new PainelDoacoesDAO(sqlite));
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
        System.out.println("Abra http://localhost:" + servidor.getAddress().getPort()
                + " no navegador. Ctrl+C encerra o servidor.");
        if (List.of(argumentos).contains("--whatsapp")) {
            iniciarWhatsApp();
        }
    }

    private static void iniciarWhatsApp() {
        try {
            Process bot = new ProcessBuilder("node", "chatbot/iniciar.js")
                    .inheritIO().start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                List<ProcessHandle> dependencias = bot.descendants().toList();
                bot.destroy();
                dependencias.forEach(ProcessHandle::destroy);
            }));
            bot.onExit().thenRun(() -> System.out.println(
                    "WhatsApp encerrado. O site continua disponível enquanto o servidor estiver ativo."));
        } catch (IOException erro) {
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
