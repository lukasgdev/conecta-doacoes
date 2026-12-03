package dao;

import bo.ItemSolicitacao;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public final class PainelDoacoesDAO {
    public record Linha(String nome, String material, int quantidade, String pedido) {}

    private final AdaptadorSqlite sqlite;

    public PainelDoacoesDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    public void publicar(String email, List<ItemSolicitacao> itens) throws IOException {
        String valores = itens.stream().map(item -> "(" + AdaptadorSqlite.literalTexto(item.material())
                + ", " + item.quantidade() + ")").collect(Collectors.joining(", "));
        sqlite.executar("""
                BEGIN IMMEDIATE;
                INSERT INTO solicitacoes (beneficiario_id)
                VALUES ((SELECT id FROM contas WHERE tipo = 'BENEFICIARIO' AND email = %s));
                WITH itens(material, quantidade) AS (VALUES %s)
                INSERT INTO itens_solicitacao (solicitacao_id, material, quantidade)
                SELECT (SELECT MAX(id) FROM solicitacoes), material, quantidade FROM itens;
                COMMIT;
                """.formatted(AdaptadorSqlite.literalTexto(email), valores));
    }

    public List<Linha> disponiveis() throws IOException {
        return consultar("""
                SELECT hex(c.nome_completo), hex(e.material), e.quantidade, ''
                FROM estoque_doador e JOIN contas c ON c.id = e.doador_id
                WHERE e.quantidade > 0 ORDER BY e.material, c.nome_completo, c.id;
                """);
    }

    public List<Linha> solicitados() throws IOException {
        return consultar("""
                SELECT hex(c.nome_completo), hex(i.material), i.quantidade, s.id
                FROM solicitacoes s JOIN contas c ON c.id = s.beneficiario_id
                JOIN itens_solicitacao i ON i.solicitacao_id = s.id
                ORDER BY s.id DESC, i.rowid;
                """);
    }

    private List<Linha> consultar(String sql) throws IOException {
        List<Linha> linhas = new ArrayList<>();
        for (String linha : sqlite.executar(sql).lines().toList()) {
            String[] partes = linha.split("[|]", -1);
            linhas.add(new Linha(AdaptadorSqlite.decodificarTexto(partes[0]),
                    AdaptadorSqlite.decodificarTexto(partes[1]), Integer.parseInt(partes[2]), partes[3]));
        }
        return linhas;
    }
}
