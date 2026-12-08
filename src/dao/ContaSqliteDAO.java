package dao;

import bo.Conta;
import bo.TipoConta;
import vo.PerfilWhatsAppVO;
import vo.ResultadoVinculoWhatsApp;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

public final class ContaSqliteDAO implements ContaDAO {
    private static final String CAMPOS_CONTA = """
            c.id, hex(c.nome_completo), hex(c.email), hex(c.telefone), hex(c.logradouro),
            hex(c.numero), hex(c.complemento), hex(c.bairro), hex(c.cep), hex(c.municipio),
            hex(c.estado), hex(c.hash_senha)
            """;
    private final AdaptadorSqlite sqlite;

    public ContaSqliteDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    @Override
    public boolean inserir(Conta conta) throws IOException {
        return "1".equals(sqlite.executar(insercao(conta, "") + "SELECT changes();"));
    }

    @Override
    public boolean inserirPeloWhatsApp(Conta conta, String conversa, boolean receberAvisos) throws IOException {
        String identificador = AdaptadorSqlite.literalTexto(conversa);
        String sql = "BEGIN IMMEDIATE;\n"
                + insercao(conta, "AND NOT EXISTS (SELECT 1 FROM contas_whatsapp WHERE conversa = " + identificador + ")")
                + """
                INSERT INTO contas_whatsapp (conversa, conta_id, receber_avisos)
                SELECT %s, last_insert_rowid(), %d WHERE changes() = 1;
                COMMIT;
                SELECT EXISTS (SELECT 1 FROM contas_whatsapp WHERE conversa = %s);
                """.formatted(identificador, receberAvisos ? 1 : 0, identificador);
        return "1".equals(sqlite.executar(sql));
    }

    @Override
    public boolean conversaCadastrada(String conversa) throws IOException {
        return "1".equals(sqlite.executar("SELECT EXISTS (SELECT 1 FROM contas_whatsapp WHERE conversa = "
                + AdaptadorSqlite.literalTexto(conversa) + ");"));
    }

    @Override
    public Optional<PerfilWhatsAppVO> buscarPelaConversa(String conversa) throws IOException {
        String linha = sqlite.executar("""
                SELECT %s, w.receber_avisos
                FROM contas c JOIN contas_whatsapp w ON w.conta_id = c.id
                WHERE c.tipo = 'BENEFICIARIO' AND w.conversa = %s;
                """.formatted(CAMPOS_CONTA, AdaptadorSqlite.literalTexto(conversa)));
        if (linha.isEmpty()) return Optional.empty();
        String[] campos = linha.split("\\|", -1);
        return Optional.of(new PerfilWhatsAppVO(lerConta(TipoConta.BENEFICIARIO, campos), "1".equals(campos[12])));
    }

    @Override
    public boolean vincularBeneficiario(long contaId, String conversa) throws IOException {
        return "1".equals(sqlite.executar("""
                INSERT INTO contas_whatsapp (conversa, conta_id, receber_avisos)
                SELECT %s, id, 0 FROM contas WHERE id = %d AND tipo = 'BENEFICIARIO'
                ON CONFLICT DO NOTHING;
                SELECT changes();
                """.formatted(AdaptadorSqlite.literalTexto(conversa), contaId)));
    }

    @Override
    public ResultadoVinculoWhatsApp vincularBeneficiarioPorTelefone(String conversa, String telefone, String variante)
            throws IOException {
        String identificador = AdaptadorSqlite.literalTexto(conversa);
        String filtro = "tipo = 'BENEFICIARIO' AND telefone IN ("
                + AdaptadorSqlite.literalTexto(telefone) + ", " + AdaptadorSqlite.literalTexto(variante) + ")";
        String resultado = sqlite.executar("""
                BEGIN IMMEDIATE;
                INSERT INTO contas_whatsapp (conversa, conta_id, receber_avisos)
                SELECT %s, MIN(id), 0 FROM contas
                WHERE %s
                HAVING COUNT(*) = 1
                ON CONFLICT DO NOTHING;
                SELECT CASE
                    WHEN EXISTS (SELECT 1 FROM contas_whatsapp WHERE conversa = %s) THEN 'CADASTRADA'
                    WHEN COUNT(*) > 1 THEN 'CORRESPONDENCIA_AMBIGUA'
                    WHEN COUNT(*) = 1 THEN 'CONTA_JA_VINCULADA'
                    ELSE 'SEM_CORRESPONDENCIA'
                END FROM contas WHERE %s;
                COMMIT;
                """.formatted(identificador, filtro, identificador, filtro));
        return ResultadoVinculoWhatsApp.valueOf(resultado);
    }

