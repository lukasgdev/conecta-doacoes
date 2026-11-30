package dao;

import bo.Beneficiario;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

public final class BeneficiarioSqliteDAO implements BeneficiarioDAO {
    private final AdaptadorSqlite sqlite;

    public BeneficiarioSqliteDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    @Override
    public boolean inserir(Beneficiario beneficiario) throws IOException {
        String sql = """
                INSERT INTO beneficiarios (
                    nome_completo, email, telefone, logradouro, numero, complemento,
                    bairro, cep, municipio, estado, hash_senha
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT(email) DO NOTHING;
                SELECT changes();
                """.formatted(
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.nomeCompleto())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.email())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.telefone())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.logradouro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.numero())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.complemento())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.bairro())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.cep())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.municipio())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.estado())),
                AdaptadorSqlite.literalTexto(nuloParaVazio(beneficiario.hashSenha())));
        return "1".equals(sqlite.executar(sql));
    }

    @Override
    public Optional<Beneficiario> buscarPorEmail(String email) throws IOException {
        String sql = """
                SELECT
                    hex(nome_completo), hex(email), hex(telefone),
                    hex(logradouro), hex(numero), hex(complemento), hex(bairro),
                    hex(cep), hex(municipio), hex(estado), hex(hash_senha)
                FROM beneficiarios WHERE email = %s;
                """.formatted(AdaptadorSqlite.literalTexto(nuloParaVazio(email)));
        String linha = sqlite.executar(sql);
        if (linha.isEmpty()) {
            return Optional.empty();
        }
        String[] campos = linha.split("\\|", -1);
        return Optional.of(new Beneficiario(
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