package dao;

import vo.ItemEstoqueVO;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class EstoqueDoadorDAO implements EstoqueDAO {
    private final AdaptadorSqlite sqlite;

    public EstoqueDoadorDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    @Override
    public boolean adicionar(String emailDoador, ItemEstoqueVO item) throws IOException {
        String sql = """
                INSERT INTO estoque_doador (doador_id, material, quantidade)
                SELECT id, %s, %s FROM contas WHERE tipo = 'DOADOR' AND email = %s
                ON CONFLICT(doador_id, material) DO UPDATE
                SET quantidade = estoque_doador.quantidade + excluded.quantidade,
                    atualizado_em = excluded.atualizado_em
                WHERE estoque_doador.quantidade + excluded.quantidade <= 2147483647;
                SELECT changes();
                """.formatted(AdaptadorSqlite.literalTexto(item.material()), item.quantidade(),
                AdaptadorSqlite.literalTexto(emailDoador));
        return "1".equals(sqlite.executar(sql));
    }

    @Override
    public boolean remover(String emailDoador, String material) throws IOException {
        String sql = """
                DELETE FROM estoque_doador
                WHERE material = %s
                  AND doador_id = (SELECT id FROM contas WHERE tipo = 'DOADOR' AND email = %s);
                SELECT changes();
                """.formatted(AdaptadorSqlite.literalTexto(material), AdaptadorSqlite.literalTexto(emailDoador));
        return "1".equals(sqlite.executar(sql));
    }

    @Override
    public List<ItemEstoqueVO> listar(String emailDoador) throws IOException {
        String sql = """
                SELECT hex(estoque.material), estoque.quantidade, estoque.atualizado_em
                FROM estoque_doador estoque
                JOIN contas doador ON doador.id = estoque.doador_id
                WHERE doador.tipo = 'DOADOR' AND doador.email = %s
                ORDER BY estoque.material;
                """.formatted(AdaptadorSqlite.literalTexto(emailDoador));
        List<ItemEstoqueVO> itens = new ArrayList<>();
        for (String linha : sqlite.executar(sql).lines().toList()) {
            String[] campos = linha.split("\\|", 3);
            itens.add(new ItemEstoqueVO(AdaptadorSqlite.decodificarTexto(campos[0]), Integer.parseInt(campos[1]), campos[2]));
        }
        return List.copyOf(itens);
    }
}
