package view;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class FrontendWeb {
    private static final Path DIST = Path.of("frontend", "dist").toAbsolutePath().normalize();
    private static final Map<String, String> TIPOS = Map.of(
            "html", "text/html; charset=UTF-8", "js", "text/javascript; charset=UTF-8",
            "css", "text/css; charset=UTF-8", "jpg", "image/jpeg", "png", "image/png",
            "woff", "font/woff", "woff2", "font/woff2");

    static boolean compilado() {
        return Files.isRegularFile(DIST.resolve("index.html"));
    }

    static void servir(HttpExchange requisicao, String nome) throws IOException {
        if (!nome.matches("[A-Za-z0-9_.\\-/]+")) {
            requisicao.sendResponseHeaders(404, -1);
            return;
        }
        Path arquivo = DIST.resolve(nome).normalize();
        int ponto = nome.lastIndexOf('.');
        String tipo = ponto < 0 ? null : TIPOS.get(nome.substring(ponto + 1));
        if (tipo == null || !arquivo.startsWith(DIST) || !Files.isRegularFile(arquivo)) {
            requisicao.sendResponseHeaders(404, -1);
            return;
        }
        requisicao.getResponseHeaders().set("Content-Type", tipo);
        requisicao.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        requisicao.getResponseHeaders().set("Content-Security-Policy", "frame-ancestors 'none'; form-action 'self'");
        requisicao.getResponseHeaders().set("Cache-Control", "no-cache");
        requisicao.sendResponseHeaders(200, Files.size(arquivo));
        Files.copy(arquivo, requisicao.getResponseBody());
    }

    static void responder(HttpExchange requisicao, int codigo, Object dados) throws IOException {
        ServidorLocal.responder(requisicao, codigo, "application/json", json(dados));
    }

    private static String json(Object valor) {
        if (valor instanceof String texto) return texto(texto);
        if (valor instanceof Number) return valor.toString();
        if (valor instanceof Boolean) return valor.toString();
        if (valor instanceof List<?> lista) {
            return lista.stream().map(FrontendWeb::json).collect(Collectors.joining(",", "[", "]"));
        }
        if (valor instanceof Map<?, ?> mapa) {
            return mapa.entrySet().stream()
                    .map(campo -> texto((String) campo.getKey()) + ":" + json(campo.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
        }
        throw new IllegalArgumentException("Tipo de dado inválido.");
    }

    private static String texto(String valor) {
        StringBuilder json = new StringBuilder("\"");
        for (int indice = 0; indice < valor.length(); indice++) {
            char caractere = valor.charAt(indice);
            switch (caractere) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                default -> {
                    if (caractere < ' ') json.append("\\u%04x".formatted((int) caractere));
                    else json.append(caractere);
                }
            }
        }
        return json.append('"').toString();
    }
}
