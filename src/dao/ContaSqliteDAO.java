package dao;

import bo.Conta;
import bo.TipoConta;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

public final class ContaSqliteDAO implements ContaDAO {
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
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.email())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.telefone())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.logradouro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.numero())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.complemento())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.bairro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.cep())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.municipio())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.estado())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(conta.hashSenha())),
                AdaptadorSqlite.literalTexto(conta.email()), condicaoAdicional);
    }

    @Override
    public Optional<Conta> buscarPorEmail(TipoConta tipo, String email) throws IOException {
        String sql = """
                SELECT
                    hex(nome_completo), hex(email), hex(telefone),
                    hex(logradouro), hex(numero), hex(complemento), hex(bairro),
                    hex(cep), hex(municipio), hex(estado), hex(hash_senha)
                FROM contas WHERE tipo = %s AND email = %s;
                """.formatted(AdaptadorSqlite.literalTexto(tipo.name()),
                        AdaptadorSqlite.literalTexto(nuloParaVazio(email)));
        String linha = sqlite.executar(sql);
        if (linha.isEmpty()) {
            return Optional.empty();
        }
        String[] campos = linha.split("\\|", -1);
        return Optional.of(new Conta(
                tipo,
                AdaptadorSqlite.decodificarTexto(campos[0]),
                AdaptadorSqlite.decodificarTexto(campos[1]),
                AdaptadorSqlite.decodificarTexto(campos[2]),
                AdaptadorSqlite.decodificarTexto(campos[3]),
                AdaptadorSqlite.decodificarTexto(campos[4]),
                AdaptadorSqlite.decodificarTexto(campos[5]),
                AdaptadorSqlite.decodificarTexto(campos[6]),
                AdaptadorSqlite.decodificarTexto(campos[7]),
                AdaptadorSqlite.decodificarTexto(campos[8]),
                AdaptadorSqlite.decodificarTexto(campos[9]),
                AdaptadorSqlite.decodificarTexto(campos[10])));
    }

    private static String nuloParaVazio(String valor) {
        return Objects.toString(valor, "");
    }
}
