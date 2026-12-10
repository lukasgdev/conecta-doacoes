import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Dialog } from "radix-ui";
import { Botao } from "./components/ui/button";
import { mensagemDeErro } from "./api";

export default function ConfirmarRemocao({ rotulo, acao, titulo, descricao, textoConfirmar, confirmar, icone: Icone = Trash2, destrutiva = true, textoVoltar = "Cancelar" }) {
  const [aberto, definirAberto] = useState(false);
  const [erro, definirErro] = useState("");
  const [processando, definirProcessando] = useState(false);

  function alterarAbertura(valor) {
    if (processando) return;
    definirAberto(valor);
    definirErro("");
  }

  async function enviar() {
    if (processando) return;
    definirErro("");
    definirProcessando(true);
    try {
      await confirmar();
      definirAberto(false);
    } catch (falha) {
      if (falha.status !== 401) definirErro(mensagemDeErro(falha));
    } finally {
      definirProcessando(false);
    }
  }

  return <Dialog.Root open={aberto} onOpenChange={alterarAbertura}>
    <Dialog.Trigger asChild>
      <Botao variant="outline" size="sm" className={destrutiva ? "order-remove" : undefined} aria-label={rotulo}><Icone size={17} /> {acao}</Botao>
    </Dialog.Trigger>
    <Dialog.Portal>
      <Dialog.Overlay className="order-dialog-overlay" />
      <Dialog.Content className="order-dialog">
        <div className="order-dialog-heading">
          <Dialog.Title>{titulo}</Dialog.Title>
          <Dialog.Description>{descricao}</Dialog.Description>
        </div>
        {erro && <p className="notice notice-error" role="alert">{erro}</p>}
        <div className="accept-order-actions">
          <Dialog.Close asChild><Botao type="button" variant="outline" disabled={processando}>{textoVoltar}</Botao></Dialog.Close>
          <Botao type="button" className={destrutiva ? "order-remove-confirm" : undefined} disabled={processando} onClick={enviar}>
            {processando ? "Aguarde…" : textoConfirmar}
          </Botao>
        </div>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
}
