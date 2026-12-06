package dao;

import bo.Conta;
import bo.TipoConta;
import vo.PerfilWhatsAppVO;
import java.io.IOException;
import java.util.Optional;

public interface ContaDAO {
    boolean inserir(Conta conta) throws IOException;

    boolean inserirPeloWhatsApp(Conta conta, String conversa, boolean receberAvisos) throws IOException;

    boolean conversaCadastrada(String conversa) throws IOException;

    Optional<Conta> buscarPorEmail(TipoConta tipo, String email) throws IOException;

    boolean existeEmail(String email) throws IOException;

    Optional<PerfilWhatsAppVO> buscarPelaConversa(String conversa) throws IOException;

    boolean vincularBeneficiario(long contaId, String conversa) throws IOException;

    boolean atualizarPerfilWhatsApp(String conversa, Conta conta, boolean receberAvisos) throws IOException;
}
