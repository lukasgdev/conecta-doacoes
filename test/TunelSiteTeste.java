package view;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public final class TunelSiteTeste {
    public static void main(String[] argumentos) throws Exception {
        if (argumentos.length > 0) {
            if ("falha".equals(argumentos[0])) System.exit(1);
            if ("quic".equals(argumentos[0])) {
                System.out.println("2026-12-08T12:00:00Z ERR Failed to dial a quic connection: handshake timeout");
            }
            if (!"sem-endereco".equals(argumentos[0])) {
                System.out.println("https://ignorar.trycloudflare.com.example");
                System.out.println("| https://" + argumentos[0] + ".trycloudflare.com |");
            }
            System.in.read();
            return;
        }
        verificarEndereco("primeira-url");
        verificarEndereco("nova-url");
        verificarSondagemHttp();
        verificarAlternativaHttp2();
        verificarFalhaTls();
        verificarOrdemDeInicializacao();
        verificarEnderecoConfigurado();
        Process semEndereco = iniciarSimulador("sem-endereco");
        try (TunelSite tunel = new TunelSite(semEndereco, null, url -> indisponivel(), Duration.ofMillis(250))) {
            AtomicInteger inicioBot = new AtomicInteger();
            CompletableFuture<Supplier<String>> enderecoDoBot = new CompletableFuture<>();
            ServidorLocal.iniciarWhatsAppQuandoPronto(tunel, url -> {
                inicioBot.incrementAndGet();
                enderecoDoBot.complete(url);
            });
            exigir(semEndereco.waitFor(5, TimeUnit.SECONDS));
            exigir(!tunel.pronto().toCompletableFuture().get(5, TimeUnit.SECONDS));
            exigir(tunel.endereco().isEmpty());
            exigir(enderecoDoBot.get(5, TimeUnit.SECONDS).get().isEmpty());
            exigir(inicioBot.get() == 1);
        }
        Process falha = iniciarSimulador("falha");
        try (TunelSite tunel = new TunelSite(falha, null, url -> disponivel(), Duration.ofSeconds(3))) {
            exigir(falha.waitFor(5, TimeUnit.SECONDS));
            exigir(tunel.endereco().isEmpty());
        }
        System.out.println("TunelSiteTeste passou.");
    }

    private static void verificarEndereco(String nome) throws Exception {
        AtomicInteger sondagens = new AtomicInteger();
        Process simulador = iniciarSimulador(nome);
        String esperado = "https://" + nome + ".trycloudflare.com";
        try (TunelSite tunel = new TunelSite(simulador, null,
                url -> esperado.equals(url) && sondagens.incrementAndGet() >= 2 ? disponivel() : indisponivel(),
                Duration.ofSeconds(5))) {
            aguardarEndereco(tunel);
            exigir(esperado.equals(tunel.endereco()));
            exigir(sondagens.get() >= 2);
        }
        exigir(!simulador.isAlive());
    }

    private static void verificarAlternativaHttp2() throws Exception {
        Process primeira = iniciarSimulador("quic");
        Process[] alternativa = new Process[1];
        String esperado = "https://http2.trycloudflare.com";
        try (TunelSite tunel = new TunelSite(primeira, () -> {
            exigir(!primeira.isAlive());
            exigir(alternativa[0] == null);
            alternativa[0] = iniciarSimulador("http2");
            return alternativa[0];
        }, url -> esperado.equals(url) ? disponivel() : indisponivel(), Duration.ofSeconds(2))) {
            exigir(tunel.endereco().isEmpty());
            aguardarEndereco(tunel);
            exigir(esperado.equals(tunel.endereco()));
        }
        exigir(alternativa[0] != null && !alternativa[0].isAlive());
    }

    private static void verificarFalhaTls() throws Exception {
        Process processo = iniciarSimulador("quic");
        AtomicInteger alternativas = new AtomicInteger();
        try (TunelSite tunel = new TunelSite(processo, () -> {
            alternativas.incrementAndGet();
            return iniciarSimulador("http2");
        }, url -> new TunelSite.Sondagem("falha de TLS ou certificado", true), Duration.ofSeconds(3))) {
            exigir(processo.waitFor(5, TimeUnit.SECONDS));
            exigir(tunel.endereco().isEmpty());
        }
        exigir(alternativas.get() == 0);
    }

    private static void verificarSondagemHttp() throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger codigo = new AtomicInteger(502);
        servidor.createContext("/conta.css", requisicao -> {
            try (requisicao) {
                requisicao.getResponseHeaders().set("Content-Type", "text/css");
                requisicao.sendResponseHeaders(codigo.get(), -1);
            }
        });
        servidor.start();
        try {
            String url = "http://127.0.0.1:" + servidor.getAddress().getPort();
            HttpClient cliente = HttpClient.newHttpClient();
            exigir(TunelSite.sondarSite(cliente, url).falha().contains("HTTP 502"));
            codigo.set(200);
            exigir(TunelSite.sondarSite(cliente, url + "/").falha() == null);
        } finally {
            servidor.stop(0);
        }
    }

    private static void verificarOrdemDeInicializacao() throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", requisicao -> {
            try (requisicao) {
                requisicao.sendResponseHeaders(200, -1);
            }
        });
        servidor.start();
        Process simulador = iniciarSimulador("atraso-dns");
        AtomicBoolean dnsPronto = new AtomicBoolean();
        CompletableFuture<Void> primeiraSondagem = new CompletableFuture<>();
        AtomicInteger inicioBot = new AtomicInteger();
        CompletableFuture<Supplier<String>> enderecoDoBot = new CompletableFuture<>();
        String esperado = "https://atraso-dns.trycloudflare.com";
        try (TunelSite tunel = new TunelSite(simulador, null, url -> {
            exigir(esperado.equals(url));
            boolean resolvido = dnsPronto.get();
            primeiraSondagem.complete(null);
            return resolvido ? disponivel() : new TunelSite.Sondagem("o DNS ainda não resolveu o endereço público", false);
        }, Duration.ofSeconds(8))) {
            ServidorLocal.iniciarWhatsAppQuandoPronto(tunel, url -> {
                inicioBot.incrementAndGet();
                enderecoDoBot.complete(url);
            });
            primeiraSondagem.get(5, TimeUnit.SECONDS);
            String local = "http://127.0.0.1:" + servidor.getAddress().getPort();
            var resposta = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(local)).build(),
                    HttpResponse.BodyHandlers.discarding());
            exigir(resposta.statusCode() == 200);
            exigir(inicioBot.get() == 0 && tunel.endereco().isEmpty());

            dnsPronto.set(true);
            Supplier<String> endereco = enderecoDoBot.get(5, TimeUnit.SECONDS);
            exigir(esperado.equals(endereco.get()));
            exigir(inicioBot.get() == 1);

            simulador.getOutputStream().close();
            exigir(simulador.waitFor(5, TimeUnit.SECONDS));
            exigir(endereco.get().isEmpty() && inicioBot.get() == 1);
        } finally {
            servidor.stop(0);
        }
    }

    private static void verificarEnderecoConfigurado() throws Exception {
        String esperado = "https://site.example";
        AtomicBoolean acessivel = new AtomicBoolean();
        CompletableFuture<Void> primeiraSondagem = new CompletableFuture<>();
        CompletableFuture<String> enderecoDoBot = new CompletableFuture<>();
        try (TunelSite tunel = new TunelSite(esperado, url -> {
            exigir(esperado.equals(url));
            boolean pronto = acessivel.get();
            primeiraSondagem.complete(null);
            return pronto ? disponivel() : indisponivel();
        }, Duration.ofSeconds(8))) {
            ServidorLocal.iniciarWhatsAppQuandoPronto(tunel, url -> enderecoDoBot.complete(url.get()));
            primeiraSondagem.get(5, TimeUnit.SECONDS);
            exigir(!enderecoDoBot.isDone());
            acessivel.set(true);
            exigir(esperado.equals(enderecoDoBot.get(5, TimeUnit.SECONDS)));
        }
    }

    private static void aguardarEndereco(TunelSite tunel) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (tunel.endereco().isEmpty() && System.nanoTime() < limite) {
            Thread.sleep(20);
        }
    }

    private static TunelSite.Sondagem disponivel() {
        return new TunelSite.Sondagem(null, false);
    }

    private static TunelSite.Sondagem indisponivel() {
        return new TunelSite.Sondagem("o endereço público retornou HTTP 502", false);
    }

    private static Process iniciarSimulador(String nome) throws java.io.IOException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                TunelSiteTeste.class.getName(), nome).redirectErrorStream(true).start();
    }

    private static void exigir(boolean condicao) {
        if (!condicao) throw new AssertionError("Resultado inesperado no ciclo de vida do túnel");
    }
}
