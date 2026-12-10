package dao;

import bo.ConfirmacaoAceite;
import bo.ItemSolicitacao;
import bo.StatusAceite;
import bo.StatusSolicitacao;
import bo.TipoAceite;
import vo.AceiteVO;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class AceiteDAO {
    public record Endereco(String estado, String municipio, String bairro) {}

    public record EstadoSolicitacao(
            long solicitacaoId,
            long beneficiarioId,
            String nomeBeneficiario,
            StatusSolicitacao status,
            Map<String, Integer> solicitados,
            Map<String, Integer> reservados
    ) {
        public Map<String, Integer> saldoRestante() {
            Map<String, Integer> restante = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : solicitados.entrySet()) {
                int jaReservado = reservados.getOrDefault(entry.getKey(), 0);
                restante.put(entry.getKey(), Math.max(0, entry.getValue() - jaReservado));
            }
            return restante;
        }
    }

    private final AdaptadorSqlite sqlite;

    public AceiteDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    public Optional<EstadoSolicitacao> buscarEstadoSolicitacao(long solicitacaoId) throws IOException {
        String cabecalho = sqlite.executar("""
                SELECT s.status, s.beneficiario_id, hex(c.nome_completo)
                FROM solicitacoes s
                JOIN contas c ON c.id = s.beneficiario_id
                WHERE s.id = %d;
                """.formatted(solicitacaoId));
        if (cabecalho.isBlank()) return Optional.empty();

        String[] dados = cabecalho.lines().findFirst().orElseThrow().split("[|]", -1);
        StatusSolicitacao status = StatusSolicitacao.valueOf(dados[0]);
        long beneficiarioId = Long.parseLong(dados[1]);
        String nomeBeneficiario = AdaptadorSqlite.decodificarTexto(dados[2]);

        String linhasItens = sqlite.executar("""
                SELECT hex(i.material), i.quantidade,
                       COALESCE((
                           SELECT SUM(ia.quantidade)
                           FROM aceites a
                           JOIN itens_aceite ia ON ia.aceite_id = a.id
                           WHERE a.solicitacao_id = i.solicitacao_id
                             AND a.status != 'CANCELADO'
                             AND ia.material = i.material
                       ), 0)
                FROM itens_solicitacao i
                WHERE i.solicitacao_id = %d
                ORDER BY i.rowid;
                """.formatted(solicitacaoId));

        Map<String, Integer> solicitados = new LinkedHashMap<>();
        Map<String, Integer> reservados = new LinkedHashMap<>();
        for (String linha : linhasItens.lines().toList()) {
            if (linha.isBlank()) continue;
            String[] p = linha.split("[|]", -1);
            String material = AdaptadorSqlite.decodificarTexto(p[0]);
            solicitados.put(material, Integer.parseInt(p[1]));
            reservados.put(material, Integer.parseInt(p[2]));
        }

        return Optional.of(new EstadoSolicitacao(
                solicitacaoId, beneficiarioId, nomeBeneficiario, status, solicitados, reservados));
    }

    public Optional<Endereco> buscarEndereco(long contaId) throws IOException {
        String saida = sqlite.executar("""
                SELECT hex(estado), hex(municipio), hex(bairro)
                FROM contas WHERE id = %d;
                """.formatted(contaId));
        if (saida.isBlank()) return Optional.empty();
        String[] p = saida.lines().findFirst().orElseThrow().split("[|]", -1);
        return Optional.of(new Endereco(
                AdaptadorSqlite.decodificarTexto(p[0]),
                AdaptadorSqlite.decodificarTexto(p[1]),
                AdaptadorSqlite.decodificarTexto(p[2])
        ));
    }

    public Map<String, Integer> buscarEstoqueDoador(long doadorId) throws IOException {
        String saida = sqlite.executar("""
                SELECT hex(material), quantidade
                FROM estoque_doador WHERE doador_id = %d;
                """.formatted(doadorId));
        Map<String, Integer> estoque = new LinkedHashMap<>();
        for (String linha : saida.lines().toList()) {
            if (linha.isBlank()) continue;
            String[] p = linha.split("[|]", -1);
            estoque.put(AdaptadorSqlite.decodificarTexto(p[0]), Integer.parseInt(p[1]));
        }
        return estoque;
    }

    public long registrarAceite(
            long solicitacaoId,
            long doadorId,
            TipoAceite tipo,
            List<ItemSolicitacao> itens,
            boolean confirmouSemEstoque
    ) throws IOException {
        if (itens.isEmpty()) return 0;

        String valores = itens.stream()
                .map(i -> "(" + AdaptadorSqlite.literalTexto(i.material()) + ", " + i.quantidade() + ")")
                .collect(Collectors.joining(", "));

        String condicaoStatus = tipo == TipoAceite.TOTAL
                ? "s.status = 'ABERTA' AND NOT EXISTS (SELECT 1 FROM aceites a WHERE a.solicitacao_id = s.id AND a.status != 'CANCELADO')"
                : "s.status IN ('ABERTA', 'PARCIALMENTE_RESERVADA')";

        int ehTotal = tipo == TipoAceite.TOTAL ? 1 : 0;
        int flagSemEstoque = confirmouSemEstoque ? 1 : 0;

        String sql = """
                BEGIN IMMEDIATE;
                CREATE TEMP TABLE itens_novo (material TEXT PRIMARY KEY, quantidade INTEGER NOT NULL);
                INSERT INTO itens_novo (material, quantidade) VALUES %s;

                CREATE TEMP TABLE validacao (ok INTEGER NOT NULL);
                INSERT INTO validacao (ok)
                SELECT CASE
                    WHEN NOT EXISTS (
                        SELECT 1 FROM contas WHERE id = %d AND tipo = 'DOADOR'
                    ) THEN 0
                    WHEN NOT EXISTS (
                        SELECT 1 FROM solicitacoes s WHERE s.id = %d AND (%s)
                    ) THEN 0
                    WHEN %d = 0 AND EXISTS (
                        SELECT 1 FROM itens_novo n
                        LEFT JOIN estoque_doador e ON e.doador_id = %d AND e.material = n.material
                        WHERE n.quantidade > COALESCE(e.quantidade, 0)
                    ) THEN 0
                    WHEN EXISTS (
                        SELECT 1 FROM itens_novo n
                        LEFT JOIN itens_solicitacao i
                          ON i.solicitacao_id = %d AND i.material = n.material
                        LEFT JOIN (
                            SELECT ia.material, SUM(ia.quantidade) AS reservado
                            FROM aceites a
                            JOIN itens_aceite ia ON ia.aceite_id = a.id
                            WHERE a.solicitacao_id = %d AND a.status != 'CANCELADO'
                            GROUP BY ia.material
                        ) r ON r.material = n.material
                        WHERE i.material IS NULL
                           OR n.quantidade <= 0
                           OR n.quantidade > (i.quantidade - COALESCE(r.reservado, 0))
                    ) THEN 0
                    WHEN %d = 1 AND EXISTS (
                        SELECT 1 FROM itens_solicitacao i
                        LEFT JOIN itens_novo n ON n.material = i.material
                        WHERE i.solicitacao_id = %d
                          AND COALESCE(n.quantidade, 0) != i.quantidade
                    ) THEN 0
                    ELSE 1
                END;

                CREATE TEMP TABLE aceite_novo (id INTEGER PRIMARY KEY);
                INSERT INTO aceites (solicitacao_id, doador_id, tipo, confirmou_sem_estoque)
                SELECT %d, %d, '%s', %d
                WHERE (SELECT ok FROM validacao) = 1;
                INSERT INTO aceite_novo SELECT last_insert_rowid() WHERE changes() = 1;

                INSERT INTO itens_aceite (aceite_id, material, quantidade, debitado)
                SELECT a.id, n.material, n.quantidade, MIN(n.quantidade, COALESCE((
                    SELECT e.quantidade FROM estoque_doador e
                    WHERE e.doador_id = %d AND e.material = n.material
                ), 0))
                FROM aceite_novo a CROSS JOIN itens_novo n;

                DELETE FROM estoque_doador
                WHERE doador_id = %d
                  AND EXISTS (SELECT 1 FROM aceite_novo)
                  AND EXISTS (
                      SELECT 1 FROM itens_novo n
                      WHERE n.material = estoque_doador.material
                        AND n.quantidade >= estoque_doador.quantidade
                  );

                UPDATE estoque_doador
                SET quantidade = quantidade - (
                    SELECT n.quantidade FROM itens_novo n WHERE n.material = estoque_doador.material
                ), atualizado_em = strftime('%%Y-%%m-%%dT%%H:%%M:%%fZ', 'now')
                WHERE doador_id = %d
                  AND EXISTS (SELECT 1 FROM aceite_novo)
                  AND EXISTS (
                      SELECT 1 FROM itens_novo n WHERE n.material = estoque_doador.material
                  );

                UPDATE solicitacoes
                SET status = CASE
                    WHEN NOT EXISTS (
                        SELECT 1 FROM itens_solicitacao i
                        WHERE i.solicitacao_id = %d
                          AND i.quantidade > COALESCE((
                              SELECT SUM(ia.quantidade)
                              FROM aceites a
                              JOIN itens_aceite ia ON ia.aceite_id = a.id
                              WHERE a.solicitacao_id = i.solicitacao_id
                                AND a.status != 'CANCELADO'
                                AND ia.material = i.material
                          ), 0)
                    ) THEN 'ATENDIDA'
                    ELSE 'PARCIALMENTE_RESERVADA'
                END
                WHERE id = %d AND EXISTS (SELECT 1 FROM aceite_novo);

                INSERT INTO avisos_aceite (aceite_id, conta_id, revisao, pedido_completo)
                SELECT n.id, c.id, p.revisao, s.status = 'ATENDIDA'
                FROM aceite_novo n JOIN aceites a ON a.id = n.id
                JOIN solicitacoes s ON s.id = a.solicitacao_id
                JOIN contas c ON c.id = s.beneficiario_id
                JOIN preferencias_avisos p ON p.conta_id = c.id AND p.telefone = c.telefone AND p.ativo = 1;

                SELECT COALESCE((SELECT id FROM aceite_novo), 0);
                COMMIT;
                """.formatted(
                valores,
                doadorId,
                solicitacaoId, condicaoStatus,
                flagSemEstoque, doadorId,
                solicitacaoId,
                solicitacaoId,
                ehTotal, solicitacaoId,
                solicitacaoId, doadorId, tipo.name(), flagSemEstoque,
                doadorId,
                doadorId,
                doadorId,
                solicitacaoId,
                solicitacaoId
        );

        return Long.parseLong(sqlite.executar(sql).trim());
    }

    public boolean registrarConfirmacao(
            long aceiteId,
            long contaId,
            boolean ehDoador,
            ConfirmacaoAceite decisao
    ) throws IOException {
        String coluna = ehDoador ? "confirmacao_doador" : "confirmacao_beneficiario";
        String filtroAlvo = ehDoador
                ? "SELECT id, solicitacao_id, confirmacao_doador FROM aceites WHERE id = %d AND doador_id = %d AND status = 'RESERVADO'"
                  .formatted(aceiteId, contaId)
                : """
                  SELECT a.id, a.solicitacao_id, a.confirmacao_beneficiario
                  FROM aceites a
                  JOIN solicitacoes s ON s.id = a.solicitacao_id
                  WHERE a.id = %d AND s.beneficiario_id = %d AND a.status = 'RESERVADO'
                  """.formatted(aceiteId, contaId);

        String sql = """
                BEGIN IMMEDIATE;
                CREATE TEMP TABLE alvo (aceite_id INTEGER PRIMARY KEY, solicitacao_id INTEGER NOT NULL, anterior TEXT NOT NULL);
                INSERT INTO alvo (aceite_id, solicitacao_id, anterior) %s;

                UPDATE aceites
                SET %s = '%s'
                WHERE id IN (SELECT aceite_id FROM alvo);

                UPDATE aceites
                SET status = CASE
                    WHEN confirmacao_doador = 'ENTREGUE' AND confirmacao_beneficiario = 'ENTREGUE' THEN 'ENTREGUE'
                    WHEN confirmacao_doador = 'CANCELADO' AND confirmacao_beneficiario = 'CANCELADO' THEN 'CANCELADO'
                    ELSE status
                END
                WHERE id IN (SELECT aceite_id FROM alvo);

                INSERT INTO estoque_doador (doador_id, material, quantidade)
                SELECT a.doador_id, ia.material, ia.debitado
                FROM aceites a JOIN itens_aceite ia ON ia.aceite_id = a.id
                WHERE a.id IN (SELECT aceite_id FROM alvo) AND a.status = 'CANCELADO' AND ia.debitado > 0
                ON CONFLICT (doador_id, material) DO UPDATE
                SET quantidade = quantidade + excluded.quantidade,
                    atualizado_em = strftime('%%Y-%%m-%%dT%%H:%%M:%%fZ', 'now');

                UPDATE solicitacoes
                SET status = CASE
                    WHEN NOT EXISTS (
                        SELECT 1 FROM aceites a
                        WHERE a.solicitacao_id = solicitacoes.id AND a.status != 'CANCELADO'
                    ) THEN 'ABERTA'
                    WHEN NOT EXISTS (
                        SELECT 1 FROM itens_solicitacao i
                        WHERE i.solicitacao_id = solicitacoes.id
                          AND i.quantidade > COALESCE((
                              SELECT SUM(ia.quantidade)
                              FROM aceites a
                              JOIN itens_aceite ia ON ia.aceite_id = a.id
                              WHERE a.solicitacao_id = i.solicitacao_id
                                AND a.status != 'CANCELADO'
                                AND ia.material = i.material
                          ), 0)
                    ) AND NOT EXISTS (
                        SELECT 1 FROM aceites a
                        WHERE a.solicitacao_id = solicitacoes.id AND a.status = 'RESERVADO'
                    ) THEN 'ENTREGUE'
                    WHEN NOT EXISTS (
                        SELECT 1 FROM itens_solicitacao i
                        WHERE i.solicitacao_id = solicitacoes.id
                          AND i.quantidade > COALESCE((
                              SELECT SUM(ia.quantidade)
                              FROM aceites a
                              JOIN itens_aceite ia ON ia.aceite_id = a.id
                              WHERE a.solicitacao_id = i.solicitacao_id
                                AND a.status != 'CANCELADO'
                                AND ia.material = i.material
                          ), 0)
                    ) THEN 'ATENDIDA'
                    ELSE 'PARCIALMENTE_RESERVADA'
                END
                WHERE id IN (SELECT solicitacao_id FROM alvo);

                %s

                SELECT COUNT(*) FROM alvo;
                COMMIT;
                """.formatted(filtroAlvo, coluna, decisao.name(), avisarBeneficiario(ehDoador, decisao));

        return "1".equals(sqlite.executar(sql).trim());
    }

    /**
     * Enfileira o aviso pelo WhatsApp ao beneficiário (se os avisos estiverem ativos) quando o doador muda a
     * resposta dele ou quando a doação termina, entregue ou cancelada. Repetir a mesma resposta não gera aviso.
     */
    private static String avisarBeneficiario(boolean ehDoador, ConfirmacaoAceite decisao) {
        return """
                INSERT INTO avisos_decisao (aceite_id, conta_id, revisao, evento)
                SELECT a.id, c.id, p.revisao, CASE
                    WHEN a.status = 'ENTREGUE' THEN 'ENTREGUE'
                    WHEN a.status = 'CANCELADO' THEN 'CANCELADO'
                    WHEN '%1$s' = 'ENTREGUE' THEN 'DOADOR_ENTREGOU'
                    ELSE 'DOADOR_CANCELOU'
                END
                FROM alvo t
                JOIN aceites a ON a.id = t.aceite_id
                JOIN solicitacoes s ON s.id = a.solicitacao_id
                JOIN contas c ON c.id = s.beneficiario_id
                JOIN preferencias_avisos p ON p.conta_id = c.id AND p.telefone = c.telefone AND p.ativo = 1
                WHERE t.anterior <> '%1$s' AND (a.status <> 'RESERVADO' OR %2$d = 1);
                """.formatted(decisao.name(), ehDoador ? 1 : 0);
    }

    public boolean cancelarSolicitacaoAberta(long solicitacaoId, long beneficiarioId) throws IOException {
        String sql = """
                BEGIN IMMEDIATE;
                UPDATE solicitacoes
                SET status = 'CANCELADA'
                WHERE id = %d
                  AND beneficiario_id = %d
                  AND status = 'ABERTA'
                  AND NOT EXISTS (
                      SELECT 1 FROM aceites a
                      WHERE a.solicitacao_id = solicitacoes.id AND a.status != 'CANCELADO'
                  );
                SELECT changes();
                COMMIT;
                """.formatted(solicitacaoId, beneficiarioId);
        return "1".equals(sqlite.executar(sql).trim());
    }

    public List<AceiteVO> listarPorSolicitacao(long solicitacaoId) throws IOException {
        return listarAceites("a.solicitacao_id = " + solicitacaoId, "a.doador_id").stream()
                .map(AceiteVO.Acompanhamento::aceite).toList();
    }

    public List<AceiteVO> listarPorDoador(long doadorId) throws IOException {
        return listarAceites("a.doador_id = " + doadorId, "s.beneficiario_id").stream()
                .map(AceiteVO.Acompanhamento::aceite).toList();
    }

    /** Aceites feitos pelo doador, com os dados do beneficiário de cada pedido. */
    public List<AceiteVO.Acompanhamento> acompanharComoDoador(long doadorId) throws IOException {
        return listarAceites("a.doador_id = " + doadorId, "s.beneficiario_id");
    }

    /** Aceites recebidos pelos pedidos do beneficiário, com os dados de cada doador. */
    public List<AceiteVO.Acompanhamento> acompanharComoBeneficiario(long beneficiarioId) throws IOException {
        return listarAceites("s.beneficiario_id = " + beneficiarioId, "a.doador_id");
    }

    private List<AceiteVO.Acompanhamento> listarAceites(String where, String contraparte) throws IOException {
        String sql = """
                SELECT a.id, a.solicitacao_id, a.doador_id, hex(c.nome_completo),
                       a.tipo, a.status, a.confirmacao_doador, a.confirmacao_beneficiario,
                       a.confirmou_sem_estoque, hex(a.criado_em),
                       hex(ia.material), ia.quantidade,
                       hex(o.nome_completo), hex(o.telefone), hex(COALESCE(o.email, ''))
                FROM aceites a
                JOIN solicitacoes s ON s.id = a.solicitacao_id
                JOIN contas c ON c.id = a.doador_id
                JOIN contas o ON o.id = %s
                JOIN itens_aceite ia ON ia.aceite_id = a.id
                WHERE %s
                ORDER BY a.id DESC, ia.rowid;
                """.formatted(contraparte, where);

        Map<Long, AceiteVO.Acompanhamento> mapa = new LinkedHashMap<>();
        Map<Long, List<ItemSolicitacao>> itensPorAceite = new LinkedHashMap<>();

        for (String linha : sqlite.executar(sql).lines().toList()) {
            if (linha.isBlank()) continue;
            String[] p = linha.split("[|]", -1);
            long id = Long.parseLong(p[0]);
            itensPorAceite.computeIfAbsent(id, k -> new ArrayList<>())
                    .add(new ItemSolicitacao(AdaptadorSqlite.decodificarTexto(p[10]), Integer.parseInt(p[11])));
            mapa.putIfAbsent(id, new AceiteVO.Acompanhamento(new AceiteVO(
                    id,
                    Long.parseLong(p[1]),
                    Long.parseLong(p[2]),
                    AdaptadorSqlite.decodificarTexto(p[3]),
                    TipoAceite.valueOf(p[4]),
                    StatusAceite.valueOf(p[5]),
                    ConfirmacaoAceite.valueOf(p[6]),
                    ConfirmacaoAceite.valueOf(p[7]),
                    "1".equals(p[8]),
                    AdaptadorSqlite.decodificarTexto(p[9]),
                    itensPorAceite.get(id)
            ), new AceiteVO.Contato(
                    AdaptadorSqlite.decodificarTexto(p[12]),
                    AdaptadorSqlite.decodificarTexto(p[13]),
                    AdaptadorSqlite.decodificarTexto(p[14])
            )));
        }

        return List.copyOf(mapa.values());
    }
}
