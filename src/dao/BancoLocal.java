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
        sqlite.executar("""
                BEGIN IMMEDIATE;

                CREATE TABLE IF NOT EXISTS contas (
                    id INTEGER PRIMARY KEY,
                    tipo TEXT NOT NULL CHECK (tipo IN ('DOADOR', 'BENEFICIARIO')),
                    nome_completo TEXT NOT NULL,
                    email TEXT,
                    telefone TEXT NOT NULL,
                    logradouro TEXT NOT NULL,
                    numero TEXT NOT NULL,
                    complemento TEXT NOT NULL DEFAULT '',
                    bairro TEXT NOT NULL,
                    cep TEXT NOT NULL,
                    municipio TEXT NOT NULL,
                    estado TEXT NOT NULL,
                    hash_senha TEXT NOT NULL,
                    UNIQUE (tipo, email)
                );

                CREATE TABLE IF NOT EXISTS contas_whatsapp (
                    conversa TEXT PRIMARY KEY NOT NULL,
                    conta_id INTEGER NOT NULL UNIQUE REFERENCES contas(id) ON DELETE CASCADE,
                    receber_avisos INTEGER NOT NULL CHECK (receber_avisos IN (0, 1))
                );

                CREATE INDEX IF NOT EXISTS contas_tipo_telefone ON contas (tipo, telefone);

                CREATE TABLE IF NOT EXISTS estoque_doador (
                    doador_id INTEGER NOT NULL REFERENCES contas(id) ON DELETE CASCADE,
                    material TEXT NOT NULL,
                    quantidade INTEGER NOT NULL CHECK (quantidade BETWEEN 1 AND 2147483647),
                    PRIMARY KEY (doador_id, material)
                );

                CREATE TABLE IF NOT EXISTS solicitacoes (
                    id INTEGER PRIMARY KEY,
                    beneficiario_id INTEGER NOT NULL REFERENCES contas(id)
                );

                CREATE TABLE IF NOT EXISTS itens_solicitacao (
                    solicitacao_id INTEGER NOT NULL REFERENCES solicitacoes(id),
                    material TEXT NOT NULL,
                    quantidade INTEGER NOT NULL CHECK (quantidade BETWEEN 1 AND 2147483647)
                );

                CREATE TABLE IF NOT EXISTS solicitacoes_whatsapp (
                    beneficiario_id INTEGER NOT NULL REFERENCES contas(id),
                    confirmacao TEXT NOT NULL,
                    solicitacao_id INTEGER NOT NULL UNIQUE REFERENCES solicitacoes(id),
                    PRIMARY KEY (beneficiario_id, confirmacao)
                );

                COMMIT;
                """);
        normalizarTelefones(sqlite);
        return sqlite;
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
