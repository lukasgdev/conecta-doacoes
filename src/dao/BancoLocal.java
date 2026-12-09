package dao;

import bo.Telefone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BancoLocal {
    private BancoLocal() {}

    public static AdaptadorSqlite abrir(Path pasta) throws IOException {
        Files.createDirectories(pasta);
        AdaptadorSqlite sqlite = new AdaptadorSqlite(pasta.resolve("conecta-doacoes.sqlite"));
        migrarSeNecessario(sqlite, """
                SELECT 1 FROM pragma_table_info('contas') WHERE name = 'email' AND [notnull] = 1;
                """, "migrar-email-opcional.sql");
        migrarSeNecessario(sqlite, """
                SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'solicitacoes'
                AND NOT EXISTS (SELECT 1 FROM pragma_table_info('solicitacoes') WHERE name = 'status');
                """, "migrar-aceites-e-status.sql");
        sqlite.executar(Files.readString(Path.of("banco", "esquema.sql")));
        normalizarTelefones(sqlite);
        return sqlite;
    }

    private static void migrarSeNecessario(AdaptadorSqlite sqlite, String pendencia, String arquivo)
            throws IOException {
        if (sqlite.executar(pendencia).isEmpty()) return;

        String migracao = Files.readString(Path.of("banco", arquivo));
        try {
            sqlite.executar(migracao);
        } catch (IOException erro) {
            // Outra instância pode ter concluído a migração antes de obtermos o bloqueio.
            if (!sqlite.executar(pendencia).isEmpty()) throw erro;
        }
    }

    private static void normalizarTelefones(AdaptadorSqlite sqlite) throws IOException {
        String linhas = sqlite.executar("""
                SELECT id, hex(telefone) FROM contas
                WHERE substr(telefone, 1, 1) <> '+' OR substr(telefone, 2) GLOB '*[^0-9]*';
                """);
        StringBuilder atualizacoes = new StringBuilder();
        for (String linha : linhas.split("\\R")) {
            if (linha.isEmpty()) continue;
            String[] campos = linha.split("\\|", -1);
            String original = AdaptadorSqlite.decodificarTexto(campos[1]);
            String telefone = Telefone.normalizar(original);
            if (telefone.isEmpty() || telefone.equals(original)) continue;
            atualizacoes.append("UPDATE contas SET telefone = ")
                    .append(AdaptadorSqlite.literalTexto(telefone)).append(" WHERE id = ")
                    .append(Long.parseLong(campos[0])).append(" AND telefone = ")
                    .append(AdaptadorSqlite.literalTexto(original)).append(";\n");
        }
        if (!atualizacoes.isEmpty()) sqlite.executar("BEGIN IMMEDIATE;\n" + atualizacoes + "COMMIT;");
    }
}
