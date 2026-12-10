package dao;

import bo.ItemSolicitacao;
import bo.StatusSolicitacao;
import vo.LinhaPainelVO;
import vo.MaterialDisponivelVO;
import vo.SolicitacaoResumoVO;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

public final class PainelDoacoesDAO implements SolicitacaoDAO {
    private final AdaptadorSqlite sqlite;

    public PainelDoacoesDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    @Override
    public long publicar(long beneficiarioId, List<ItemSolicitacao> itens, String confirmacao) throws IOException {
        String valores = itens.stream().map(item -> "(" + AdaptadorSqlite.literalTexto(item.material())
                + ", " + item.quantidade() + ")").collect(Collectors.joining(", "));
        String chave = AdaptadorSqlite.literalTexto(confirmacao == null ? "" : confirmacao);
        String filtro = "beneficiario_id = " + beneficiarioId + " AND confirmacao = " + chave;
        String inserir = """
                BEGIN IMMEDIATE;
                CREATE TEMP TABLE pedido_novo (id INTEGER PRIMARY KEY);
                INSERT INTO solicitacoes (beneficiario_id)
                SELECT id FROM contas WHERE tipo = 'BENEFICIARIO' AND id = %d %s;
                INSERT INTO pedido_novo SELECT last_insert_rowid() WHERE changes() = 1;
                WITH itens(material, quantidade) AS (VALUES %s)
                INSERT INTO itens_solicitacao (solicitacao_id, material, quantidade)
                SELECT id, material, quantidade FROM pedido_novo CROSS JOIN itens;
                """.formatted(beneficiarioId, confirmacao == null ? "" :
                "AND NOT EXISTS (SELECT 1 FROM solicitacoes_whatsapp WHERE " + filtro + ")", valores);
        String resultado = confirmacao == null
                ? "SELECT COALESCE((SELECT id FROM pedido_novo), 0);"
                : """
                INSERT INTO solicitacoes_whatsapp (beneficiario_id, confirmacao, solicitacao_id)
                SELECT %d, %s, id FROM pedido_novo;
                SELECT COALESCE((SELECT solicitacao_id FROM solicitacoes_whatsapp WHERE %s), 0);
                """.formatted(beneficiarioId, chave, filtro);
        return Long.parseLong(sqlite.executar(inserir + resultado + "\nCOMMIT;"));
    }

    @Override
    public boolean excluir(long beneficiarioId, long solicitacaoId) throws IOException {
        String sql = """
                BEGIN IMMEDIATE;
                CREATE TEMP TABLE pedido_excluido AS
                SELECT id FROM solicitacoes
                WHERE id = %d AND beneficiario_id = %d AND status = 'ABERTA'
                  AND NOT EXISTS (SELECT 1 FROM aceites WHERE solicitacao_id = %d);
                DELETE FROM itens_solicitacao WHERE solicitacao_id IN (SELECT id FROM pedido_excluido);
                DELETE FROM solicitacoes_whatsapp WHERE solicitacao_id IN (SELECT id FROM pedido_excluido);
                DELETE FROM solicitacoes WHERE id IN (SELECT id FROM pedido_excluido);
                SELECT changes();
                COMMIT;
                """.formatted(solicitacaoId, beneficiarioId, solicitacaoId);
        return "1".equals(sqlite.executar(sql));
    }

    @Override
    public List<MaterialDisponivelVO> totaisDisponiveis() throws IOException {
        String sql = """
                SELECT hex(material), SUM(quantidade) AS total FROM estoque_doador
                GROUP BY material ORDER BY total DESC, material ASC;
                """;
        List<MaterialDisponivelVO> materiais = new ArrayList<>();
        for (String linha : sqlite.executar(sql).lines().toList()) {
            String[] campos = linha.split("[|]", -1);
            materiais.add(new MaterialDisponivelVO(AdaptadorSqlite.decodificarTexto(campos[0]),
                    Long.parseLong(campos[1])));
        }
        return materiais;
    }

