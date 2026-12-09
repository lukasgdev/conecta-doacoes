package dao;

import bo.Conta;
import bo.TipoConta;
import vo.PerfilWhatsAppVO;
import vo.ResultadoVinculoWhatsApp;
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

    ResultadoVinculoWhatsApp vincularBeneficiarioPorTelefone(String conversa, String telefone, String variante)
            throws IOException;

    boolean atualizarPerfilWhatsApp(String conversa, Conta conta, Boolean receberAvisos) throws IOException;

    boolean podeAtivarAvisosPeloWhatsApp(long conta) throws IOException;
}
