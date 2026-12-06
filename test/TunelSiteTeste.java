package view;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class TunelSiteTeste {
    public static void main(String[] argumentos) throws Exception {
        if (argumentos.length > 0) {
            if ("falha".equals(argumentos[0])) System.exit(1);
            if (!"sem-endereco".equals(argumentos[0])) {
                System.out.println("https://ignorar.trycloudflare.com.example");
                System.out.println("| https://" + argumentos[0] + ".trycloudflare.com |");
            }
            System.in.read();
            return;
        }
        verificarEndereco("primeira-url");
        verificarEndereco("nova-url");
        Process semEndereco = iniciarSimulador("sem-endereco");
        try (TunelSite tunel = new TunelSite(semEndereco, url -> false, Duration.ofMillis(250))) {
            exigir(semEndereco.waitFor(5, TimeUnit.SECONDS));
            exigir(tunel.endereco().isEmpty());
        }
        Process falha = iniciarSimulador("falha");
        try (TunelSite tunel = new TunelSite(falha, url -> true, Duration.ofSeconds(3))) {
            exigir(falha.waitFor(5, TimeUnit.SECONDS));
            exigir(tunel.endereco().isEmpty());
        }
        System.out.println("TunelSiteTeste passou.");
    }

    private static void verificarEndereco(String nome) throws Exception {
        AtomicInteger sondagens = new AtomicInteger();
        Process simulador = iniciarSimulador(nome);
        String esperado = "https://" + nome + ".trycloudflare.com";
        try (TunelSite tunel = new TunelSite(simulador,
                url -> esperado.equals(url) && sondagens.incrementAndGet() >= 2, Duration.ofSeconds(5))) {
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (tunel.endereco().isEmpty() && simulador.isAlive() && System.nanoTime() < limite) {
                Thread.sleep(20);
            }
            exigir(esperado.equals(tunel.endereco()));
            exigir(sondagens.get() >= 2);
        }
        exigir(!simulador.isAlive());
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