    @Override
    public List<SolicitacaoResumoVO> listarDoBeneficiario(long beneficiarioId) throws IOException {
        String sql = """
                SELECT s.id, s.status,
                       s.status = 'ABERTA' AND NOT EXISTS (SELECT 1 FROM aceites a WHERE a.solicitacao_id = s.id),
                       hex(i.material), i.quantidade, s.criado_em
                FROM solicitacoes s
                JOIN itens_solicitacao i ON i.solicitacao_id = s.id
                WHERE s.beneficiario_id = %d ORDER BY s.id DESC, i.rowid;
                """.formatted(beneficiarioId);
        Map<Long, List<ItemSolicitacao>> pedidos = new LinkedHashMap<>();
        Map<Long, String> statusPorPedido = new LinkedHashMap<>();
        Map<Long, Boolean> podeExcluirPorPedido = new LinkedHashMap<>();
        Map<Long, String> criadoEmPorPedido = new LinkedHashMap<>();
        for (String linha : sqlite.executar(sql).lines().toList()) {
            String[] campos = linha.split("[|]", -1);
            long id = Long.parseLong(campos[0]);
            statusPorPedido.putIfAbsent(id, StatusSolicitacao.valueOf(campos[1]).descricao());
            podeExcluirPorPedido.putIfAbsent(id, "1".equals(campos[2]));
            criadoEmPorPedido.putIfAbsent(id, campos[5]);
            pedidos.computeIfAbsent(id, chave -> new ArrayList<>()).add(
                    new ItemSolicitacao(AdaptadorSqlite.decodificarTexto(campos[3]), Integer.parseInt(campos[4])));
        }
        return pedidos.entrySet().stream().map(pedido -> new SolicitacaoResumoVO(pedido.getKey(), pedido.getValue(),
                statusPorPedido.get(pedido.getKey()), podeExcluirPorPedido.get(pedido.getKey()),
                criadoEmPorPedido.get(pedido.getKey()))).toList();
    }

    @Override
    public List<LinhaPainelVO> disponiveis() throws IOException {
        return consultar("""
                SELECT hex(c.nome_completo), hex(e.material), e.quantidade, '', ''
                FROM estoque_doador e JOIN contas c ON c.id = e.doador_id
                WHERE e.quantidade > 0 ORDER BY e.material, c.nome_completo, c.id;
                """);
    }

    @Override
    public List<LinhaPainelVO> solicitados() throws IOException {
        return consultar("""
                SELECT hex(c.nome_completo), hex(i.material), i.quantidade, s.id, s.criado_em
                FROM solicitacoes s JOIN contas c ON c.id = s.beneficiario_id
                JOIN itens_solicitacao i ON i.solicitacao_id = s.id
                ORDER BY s.id DESC, i.rowid;
                """);
    }

    @Override
    public List<LinhaPainelVO> saldoParaAceite() throws IOException {
        return consultar("""
                WITH saldos AS (
                    SELECT c.nome_completo, i.material, s.id, s.criado_em, i.rowid AS ordem,
                           i.quantidade - COALESCE((
                               SELECT SUM(ia.quantidade)
                               FROM aceites a JOIN itens_aceite ia ON ia.aceite_id = a.id
                               WHERE a.solicitacao_id = s.id AND a.status != 'CANCELADO' AND ia.material = i.material
                           ), 0) AS restante
                    FROM solicitacoes s JOIN contas c ON c.id = s.beneficiario_id
                    JOIN itens_solicitacao i ON i.solicitacao_id = s.id
                    WHERE s.status IN ('ABERTA', 'PARCIALMENTE_RESERVADA')
                )
                SELECT hex(nome_completo), hex(material), restante, id, criado_em
                FROM saldos WHERE restante > 0 ORDER BY id DESC, ordem;
                """);
    }

    private List<LinhaPainelVO> consultar(String sql) throws IOException {
        List<LinhaPainelVO> linhas = new ArrayList<>();
        for (String linha : sqlite.executar(sql).lines().toList()) {
            String[] partes = linha.split("[|]", -1);
            linhas.add(new LinhaPainelVO(AdaptadorSqlite.decodificarTexto(partes[0]),
                    AdaptadorSqlite.decodificarTexto(partes[1]), Integer.parseInt(partes[2]), partes[3], partes[4]));
        }
        return linhas;
    }
}