    @Override
    public boolean atualizarPerfilWhatsApp(String conversa, Conta conta, boolean receberAvisos) throws IOException {
        String sql = """
                BEGIN IMMEDIATE;
                UPDATE contas SET nome_completo = %s, email = %s, logradouro = %s, numero = %s,
                       complemento = %s, bairro = %s, cep = %s, municipio = %s, estado = %s
                WHERE id = %d AND id = (SELECT conta_id FROM contas_whatsapp WHERE conversa = %s)
                  AND (email IS %s OR NOT EXISTS (SELECT 1 FROM contas WHERE email = %s));
                UPDATE contas_whatsapp SET receber_avisos = %d WHERE conversa = %s AND changes() = 1;
                SELECT changes();
                COMMIT;
                """.formatted(AdaptadorSqlite.literalTexto(conta.nomeCompleto()),
                emailSql(conta.email()), AdaptadorSqlite.literalTexto(conta.logradouro()),
                AdaptadorSqlite.literalTexto(conta.numero()), AdaptadorSqlite.literalTexto(conta.complemento()),
                AdaptadorSqlite.literalTexto(conta.bairro()), AdaptadorSqlite.literalTexto(conta.cep()),
                AdaptadorSqlite.literalTexto(conta.municipio()), AdaptadorSqlite.literalTexto(conta.estado()),
                conta.id(), AdaptadorSqlite.literalTexto(conversa), emailSql(conta.email()),
                emailSql(conta.email()), receberAvisos ? 1 : 0,
                AdaptadorSqlite.literalTexto(conversa));
        return "1".equals(sqlite.executar(sql));
    }

    private String insercao(Conta conta, String condicaoAdicional) {
        return """
                INSERT INTO contas (
                    tipo, nome_completo, email, telefone, logradouro, numero, complemento,
                    bairro, cep, municipio, estado, hash_senha
                )
                SELECT %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s
                WHERE NOT EXISTS (SELECT 1 FROM contas WHERE email = %s) %s;
                """.formatted(
                AdaptadorSqlite.literalTexto(conta.tipo().name()),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.nomeCompleto())),
                emailSql(conta.email()),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.telefone())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.logradouro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.numero())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.complemento())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.bairro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.cep())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.municipio())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.estado())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.hashSenha())),
                emailSql(conta.email()), condicaoAdicional);
    }

    @Override
    public boolean existeEmail(String email) throws IOException {
        return "1".equals(sqlite.executar("SELECT EXISTS (SELECT 1 FROM contas WHERE email = "
                + emailSql(email) + ");"));
    }

    @Override
    public Optional<Conta> buscarPorEmail(TipoConta tipo, String email) throws IOException {
        String sql = """
                SELECT %s FROM contas c WHERE c.tipo = %s AND c.email = %s;
                """.formatted(CAMPOS_CONTA, AdaptadorSqlite.literalTexto(tipo.name()),
                        AdaptadorSqlite.literalTexto(nuloParaVazio(email)));
        String linha = sqlite.executar(sql);
        if (linha.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(lerConta(tipo, linha.split("\\|", -1)));
    }

    private Conta lerConta(TipoConta tipo, String[] campos) {
        return new Conta(
                Long.parseLong(campos[0]),
                tipo,
                AdaptadorSqlite.decodificarTexto(campos[1]),
                AdaptadorSqlite.decodificarTexto(campos[2]),
                AdaptadorSqlite.decodificarTexto(campos[3]),
                AdaptadorSqlite.decodificarTexto(campos[4]),
                AdaptadorSqlite.decodificarTexto(campos[5]),
                AdaptadorSqlite.decodificarTexto(campos[6]),
                AdaptadorSqlite.decodificarTexto(campos[7]),
                AdaptadorSqlite.decodificarTexto(campos[8]),
                AdaptadorSqlite.decodificarTexto(campos[9]),
                AdaptadorSqlite.decodificarTexto(campos[10]),
                AdaptadorSqlite.decodificarTexto(campos[11]));
    }

    private static String nuloParaVazio(String valor) {
        return Objects.toString(valor, "");
    }

    private static String emailSql(String email) {
        return email == null || email.isEmpty() ? "NULL" : AdaptadorSqlite.literalTexto(email);
    }
}
