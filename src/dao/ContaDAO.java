package dao;

import bo.Conta;
import bo.TipoConta;
import java.io.IOException;
import java.util.Optional;

public interface ContaDAO {
    boolean inserir(Conta conta) throws IOException;

    boolean inserirPeloWhatsApp(Conta conta, String conversa, boolean receberAvisos) throws IOException;

    boolean conversaCadastrada(String conversa) throws IOException;

    Optional<Conta> buscarPorEmail(TipoConta tipo, String email) throws IOException;
}
