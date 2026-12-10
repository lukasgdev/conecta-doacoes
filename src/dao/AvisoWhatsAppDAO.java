package dao;

import bo.ItemSolicitacao;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public final class AvisoWhatsAppDAO {
    public record Preferencia(String telefone, boolean ativa) {}
    public record Aviso(long pedido, String destino, boolean completo, List<ItemSolicitacao> itens) {}
    public record AvisoDecisao(long aceite, long pedido, String destino, String evento, String doador,
                               List<ItemSolicitacao> itens) {}

    private static final String DESTINO_VALIDO = """
            JOIN contas c ON c.id = f.conta_id
            JOIN preferencias_avisos p ON p.conta_id = c.id AND p.ativo = 1
                AND p.revisao = f.revisao AND p.telefone = c.telefone
            JOIN aceites a ON a.id = f.aceite_id AND a.status <> 'CANCELADO'
            """;
    private static final String DESTINO_DECISAO = """
            JOIN contas c ON c.id = f.conta_id
            JOIN preferencias_avisos p ON p.conta_id = c.id AND p.ativo = 1
                AND p.revisao = f.revisao AND p.telefone = c.telefone
            JOIN aceites a ON a.id = f.aceite_id
            """;
    private final AdaptadorSqlite sqlite;

    public AvisoWhatsAppDAO(AdaptadorSqlite sqlite) {
        this.sqlite = sqlite;
    }

    public Preferencia consultar(long conta) throws IOException {
        String linha = sqlite.executar("""
                SELECT hex(c.telefone), COALESCE(p.ativo, 0) FROM contas c
                LEFT JOIN preferencias_avisos p ON p.conta_id = c.id AND p.telefone = c.telefone
                WHERE c.id = %d AND c.tipo = 'BENEFICIARIO';
                """.formatted(conta));
        if (linha.isEmpty()) throw new IllegalArgumentException("Conta de beneficiário indisponível.");
        String[] campos = linha.split("[|]", -1);
        return new Preferencia(AdaptadorSqlite.decodificarTexto(campos[0]), campos[1].equals("1"));
    }

    public boolean ativar(long conta, String telefone, String destino) throws IOException {
        return "1".equals(sqlite.executar("""
                INSERT INTO preferencias_avisos (conta_id, telefone, destino, ativo)
                SELECT id, telefone, %s, 1 FROM contas WHERE id = %d AND telefone = %s AND tipo = 'BENEFICIARIO'
                ON CONFLICT(conta_id) DO UPDATE SET telefone = excluded.telefone, destino = excluded.destino,
                    ativo = 1, revisao = lower(hex(randomblob(16)));
                SELECT changes();
                """.formatted(texto(destino), conta, texto(telefone))));
    }

    public void desativar(long conta) throws IOException {
        sqlite.executar("""
                UPDATE preferencias_avisos SET ativo = 0, revisao = lower(hex(randomblob(16)))
                WHERE conta_id = %d AND ativo = 1;
                """.formatted(conta));
    }

    public boolean permitirCodigo(long conta, String telefone, long agora) throws IOException {
        return "1".equals(sqlite.executar("""
                BEGIN IMMEDIATE;
                DELETE FROM pedidos_codigo_avisos WHERE solicitado_em <= %d;
                INSERT INTO pedidos_codigo_avisos (conta_id, telefone, solicitado_em)
                SELECT %d, %s, %d
                WHERE NOT EXISTS (
                    SELECT 1 FROM pedidos_codigo_avisos
                    WHERE (conta_id = %d OR telefone = %s) AND solicitado_em > %d
                )
                AND (SELECT COUNT(*) FROM pedidos_codigo_avisos WHERE conta_id = %d) < 5
                AND (SELECT COUNT(*) FROM pedidos_codigo_avisos WHERE telefone = %s) < 5;
                SELECT changes();
                COMMIT;
                """.formatted(agora - 86_400, conta, texto(telefone), agora, conta, texto(telefone),
                agora - 60, conta, texto(telefone))));
    }

    public Optional<Aviso> reservar(String envio, long agora) throws IOException {
        String resultado = sqlite.executar("""
                BEGIN IMMEDIATE;
                UPDATE avisos_aceite SET estado = 'INCERTO'
                WHERE estado = 'EM_ENVIO' AND iniciado_em <= %d;
                UPDATE avisos_aceite SET estado = 'CANCELADO'
                WHERE estado = 'PENDENTE' AND NOT EXISTS (
                    SELECT 1 FROM avisos_aceite f %s WHERE f.aceite_id = avisos_aceite.aceite_id
                );
                UPDATE avisos_aceite SET estado = 'EM_ENVIO', envio = %s, iniciado_em = %d
                WHERE aceite_id = (SELECT MIN(aceite_id) FROM avisos_aceite WHERE estado = 'PENDENTE');
                SELECT a.solicitacao_id, hex(p.destino), f.pedido_completo, hex(i.material), i.quantidade
                FROM avisos_aceite f %s JOIN itens_aceite i ON i.aceite_id = a.id
                WHERE f.envio = %s AND f.estado = 'EM_ENVIO' ORDER BY i.material;
                COMMIT;
                """.formatted(agora - 120, DESTINO_VALIDO, texto(envio), agora, DESTINO_VALIDO, texto(envio)));
        if (resultado.isEmpty()) return Optional.empty();
        var linhas = resultado.lines().map(linha -> linha.split("[|]", -1)).toList();
        String[] primeira = linhas.get(0);
        return Optional.of(new Aviso(Long.parseLong(primeira[0]), AdaptadorSqlite.decodificarTexto(primeira[1]),
                primeira[2].equals("1"), linhas.stream().map(campos -> new ItemSolicitacao(
                        AdaptadorSqlite.decodificarTexto(campos[3]), Integer.parseInt(campos[4]))).toList()));
    }

    public boolean podeEnviar(String envio) throws IOException {
        return "1".equals(sqlite.executar("""
                SELECT EXISTS (SELECT 1 FROM avisos_aceite f %s WHERE f.envio = %s AND f.estado = 'EM_ENVIO');
                """.formatted(DESTINO_VALIDO, texto(envio))));
    }

    public void concluir(String envio, String estado) throws IOException {
        sqlite.executar("""
                UPDATE avisos_aceite SET estado = %s, envio = NULL, iniciado_em = NULL
                WHERE envio = %s AND estado = 'EM_ENVIO';
                """.formatted(texto(estado), texto(envio)));
    }

    public Optional<AvisoDecisao> reservarDecisao(String envio, long agora) throws IOException {
        String resultado = sqlite.executar("""
                BEGIN IMMEDIATE;
                UPDATE avisos_decisao SET estado = 'INCERTO'
                WHERE estado = 'EM_ENVIO' AND iniciado_em <= %d;
                UPDATE avisos_decisao SET estado = 'CANCELADO'
                WHERE estado = 'PENDENTE' AND NOT EXISTS (
                    SELECT 1 FROM avisos_decisao f %s WHERE f.id = avisos_decisao.id
                );
                UPDATE avisos_decisao SET estado = 'EM_ENVIO', envio = %s, iniciado_em = %d
                WHERE id = (SELECT MIN(id) FROM avisos_decisao WHERE estado = 'PENDENTE');
                SELECT a.id, a.solicitacao_id, hex(p.destino), f.evento, hex(d.nome_completo),
                       hex(i.material), i.quantidade
                FROM avisos_decisao f %s
                JOIN contas d ON d.id = a.doador_id
                JOIN itens_aceite i ON i.aceite_id = a.id
                WHERE f.envio = %s AND f.estado = 'EM_ENVIO' ORDER BY i.material;
                COMMIT;
                """.formatted(agora - 120, DESTINO_DECISAO, texto(envio), agora, DESTINO_DECISAO, texto(envio)));
        if (resultado.isEmpty()) return Optional.empty();
        var linhas = resultado.lines().map(linha -> linha.split("[|]", -1)).toList();
        String[] primeira = linhas.get(0);
        return Optional.of(new AvisoDecisao(Long.parseLong(primeira[0]), Long.parseLong(primeira[1]),
                AdaptadorSqlite.decodificarTexto(primeira[2]), primeira[3],
                AdaptadorSqlite.decodificarTexto(primeira[4]), linhas.stream().map(campos -> new ItemSolicitacao(
                        AdaptadorSqlite.decodificarTexto(campos[5]), Integer.parseInt(campos[6]))).toList()));
    }

    public boolean podeEnviarDecisao(String envio) throws IOException {
        return "1".equals(sqlite.executar("""
                SELECT EXISTS (SELECT 1 FROM avisos_decisao f %s WHERE f.envio = %s AND f.estado = 'EM_ENVIO');
                """.formatted(DESTINO_DECISAO, texto(envio))));
    }

    public void concluirDecisao(String envio, String estado) throws IOException {
        sqlite.executar("""
                UPDATE avisos_decisao SET estado = %s, envio = NULL, iniciado_em = NULL
                WHERE envio = %s AND estado = 'EM_ENVIO';
                """.formatted(texto(estado), texto(envio)));
    }

    private static String texto(String valor) {
        return AdaptadorSqlite.literalTexto(valor);
    }
}
