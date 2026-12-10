package vo;

import bo.ConfirmacaoAceite;
import bo.ItemSolicitacao;
import bo.StatusAceite;
import bo.StatusSolicitacao;
import bo.TipoAceite;

import java.time.Instant;
import java.util.List;

public record AceiteVO(
        long id,
        long solicitacaoId,
        long doadorId,
        String nomeDoador,
        TipoAceite tipo,
        StatusAceite status,
        ConfirmacaoAceite confirmacaoDoador,
        ConfirmacaoAceite confirmacaoBeneficiario,
        boolean confirmouSemEstoque,
        String criadoEm,
        List<ItemSolicitacao> itens
) {
    public record Intencao(
            long doadorId,
            TipoAceite tipo,
            List<ItemSolicitacao> itens,
            boolean confirmouSemEstoque,
            Instant instante
    ) {}

    public record ItemFaltante(String material, int solicitado, int disponivelNoEstoque) {}

    public record Proximidade(int nivel, String faixa, String descricao) {}

    public record ItemSaldo(String material, int pedido, int reservado, int restante) {}

    public record DetalheSolicitacao(
            long solicitacaoId,
            long beneficiarioId,
            String nomeBeneficiario,
            StatusSolicitacao status,
            boolean permiteAceiteTotal,
            Proximidade proximidade,
            List<ItemSaldo> itens
    ) {}

    /** Dados da outra pessoa do aceite; telefone e e-mail ficam vazios quando não devem ser exibidos. */
    public record Contato(String nome, String telefone, String email) {}

    /** Um aceite visto por um dos lados: o doador vê o beneficiário e vice-versa. */
    public record Acompanhamento(AceiteVO aceite, Contato contraparte) {}

    public record DecisaoPolitica(
            Intencao intencao,
            boolean aprovado,
            List<ItemSolicitacao> itensAlocados,
            String motivoRejeicao
    ) {}

    public enum SituacaoResultado {
        CONFIRMADO,
        AVISO_ESTOQUE_INSUFICIENTE,
        REJEITADO
    }

    public record Resultado(
            SituacaoResultado situacao,
            long aceiteId,
            String mensagem,
            List<ItemFaltante> itensFaltantes
    ) {
        public static Resultado confirmado(long aceiteId, String mensagem) {
            return new Resultado(SituacaoResultado.CONFIRMADO, aceiteId, mensagem, List.of());
        }

        public static Resultado avisoEstoque(List<ItemFaltante> faltantes) {
            return new Resultado(
                    SituacaoResultado.AVISO_ESTOQUE_INSUFICIENTE,
                    0,
                    "Você não possui estoque suficiente cadastrado para todos os itens. Confirme que entregará mesmo assim.",
                    List.copyOf(faltantes)
            );
        }

        public static Resultado rejeitado(String mensagem) {
            return new Resultado(SituacaoResultado.REJEITADO, 0, mensagem, List.of());
        }
    }
}