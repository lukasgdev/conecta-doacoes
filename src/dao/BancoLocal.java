package dao;

import bo.Telefone;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BancoLocal {
    private static final String TABELA_CONTAS = """
            CREATE TABLE IF NOT EXISTS %s (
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
            """;
    private static final String STATUS_SOLICITACAO = """
            status TEXT NOT NULL DEFAULT 'ABERTA'
                CHECK (status IN ('ABERTA', 'PARCIALMENTE_RESERVADA', 'ATENDIDA', 'ENTREGUE', 'CANCELADA'))
            """.stripTrailing();

    private BancoLocal() {}

    public static AdaptadorSqlite abrir(Path pasta) throws IOException {
        Files.createDirectories(pasta);
        AdaptadorSqlite sqlite = new AdaptadorSqlite(pasta.resolve("conecta-doacoes.sqlite"));
        migrarSeNecessario(sqlite, """
                SELECT 1 FROM pragma_table_info('contas') WHERE name = 'email' AND [notnull] = 1;
                """, """
                PRAGMA foreign_keys = OFF;
                BEGIN IMMEDIATE;
                %s
                INSERT INTO contas_com_email_opcional (
                    id, tipo, nome_completo, email, telefone, logradouro, numero, complemento, bairro, cep,
                    municipio, estado, hash_senha
                )
                SELECT id, tipo, nome_completo, NULLIF(email, ''), telefone, logradouro, numero, complemento,
                       bairro, cep, municipio, estado, hash_senha
                FROM contas;
                DROP TABLE contas;
                ALTER TABLE contas_com_email_opcional RENAME TO contas;
                CREATE TEMP TABLE verificar_referencias (violacoes INTEGER CHECK (violacoes = 0));
                INSERT INTO verificar_referencias SELECT COUNT(*) FROM pragma_foreign_key_check;
                COMMIT;
                PRAGMA foreign_keys = ON;
                """.formatted(TABELA_CONTAS.formatted("contas_com_email_opcional")));
        migrarSeNecessario(sqlite, """
                SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'solicitacoes'
                AND NOT EXISTS (SELECT 1 FROM pragma_table_info('solicitacoes') WHERE name = 'status');
                """, "ALTER TABLE solicitacoes ADD COLUMN " + STATUS_SOLICITACAO + ";");
        sqlite.executar("""
                BEGIN IMMEDIATE;
                %s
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
                    atualizado_em TEXT NOT NULL DEFAULT (strftime('%%Y-%%m-%%dT%%H:%%M:%%fZ', 'now')),
                    PRIMARY KEY (doador_id, material)
                );

                CREATE TABLE IF NOT EXISTS solicitacoes (
                    id INTEGER PRIMARY KEY,
                    beneficiario_id INTEGER NOT NULL REFERENCES contas(id),
                    criado_em TEXT NOT NULL DEFAULT (strftime('%%Y-%%m-%%dT%%H:%%M:%%fZ', 'now')),
                    %s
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

                CREATE TABLE IF NOT EXISTS aceites (
                    id INTEGER PRIMARY KEY,
                    solicitacao_id INTEGER NOT NULL REFERENCES solicitacoes(id),
                    doador_id INTEGER NOT NULL REFERENCES contas(id),
                    tipo TEXT NOT NULL CHECK (tipo IN ('TOTAL', 'PARCIAL')),
                    status TEXT NOT NULL DEFAULT 'RESERVADO' CHECK (status IN ('RESERVADO', 'ENTREGUE', 'CANCELADO')),
                    confirmacao_doador TEXT NOT NULL DEFAULT 'PENDENTE'
                        CHECK (confirmacao_doador IN ('PENDENTE', 'ENTREGUE', 'CANCELADO')),
                    confirmacao_beneficiario TEXT NOT NULL DEFAULT 'PENDENTE'
                        CHECK (confirmacao_beneficiario IN ('PENDENTE', 'ENTREGUE', 'CANCELADO')),
                    confirmou_sem_estoque INTEGER NOT NULL DEFAULT 0 CHECK (confirmou_sem_estoque IN (0, 1)),
                    criado_em TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                );

                CREATE TABLE IF NOT EXISTS itens_aceite (
                    aceite_id INTEGER NOT NULL REFERENCES aceites(id) ON DELETE CASCADE,
                    material TEXT NOT NULL,
                    quantidade INTEGER NOT NULL CHECK (quantidade BETWEEN 1 AND 2147483647),
                    PRIMARY KEY (aceite_id, material)
                );

                CREATE TABLE IF NOT EXISTS preferencias_avisos (
                    conta_id INTEGER PRIMARY KEY REFERENCES contas(id) ON DELETE CASCADE,
                    telefone TEXT NOT NULL,
                    destino TEXT NOT NULL,
                    ativo INTEGER NOT NULL CHECK (ativo IN (0, 1)),
                    revisao TEXT NOT NULL DEFAULT (lower(hex(randomblob(16))))
                );

                CREATE TABLE IF NOT EXISTS avisos_aceite (
                    aceite_id INTEGER PRIMARY KEY REFERENCES aceites(id) ON DELETE CASCADE,
                    conta_id INTEGER NOT NULL REFERENCES contas(id) ON DELETE CASCADE,
                    revisao TEXT NOT NULL,
                    pedido_completo INTEGER NOT NULL CHECK (pedido_completo IN (0, 1)),
                    estado TEXT NOT NULL DEFAULT 'PENDENTE'
                        CHECK (estado IN ('PENDENTE', 'EM_ENVIO', 'ENVIADO', 'CANCELADO', 'INCERTO')),
                    envio TEXT,
                    iniciado_em INTEGER
                );
                CREATE INDEX IF NOT EXISTS avisos_aceite_estado ON avisos_aceite (estado, aceite_id);

                CREATE TABLE IF NOT EXISTS avisos_decisao (
                    id INTEGER PRIMARY KEY,
                    aceite_id INTEGER NOT NULL REFERENCES aceites(id) ON DELETE CASCADE,
                    conta_id INTEGER NOT NULL REFERENCES contas(id) ON DELETE CASCADE,
                    revisao TEXT NOT NULL,
                    evento TEXT NOT NULL
                        CHECK (evento IN ('DOADOR_ENTREGOU', 'DOADOR_CANCELOU', 'ENTREGUE', 'CANCELADO')),
                    estado TEXT NOT NULL DEFAULT 'PENDENTE'
                        CHECK (estado IN ('PENDENTE', 'EM_ENVIO', 'ENVIADO', 'CANCELADO', 'INCERTO')),
                    envio TEXT,
                    iniciado_em INTEGER
                );
                CREATE INDEX IF NOT EXISTS avisos_decisao_estado ON avisos_decisao (estado, id);

                CREATE TABLE IF NOT EXISTS pedidos_codigo_avisos (
                    conta_id INTEGER NOT NULL REFERENCES contas(id) ON DELETE CASCADE,
                    telefone TEXT NOT NULL,
                    solicitado_em INTEGER NOT NULL
                );

                COMMIT;
                """.formatted(TABELA_CONTAS.formatted("contas"), STATUS_SOLICITACAO));
        // Guarda quanto de cada item saiu de fato do estoque, para devolver exatamente isso se o aceite for cancelado.
        // Aceites antigos sem a coluna: sem a confirmação "sem estoque", o débito foi a quantidade inteira.
        migrarSeNecessario(sqlite, """
                SELECT 1 WHERE NOT EXISTS (SELECT 1 FROM pragma_table_info('itens_aceite') WHERE name = 'debitado');
                """, """
                BEGIN IMMEDIATE;
                ALTER TABLE itens_aceite ADD COLUMN debitado INTEGER NOT NULL DEFAULT 0 CHECK (debitado >= 0);
                UPDATE itens_aceite SET debitado = quantidade
                WHERE aceite_id IN (SELECT id FROM aceites WHERE confirmou_sem_estoque = 0);
                COMMIT;
                """);
        normalizarTelefones(sqlite);
        sqlite.executar("""
                INSERT OR IGNORE INTO preferencias_avisos (conta_id, telefone, destino, ativo)
                SELECT c.id, c.telefone, w.conversa, 1 FROM contas_whatsapp w
                JOIN contas c ON c.id = w.conta_id WHERE w.receber_avisos = 1;

                CREATE TRIGGER IF NOT EXISTS invalidar_avisos_ao_trocar_telefone
                AFTER UPDATE OF telefone ON contas
                WHEN new.telefone <> old.telefone
                BEGIN
                    INSERT OR IGNORE INTO preferencias_avisos (conta_id, telefone, destino, ativo)
                    SELECT old.id, old.telefone, conversa, 0 FROM contas_whatsapp WHERE conta_id = old.id;
                    UPDATE preferencias_avisos SET ativo = 0, revisao = lower(hex(randomblob(16)))
                    WHERE conta_id = old.id;
                END;
                """);
        return sqlite;
    }

    private static void migrarSeNecessario(AdaptadorSqlite sqlite, String pendencia, String migracao)
            throws IOException {
        if (sqlite.executar(pendencia).isEmpty()) return;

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
