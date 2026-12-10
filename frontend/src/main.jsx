import React, { lazy, Suspense, useEffect, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { AnimatePresence, domAnimation, LazyMotion, MotionConfig, m, useReducedMotion } from "framer-motion";
import {
  ArrowLeft, BookOpen, CheckCircle2, ClipboardList, Gift, HandHeart, PackageCheck, Phone, XCircle,
  ArrowRight, ShoppingBag, Eye, EyeOff, LockKeyhole, LogOut, Mail, MessageCircle, Minus, Package, Plus, Search, Trash2, UserRound,
} from "lucide-react";
import { Dialog } from "radix-ui";
import "@fontsource-variable/dm-sans";
import "@fontsource-variable/fraunces";
import "@fontsource-variable/fraunces/wght-italic.css";
import { Botao } from "./components/ui/button";
import { Cartao } from "./components/ui/card";
import { Entrada } from "./components/ui/input";
import { Rotulo } from "./components/ui/label";
import { Seletor, ConteudoSeletor, ItemSeletor, AcionadorSeletor, ValorSeletor } from "./components/ui/select";
import { consultarApi, mensagemDeErro } from "./api";
import ConfirmarRemocao from "./confirmacao";
import "./style.css";

const Estoque = lazy(() => import("./stock"));

const logo = import.meta.env.BASE_URL + "conecta.jpg";
const coracoes = import.meta.env.BASE_URL + "aquarela-coracoes.jpg";
const lanterna = import.meta.env.BASE_URL + "aquarela-lanterna.png";
const fotos = import.meta.env.BASE_URL + "materiais.png";
const nomesMateriais = ["Caderno", "Lápis", "Borracha", "Régua", "Caneta"];
const formatoDataPedido = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeZone: "America/Fortaleza" });
const formatoHoraPedido = new Intl.DateTimeFormat("pt-BR", { timeStyle: "short", timeZone: "America/Fortaleza" });
const navegacaoBeneficiario = [["/area-beneficiario", "Catálogo", BookOpen], ["/carrinho", "Carrinho", ShoppingBag],
  ["/minhas-solicitacoes", "Minhas solicitações", ClipboardList]];
const situacoesPedido = { "Aguardando aceite": "aguardando", "Cancelada": "cancelada" };
const navegacaoDoador = [["/area-doador", "Estoque", Package], ["/solicitacoes", "Solicitações", ClipboardList],
  ["/minhas-doacoes", "Minhas doações", Gift]];

function Escolha({ id, valor, aoAlterar, opcoes, textoIndicativo, desabilitado = false, posicao }) {
  return <Seletor value={valor} onValueChange={aoAlterar} disabled={desabilitado}>
    <AcionadorSeletor id={id} className="choice"><ValorSeletor placeholder={textoIndicativo} /></AcionadorSeletor>
    <ConteudoSeletor position={posicao} align={posicao === "popper" ? "start" : undefined} mostrarBotoesRolagem={posicao !== "popper"}
      className={posicao === "popper" ? "address-options" : undefined}>{opcoes.map(opcao => {
      const [chave, rotulo] = Array.isArray(opcao) ? opcao : [opcao, opcao];
      return <ItemSeletor key={chave} value={chave}>{rotulo}</ItemSeletor>;
    })}</ConteudoSeletor>
  </Seletor>;
}

function FotoMaterial({ nome }) {
  return <div className={`material-photo photo-${nomesMateriais.indexOf(nome)}`} style={{ backgroundImage: `url("${fotos}")` }} aria-hidden="true" />;
}

function Marca({ navegar }) {
  const Elemento = navegar ? "button" : "div";
  return <Elemento className="brand" onClick={navegar} aria-label="ConectaDoações">
    <span className="brand-image"><img src={logo} alt="" /></span>
    <span>Conecta<span>Doações</span></span>
  </Elemento>;
}

function Catalogo({ estoque, carrinho, adicionar, pessoa, processando }) {
  const [busca, definirBusca] = useState("");
  const [categoria, definirCategoria] = useState("");
  const [aviso, definirAviso] = useState("");
  const normalizar = valor => valor.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();
  const materiaisFiltrados = estoque.filter(item => (!categoria || categoria === item.name) && normalizar(item.name).includes(normalizar(busca.trim())));
  return <>
    <CabecalhoPagina titulo="Catálogo" saudacao={"Olá, " + pessoa.split(" ")[0] + "!"} descricao="Encontre seu material escolar." arte={logo} />
    <p className="sr-only" role="status">{aviso}</p>
    <section className="catalog" aria-label="Materiais do catálogo">
      <div className="catalog-heading">
        <p className="catalog-count" role="status">{materiaisFiltrados.length} {materiaisFiltrados.length === 1 ? "material" : "materiais"}</p>
        <div className="search"><Search aria-hidden="true" size={18} /><Entrada aria-label="Buscar material" placeholder="Buscar material" value={busca} onChange={evento => definirBusca(evento.target.value)} /></div>
      </div>
      <div className="catalog-filters" role="group" aria-label="Filtrar por material">
        {["", ...nomesMateriais].map(nome => <Botao key={nome} variant={categoria === nome ? "default" : "outline"} aria-pressed={categoria === nome} onClick={() => definirCategoria(nome)}>{nome || "Todos"}</Botao>)}
      </div>
      <div className="catalog-grid">
        {materiaisFiltrados.map(item => {
          const quantidadeNoCarrinho = carrinho.find(registro => registro.name === item.name)?.quantity || 0;
          return <Cartao key={item.name} className="material-card">
            <FotoMaterial nome={item.name} />
            <div className="material-info">
              <h3>{item.name}</h3>
              <span className={`material-stock${item.quantity < 10 ? " low" : ""}`}><strong>{item.quantity}</strong> {item.quantity === 1 ? "unidade disponível" : "unidades disponíveis"}</span>
              <Botao variant="outline" disabled={processando || quantidadeNoCarrinho >= Math.min(item.quantity, 2147483647)} onClick={() => {
                adicionar(item.name, 1);
                definirAviso(`${item.name}: ${quantidadeNoCarrinho + 1} un. no carrinho.`);
              }} aria-label={`Adicionar ${item.name.toLowerCase()} ao carrinho`}><Plus size={17} /> {quantidadeNoCarrinho ? `Adicionar (${quantidadeNoCarrinho})` : "Adicionar"}</Botao>
            </div>
          </Cartao>;
        })}
      </div>
      {materiaisFiltrados.length === 0 && <p className="empty" role="status">Nenhum material encontrado.</p>}
    </section>
  </>;
}

function TituloPagina({ titulo, descricao }) {
  return <div className="page-heading"><h1>{titulo}</h1>{descricao && <p>{descricao}</p>}</div>;
}

function CabecalhoPagina({ titulo, descricao, saudacao, arte }) {
  const imagens = [arte].flat();
  const galeria = imagens.length > 1;
  return <header className={galeria ? "shop-banner shop-banner-gallery" : "shop-banner"} data-enter>
    <div>
      {saudacao && <p className="greeting">{saudacao}</p>}
      <h1>{titulo}</h1>
      {descricao && <p className="banner-description">{descricao}</p>}
    </div>
    <div className="shop-banner-art" aria-hidden="true">
      {imagens.map(imagem => <img key={imagem} src={imagem} alt="" />)}
    </div>
  </header>;
}

function Carrinho({ carrinho, estoque, alterar, remover, confirmar, numeroPedido, voltar, processando }) {
  const total = carrinho.reduce((soma, item) => soma + item.quantity, 0);
  const excedeEstoque = carrinho.some(item => item.quantity > (estoque.find(disponivel => disponivel.name === item.name)?.quantity ?? 0));
  return <>
    <CabecalhoPagina titulo="Meu carrinho" arte={coracoes} />
    <Botao variant="ghost" className="back-link" onClick={voltar}><ArrowLeft size={17} /> Voltar ao catálogo</Botao>
    {numeroPedido && <p className="notice" role="status"><CheckCircle2 size={20} /> Pedido #{numeroPedido} confirmado.</p>}
    {carrinho.length ? <div className="cart-layout">
      <ul className="cart-items" aria-label="Materiais no carrinho">
        {carrinho.map(({ name: nome, quantity: quantidade }) => {
          const disponivel = estoque.find(item => item.name === nome)?.quantity ?? 0;
          return <li key={nome}><Cartao className="surface cart-card">
            <FotoMaterial nome={nome} />
            <div className="cart-product"><h2>{nome}</h2><p>{disponivel} un. disponíveis</p></div>
            <div className="cart-controls">
              <div className="cart-stepper" role="group" aria-label={`Quantidade de ${nome.toLowerCase()}`}>
                <Botao variant="ghost" size="icon" disabled={processando || quantidade <= 1} onClick={() => alterar(nome, -1)} aria-label={`Diminuir quantidade de ${nome.toLowerCase()}`}><Minus size={16} /></Botao>
                <output aria-label="Quantidade">{quantidade}</output>
                <Botao variant="ghost" size="icon" disabled={processando || quantidade >= Math.min(disponivel, 2147483647)} onClick={() => alterar(nome, 1)} aria-label={`Aumentar quantidade de ${nome.toLowerCase()}`}><Plus size={16} /></Botao>
              </div>
              <Botao variant="ghost" size="icon" className="cart-remove" disabled={processando} onClick={() => remover(nome)} aria-label={`Remover ${nome.toLowerCase()}`}><Trash2 size={17} /></Botao>
            </div>
          </Cartao></li>;
        })}
      </ul>
      <Cartao className="surface cart-summary">
        <h2>Resumo do pedido</h2>
        <dl><div><dt>Materiais</dt><dd>{carrinho.length}</dd></div><div><dt>Total de unidades</dt><dd>{total}</dd></div></dl>
        {excedeEstoque && <p>Ajuste as quantidades conforme a disponibilidade.</p>}
        <Botao onClick={confirmar} disabled={processando || excedeEstoque}>{processando ? "Confirmando…" : "Confirmar pedido"} <ArrowRight size={17} /></Botao>
      </Cartao>
    </div> : !numeroPedido && <Cartao className="surface empty-cart">
      <ShoppingBag size={25} aria-hidden="true" />
      <h2>Seu carrinho está vazio</h2>
      <Botao onClick={voltar}>Ver materiais</Botao>
    </Cartao>}
  </>;
}

function MaoComLivro() {
  return <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M15.5 4v7m0-7C14 2.8 12.3 2.5 10 3v7c2.3-.5 4-.2 5.5 1 1.5-1.2 3.2-1.5 5.5-1V3c-2.3-.5-4-.2-5.5 1Z" />
    <path d="m2 17 4 5m-2-3 3.5-4a3 3 0 0 1 2.3-1h4.7a1.5 1.5 0 0 1 0 3H12m-5.5 3.5 1.1-1A2 2 0 0 1 9 19h6a3 3 0 0 0 2.2-1l4.8-5" />
  </svg>;
}

function MateriaisPedido({ pedido }) {
  return <Dialog.Root>
    <Dialog.Trigger className="order-materials" aria-label={"Ver materiais do pedido " + pedido.id}>Ver materiais</Dialog.Trigger>
    <Dialog.Portal>
      <Dialog.Overlay className="order-dialog-overlay" />
      <Dialog.Content className="order-dialog">
        <div className="order-dialog-heading">
          <Dialog.Title>Materiais do pedido #{pedido.id}</Dialog.Title>
          <Dialog.Description>{pedido.person ? `Solicitado por ${pedido.person}.` : "Materiais que você solicitou."}</Dialog.Description>
        </div>
        <ul className="order-dialog-items" aria-label="Materiais solicitados">
          {pedido.items.map(({ name: nome, quantity: quantidade }, indice) => <li key={indice}><strong>{nome}</strong><span>{quantidade} un.</span></li>)}
        </ul>
        <Dialog.Close asChild><Botao variant="outline">Fechar</Botao></Dialog.Close>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
}

function DataHoraPedido({ valor, formatador }) {
  return valor ? <time dateTime={valor}>{formatador.format(new Date(valor))}</time> : <span aria-label="Horário indisponível">—</span>;
}

function AcaoAceite({ pedido, enviarAoServidor, concluir }) {
  const [aberto, definirAberto] = useState(false);
  const [detalhe, definirDetalhe] = useState(null);
  const [tipo, definirTipo] = useState("PARCIAL");
  const [quantidades, definirQuantidades] = useState({});
  const [tentativa, definirTentativa] = useState("");
  const [aviso, definirAviso] = useState(null);
  const [erro, definirErro] = useState("");
  const [processando, definirProcessando] = useState(false);
  const consulta = useRef(null);

  useEffect(() => () => consulta.current?.abort(), []);

  async function mudarAbertura(proximo) {
    if (processando) return;
    definirAberto(proximo);
    consulta.current?.abort();
    if (!proximo) return;

    definirDetalhe(null);
    definirQuantidades({});
    definirAviso(null);
    definirErro("");
    definirTentativa("");
    const controlador = new AbortController();
    consulta.current = controlador;
    try {
      const dados = await enviarAoServidor("solicitacoes/detalhe?id=" + encodeURIComponent(pedido.id),
        undefined, true, controlador.signal);
      if (controlador.signal.aborted) return;
      if (!dados.permiteAceite || !dados.itens.length) {
        definirAberto(false);
        concluir({ situacao: "REJEITADO", mensagem: "Este pedido já foi atendido ou não está mais aberto para aceite." });
        return;
      }
      definirDetalhe(dados);
      definirTipo(dados.permiteAceiteTotal ? "TOTAL" : "PARCIAL");
    } catch (falha) {
      if (!controlador.signal.aborted && falha.status !== 401) definirErro(mensagemDeErro(falha));
    }
  }

  function editar() {
    definirTentativa("");
    definirAviso(null);
    definirErro("");
  }

  async function enviar(evento) {
    evento.preventDefault();
    if (!detalhe || processando) return;
    const itens = {};
    if (tipo === "PARCIAL") {
      for (const { material, restante } of detalhe.itens) {
        const quantidade = Number(quantidades[material] || 0);
        if (!Number.isInteger(quantidade) || quantidade < 0 || quantidade > restante) {
          definirErro("Informe uma quantidade inteira até o saldo de cada material.");
          return;
        }
        if (quantidade > 0) itens["item:" + material] = quantidade;
      }
      if (!Object.keys(itens).length) {
        definirErro("Informe a quantidade de pelo menos um material.");
        return;
      }
    }
    definirErro("");
    definirProcessando(true);
    const chave = tentativa || crypto.randomUUID();
    definirTentativa(chave);
    try {
      const resultado = await enviarAoServidor("solicitacoes/aceite", {
        id: pedido.id, tipo, tentativa: chave, confirmouSemEstoque: Boolean(aviso), ...itens,
      });
      if (resultado.situacao === "AVISO_ESTOQUE_INSUFICIENTE") {
        definirAviso(resultado);
        return;
      }
      definirAberto(false);
      concluir(resultado);
    } catch (falha) {
      if (falha.status !== 401) definirErro(mensagemDeErro(falha));
    } finally {
      definirProcessando(false);
    }
  }

  return <Dialog.Root open={aberto} onOpenChange={mudarAbertura}>
    <Dialog.Trigger asChild>
      <Botao variant="outline" size="sm" className="order-assume" aria-label={"Assumir pedido " + pedido.id}><MaoComLivro /> Assumir</Botao>
    </Dialog.Trigger>
    <Dialog.Portal>
      <Dialog.Overlay className="order-dialog-overlay" />
      <Dialog.Content className="order-dialog">
        <div className="order-dialog-heading">
          <Dialog.Title>Assumir pedido #{pedido.id}</Dialog.Title>
          <Dialog.Description>Reserve materiais para entregar a {pedido.person}.</Dialog.Description>
        </div>
        {!detalhe && !erro && <p role="status">Consultando materiais disponíveis…</p>}
        <form className="accept-order-form" onSubmit={enviar}>
          {detalhe && <fieldset disabled={processando || Boolean(aviso)}>
            <legend>Forma de aceite</legend>
            {detalhe.permiteAceiteTotal && <label><input type="radio" name="tipo-aceite" checked={tipo === "TOTAL"}
              onChange={() => { definirTipo("TOTAL"); editar(); }} /> Assumir tudo</label>}
            <label><input type="radio" name="tipo-aceite" checked={tipo === "PARCIAL"}
              onChange={() => { definirTipo("PARCIAL"); editar(); }} /> Assumir parte</label>
            <ul className="order-dialog-items" aria-label="Materiais a atender">
              {detalhe.itens.map(({ material, restante }) => <li key={material}>
                <div><strong>{material}</strong><div>{restante} un. a atender</div></div>
                {tipo === "PARCIAL" && <Entrada type="number" min="0" max={restante} step="1"
                  aria-label={"Quantidade de " + material} value={quantidades[material] ?? ""}
                  onChange={evento => {
                    definirQuantidades({ ...quantidades, [material]: evento.target.value });
                    editar();
                  }} />}
              </li>)}
            </ul>
          </fieldset>}
          {aviso && <div className="notice" role="alert">
            <p>Você confirma que consegue entregar mesmo assim?</p>
            <ul>{aviso.itensFaltantes.map(item => <li key={item.material}>
              {item.material}: {item.solicitado} un. para entregar, {item.disponivelNoEstoque} un. no estoque.
            </li>)}</ul>
          </div>}
          {erro && <p className="notice notice-error" role="alert">{erro}</p>}
          <div className="accept-order-actions">
            {aviso
              ? <Botao type="button" variant="outline" disabled={processando} onClick={editar}>Voltar</Botao>
              : <Dialog.Close asChild><Botao type="button" variant="outline" disabled={processando}>Cancelar</Botao></Dialog.Close>}
            {detalhe && <Botao type="submit" disabled={processando}>
              {processando ? "Confirmando…" : aviso ? "Confirmar mesmo assim" : "Confirmar aceite"}
            </Botao>}
          </div>
        </form>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
}

function Solicitacoes({ pedidos, enviarAoServidor, recarregar }) {
  const [resultado, definirResultado] = useState(null);
  const confirmado = resultado?.situacao === "CONFIRMADO";
  function concluir(resposta) {
    definirResultado(resposta);
    recarregar();
  }
  return <>
    <CabecalhoPagina titulo="Solicitações" descricao="Veja quais materiais ainda precisam de doação." arte={[coracoes, logo, lanterna]} />
    {resultado && !confirmado && <p className="notice notice-error action-notice" role="alert">{resultado.mensagem}</p>}
    {confirmado && <div className="notice action-notice accept-contact" role="status">
      <CheckCircle2 size={20} aria-hidden="true" />
      <div>
        <p><strong>Aceite confirmado.</strong> Os materiais foram reservados. Entre em contato para combinar a entrega:</p>
        <ContatoPessoa contato={resultado.contato} rotulo="Solicitante" />
        <p className="donation-meta">Você também encontra esse contato em Minhas doações.</p>
      </div>
    </div>}
    <Cartao className="surface orders-panel">
      <div className="panel-heading"><h2>Solicitações dos beneficiários</h2><span className="panel-count">{pedidos.length} {pedidos.length === 1 ? "solicitação" : "solicitações"}</span></div>
      <div className="table-wrap"><table role="table" aria-label="Solicitações dos beneficiários">
        <thead role="rowgroup"><tr role="row">{["Pedido", "Solicitante", "Materiais", "Data", "Hora", "Ação"].map(coluna => <th key={coluna} scope="col" role="columnheader">{coluna}</th>)}</tr></thead>
        <tbody role="rowgroup">{pedidos.map(pedido => <tr key={pedido.id} role="row">
            <th scope="row" role="rowheader"><span className="order-mobile-label" aria-hidden="true">Pedido </span>#{pedido.id}</th>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Solicitante</span>{pedido.person}</td>
            <td role="cell"><MateriaisPedido pedido={pedido} /></td>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Data</span><DataHoraPedido valor={pedido.createdAt} formatador={formatoDataPedido} /></td>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Hora</span><DataHoraPedido valor={pedido.createdAt} formatador={formatoHoraPedido} /></td>
            <td role="cell">
              <AcaoAceite pedido={pedido} enviarAoServidor={enviarAoServidor} concluir={concluir} />
            </td>
          </tr>)}
          {!pedidos.length && <tr><td className="orders-empty" colSpan={6}>Nenhuma solicitação disponível para aceite.</td></tr>}
        </tbody>
      </table></div>
    </Cartao>
  </>;
}

function MinhasSolicitacoes({ pedidos, enviarAoServidor, recarregar }) {
  const [aviso, definirAviso] = useState("");
  async function excluir(id) {
    await enviarAoServidor("solicitacoes/excluir", { id });
    definirAviso(`Pedido #${id} excluído.`);
    recarregar();
  }
  return <>
    <CabecalhoPagina titulo="Minhas solicitações" descricao="Acompanhe a situação dos seus pedidos." arte={[coracoes, logo, lanterna]} />
    {aviso && <p className="notice action-notice" role="status"><CheckCircle2 size={20} /> {aviso}</p>}
    <Cartao className="surface orders-panel">
      <div className="panel-heading"><h2>Meus pedidos</h2><span className="panel-count">{pedidos.length} {pedidos.length === 1 ? "pedido" : "pedidos"}</span></div>
      <div className="table-wrap"><table role="table" aria-label="Minhas solicitações">
        <thead role="rowgroup"><tr role="row">{["Pedido", "Materiais", "Situação", "Data", "Hora", "Ação"].map(coluna => <th key={coluna} scope="col" role="columnheader">{coluna}</th>)}</tr></thead>
        <tbody role="rowgroup">{pedidos.map(pedido => <tr key={pedido.id} role="row">
            <th scope="row" role="rowheader"><span className="order-mobile-label" aria-hidden="true">Pedido </span>#{pedido.id}</th>
            <td role="cell"><MateriaisPedido pedido={{ id: pedido.id, items: pedido.itens.map(({ material, quantidade }) => ({ name: material, quantity: quantidade })) }} /></td>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Situação</span>
              <span className="order-status" data-situacao={situacoesPedido[pedido.status] || "reservada"}>{pedido.status}</span>
            </td>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Data</span><DataHoraPedido valor={pedido.createdAt} formatador={formatoDataPedido} /></td>
            <td role="cell"><span className="order-mobile-label" aria-hidden="true">Hora</span><DataHoraPedido valor={pedido.createdAt} formatador={formatoHoraPedido} /></td>
            <td role="cell">
              {pedido.podeExcluir
                ? <ConfirmarRemocao rotulo={"Excluir pedido " + pedido.id} acao="Excluir" titulo={`Excluir pedido #${pedido.id}`}
                  descricao="O pedido sairá da lista de solicitações dos doadores. Esta ação não pode ser desfeita."
                  textoConfirmar="Excluir pedido" confirmar={() => excluir(pedido.id)} />
                : <span className="order-locked" title="Só é possível excluir pedidos aguardando aceite e sem nenhum aceite de doador.">Exclusão indisponível</span>}
            </td>
          </tr>)}
          {!pedidos.length && <tr><td className="orders-empty" colSpan={6}>Você ainda não fez nenhuma solicitação.</td></tr>}
        </tbody>
      </table></div>
    </Cartao>
    <ListaAceites titulo="Doações recebidas" aceites={pedidos.flatMap(pedido => pedido.aceites || [])} doador={false}
      vazio="Quando um doador assumir um pedido seu, a doação aparece aqui com o contato dele."
      enviarAoServidor={enviarAoServidor} recarregar={recarregar} />
  </>;
}

function MinhasDoacoes({ doacoes, enviarAoServidor, recarregar }) {
  return <>
    <CabecalhoPagina titulo="Minhas doações" descricao="Combine a entrega com o beneficiário e confirme quando ela acontecer." arte={[coracoes, logo, lanterna]} />
    <ListaAceites titulo="Doações assumidas" aceites={doacoes} doador
      vazio="Você ainda não assumiu nenhuma solicitação."
      enviarAoServidor={enviarAoServidor} recarregar={recarregar} />
  </>;
}

const rotulosAceite = {
  RESERVADO: ["Em andamento", "aguardando"], ENTREGUE: ["Entregue", "entregue"], CANCELADO: ["Cancelada", "cancelada"],
};

function situacaoAceite(aceite, doador) {
  const outro = doador ? "o beneficiário" : "o doador";
  const Outro = doador ? "O beneficiário" : "O doador";
  const { status, minhaDecisao: minha, outraDecisao: outra } = aceite;
  if (status === "ENTREGUE") return "Entrega confirmada pelos dois lados.";
  if (status === "CANCELADO") return doador ? "Doação cancelada. Os materiais voltaram para o seu estoque." : "Doação cancelada pelos dois lados.";
  if (minha !== "PENDENTE" && outra !== "PENDENTE") return "Vocês marcaram respostas diferentes. Combinem e corrijam a sua resposta, se for o caso.";
  if (minha === "ENTREGUE") return `Você confirmou a entrega. Aguardando ${outro} confirmar.`;
  if (minha === "CANCELADO") return `Você pediu o cancelamento. Aguardando ${outro} confirmar.`;
  if (outra === "ENTREGUE") return `${Outro} confirmou a entrega. Confirme se ela aconteceu.`;
  if (outra === "CANCELADO") return `${Outro} pediu o cancelamento. Confirme se concorda.`;
  return doador ? "Combine a entrega com o beneficiário pelo contato abaixo." : "Combine o recebimento com o doador pelo contato abaixo.";
}

function formatarTelefoneExibicao(telefone) {
  const numero = telefone.replace(/\D/g, "");
  const local = numero.startsWith("55") && numero.length > 11 ? numero.slice(2) : numero;
  if (local.length < 10) return telefone;
  const prefixo = local.length === 11 ? 7 : 6;
  return `(${local.slice(0, 2)}) ${local.slice(2, prefixo)}-${local.slice(prefixo)}`;
}

function ContatoPessoa({ contato, rotulo }) {
  if (!contato?.nome) return null;
  return <div className="donation-contact">
    <span><UserRound size={16} aria-hidden="true" /> {rotulo}: <strong>{contato.nome}</strong></span>
    {contato.telefone && <a href={"https://wa.me/" + contato.telefone.replace(/\D/g, "")} target="_blank" rel="noreferrer">
      <Phone size={16} aria-hidden="true" /> {formatarTelefoneExibicao(contato.telefone)}</a>}
    {contato.email && <a href={"mailto:" + contato.email}><Mail size={16} aria-hidden="true" /> {contato.email}</a>}
  </div>;
}

function ListaAceites({ titulo, aceites, doador, vazio, enviarAoServidor, recarregar }) {
  const [aviso, definirAviso] = useState("");
  async function decidir(aceite, decisao) {
    await enviarAoServidor("aceites/decisao", { id: aceite.id, decisao });
    definirAviso(decisao === "ENTREGUE"
      ? (doador ? `Entrega da doação #${aceite.id} confirmada por você.` : `Recebimento da doação #${aceite.id} confirmado por você.`)
      : `Cancelamento da doação #${aceite.id} registrado por você.`);
    recarregar();
  }
  return <Cartao className="surface donations-panel">
    <div className="panel-heading"><h2>{titulo}</h2><span className="panel-count">{aceites.length} {aceites.length === 1 ? "doação" : "doações"}</span></div>
    {aviso && <p className="notice" role="status"><CheckCircle2 size={20} /> {aviso}</p>}
    {!aceites.length && <p className="orders-empty">{vazio}</p>}
    {aceites.length > 0 && <ul className="donation-list">{aceites.map(aceite => {
      const [rotulo, situacao] = rotulosAceite[aceite.status];
      const { contato } = aceite;
      const emAndamento = aceite.status === "RESERVADO";
      return <li key={aceite.id} className="donation-card">
        <div className="donation-head">
          <strong>Doação #{aceite.id} · Pedido #{aceite.pedido}</strong>
          <span className="order-status" data-situacao={situacao}>{rotulo}</span>
        </div>
        <p className="donation-meta">
          {aceite.tipo === "TOTAL" ? "Pedido inteiro" : "Parte do pedido"} · <DataHoraPedido valor={aceite.createdAt} formatador={formatoDataPedido} />{" "}
          <DataHoraPedido valor={aceite.createdAt} formatador={formatoHoraPedido} />
        </p>
        <p>{aceite.itens.map(item => `${item.material}: ${item.quantidade} un.`).join(" · ")}</p>
        <ContatoPessoa contato={contato} rotulo={doador ? "Beneficiário" : "Doador"} />
        <p className="donation-state">{situacaoAceite(aceite, doador)}</p>
        {emAndamento && <div className="accept-order-actions donation-actions">
          {aceite.minhaDecisao !== "CANCELADO" && <ConfirmarRemocao rotulo={"Cancelar doação " + aceite.id} acao="Cancelar doação" icone={XCircle} textoVoltar="Voltar"
            titulo={`Cancelar doação #${aceite.id}`}
            descricao={doador
              ? "Quando o beneficiário também confirmar, os materiais voltam para o seu estoque e o pedido volta a aparecer para outros doadores."
              : "Quando o doador também confirmar, os materiais voltam a ficar disponíveis no seu pedido para outros doadores."}
            textoConfirmar="Cancelar doação" confirmar={() => decidir(aceite, "CANCELADO")} />}
          {aceite.minhaDecisao !== "ENTREGUE" && <ConfirmarRemocao rotulo={(doador ? "Confirmar entrega da doação " : "Confirmar recebimento da doação ") + aceite.id}
            acao={doador ? "Confirmar entrega" : "Confirmar recebimento"} icone={PackageCheck} destrutiva={false} textoVoltar="Voltar"
            titulo={doador ? `Confirmar entrega da doação #${aceite.id}` : `Confirmar recebimento da doação #${aceite.id}`}
            descricao={doador
              ? "Confirme somente depois de entregar os materiais. A doação é concluída quando o beneficiário também confirmar."
              : "Confirme somente depois de receber os materiais. A doação é concluída quando o doador também confirmar."}
            textoConfirmar={doador ? "Confirmar entrega" : "Confirmar recebimento"} confirmar={() => decidir(aceite, "ENTREGUE")} />}
        </div>}
      </li>;
    })}</ul>}
  </Cartao>;
}

function CampoTexto({ id, nome, rotulo, opcional = false, ...propriedades }) {
  return <div className="field"><Rotulo htmlFor={id}>{rotulo}</Rotulo><Entrada id={id} name={nome || id} required={!opcional} {...propriedades} /></div>;
}

function formatarTelefone(evento) {
  const campo = evento.currentTarget;
  const digitos = campo.value.replace(/\D/g, "");
  const local = (digitos.length > 11 && digitos.startsWith("55") ? digitos.slice(2) : digitos).slice(0, 11);
  const ddd = local.slice(0, 2);
  const numero = local.slice(2);
  const tamanhoPrefixo = local.length === 11 ? 5 : 4;
  campo.value = numero.length > tamanhoPrefixo
    ? `(${ddd}) ${numero.slice(0, tamanhoPrefixo)}-${numero.slice(tamanhoPrefixo)}`
    : numero ? `(${ddd}) ${numero}` : ddd;
}

function formatarCep(evento) {
  const campo = evento.currentTarget;
  const digitos = campo.value.replace(/\D/g, "").slice(0, 8);
  campo.value = digitos.length > 5 ? `${digitos.slice(0, 5)}-${digitos.slice(5)}` : digitos;
}

const etapasCadastro = ["Perfil", "Contato", "Endereço"];
const perfis = [
  { value: "BENEFICIARIO", label: "Quero receber", detail: "Solicitar material escolar", icon: BookOpen },
  { value: "DOADOR", label: "Quero doar", detail: "Oferecer material escolar", icon: HandHeart },
];

function CampoSenha({ id, cadastro, ativo }) {
  const [visivel, definirVisivel] = useState(false);
  const Icone = visivel ? EyeOff : Eye;
  return <div className="field">
    <Rotulo htmlFor={id}>Senha</Rotulo>
    <div className="account-input">
      <LockKeyhole size={17} aria-hidden="true" />
      <Entrada id={id} name="senha" type={visivel ? "text" : "password"} required={ativo} minLength={cadastro ? 8 : undefined} maxLength={128} autoComplete={cadastro ? "new-password" : "current-password"} aria-describedby={cadastro ? "password-hint" : undefined} />
      <Botao type="button" variant="ghost" size="icon" aria-label={visivel ? "Ocultar senha" : "Mostrar senha"} onClick={() => definirVisivel(valor => !valor)}><Icone size={17} /></Botao>
    </div>
    {cadastro && <small id="password-hint">Use pelo menos 8 caracteres.</small>}
  </div>;
}

function FormularioConta({ cadastro, enviarConta, contaCriada, municipios, carregarMunicipios, falhaMunicipios, avisoAcesso }) {
  const [perfil, definirPerfil] = useState("BENEFICIARIO");
  const [erros, definirErros] = useState([]);
  const [processando, definirProcessando] = useState(false);
  const [uf, definirUf] = useState("");
  const [municipio, definirMunicipio] = useState("");
  const [etapa, definirEtapa] = useState(0);
  const prefixoCampo = cadastro ? "cadastro-" : "";
  const reduzirMovimento = useReducedMotion();
  const ultimaEtapa = etapa === etapasCadastro.length - 1;
  const descricao = cadastro
    ? ["Escolha como você quer participar.", "Informe seus dados de acesso.", "Informe seu endereço para concluir o cadastro."][etapa]
    : "Entre para acompanhar seus pedidos ou gerenciar suas doações.";

  async function enviar(evento) {
    evento.preventDefault();
    if (processando) return;
    const campos = new FormData(evento.currentTarget);
    if (cadastro && !ultimaEtapa) {
      definirEtapa(etapa + 1);
      return;
    }
    definirErros([]);
    definirProcessando(true);
    try {
      await enviarConta(Object.fromEntries(campos), cadastro ? { tipo: perfil, estado: uf, municipio: municipio } : {});
    } catch (erro) {
      definirErros(erro.details || [mensagemDeErro(erro)]);
    } finally {
      definirProcessando(false);
    }
  }

  return <>
    {cadastro && <ol className="signup-progress" aria-label="Etapas do cadastro">
      {etapasCadastro.map((rotulo, indice) => <li key={rotulo} aria-current={indice === etapa ? "step" : undefined} data-complete={indice < etapa}><span aria-hidden="true">{indice < etapa ? <CheckCircle2 size={16} /> : indice + 1}</span>{rotulo}</li>)}
    </ol>}
    <TituloPagina titulo={cadastro ? "Criar sua conta" : "Bem-vindo de volta"} descricao={descricao} />
    {!cadastro && contaCriada && <p className="notice account-notice" role="status"><CheckCircle2 size={18} /> Conta criada. Entre com seu e-mail e sua senha.</p>}
    {!cadastro && avisoAcesso && <p className="notice account-notice notice-error" role="status">{avisoAcesso}</p>}
    {erros.length > 0 && <ul className="form-errors" role="alert">{erros.map(mensagem => <li key={mensagem}>{mensagem}</li>)}</ul>}
    <form className="account-form" onSubmit={enviar} aria-busy={processando}>
      {cadastro && <fieldset className="account-fields profile-fields" hidden={etapa !== 0} disabled={etapa !== 0}>
        <legend className="sr-only">Tipo de conta</legend>
        {perfis.map(({ value: valor, label: rotulo, detail: detalhe, icon: Icone }) => <label className="profile-choice" key={valor}>
          <input type="radio" name="perfil" value={valor} checked={perfil === valor} onChange={() => definirPerfil(valor)} />
          <span className="profile-choice-icon"><Icone size={21} /></span>
          <span><strong>{rotulo}</strong><small>{detalhe}</small></span>
        </label>)}
      </fieldset>}
      <fieldset className="account-fields" hidden={cadastro && etapa !== 1}>
        <legend className="sr-only">{cadastro ? "Contato" : "Dados de acesso"}</legend>
        {cadastro && <CampoTexto id="nome" rotulo="Nome completo" autoComplete="name" opcional={etapa !== 1} />}
        <div className="field"><Rotulo htmlFor={prefixoCampo + "email"}>E-mail</Rotulo><div className="account-input"><Mail size={17} aria-hidden="true" /><Entrada id={prefixoCampo + "email"} name="email" type={!cadastro || etapa === 1 ? "email" : "text"} autoComplete="email" required={!cadastro || etapa === 1} placeholder="voce@exemplo.com" /></div></div>
        {cadastro && <CampoTexto id="telefone" rotulo="Telefone com DDD" type="tel" autoComplete="tel-national" placeholder="(82) 99999-9999"
          onChange={formatarTelefone} pattern={etapa === 1 ? String.raw`\([0-9]{2}\) [0-9]{4,5}-[0-9]{4}` : undefined}
          title="Informe o telefone com DDD." opcional={etapa !== 1} />}
        <CampoSenha id={prefixoCampo + "senha"} cadastro={cadastro} ativo={!cadastro || etapa === 1} />
      </fieldset>
      {cadastro && <fieldset className="account-fields address-fields" hidden={!ultimaEtapa} disabled={!ultimaEtapa}>
        <legend className="sr-only">Endereço</legend>
        <div className="address-street"><CampoTexto id="logradouro" rotulo="Logradouro" autoComplete="address-line1" /></div>
        <CampoTexto id="numero" rotulo="Número ou S/N" />
        <CampoTexto id="complemento" rotulo="Complemento (opcional)" autoComplete="address-line2" opcional />
        <CampoTexto id="bairro" rotulo="Bairro" />
        <CampoTexto id="cep" rotulo="CEP" autoComplete="postal-code" inputMode="numeric" placeholder="00000-000" onChange={formatarCep}
          pattern="[0-9]{5}-[0-9]{3}" title="Informe os 8 dígitos do CEP." />
        <div className="address-street address-locality">
          <div className="field"><Rotulo htmlFor="uf">UF</Rotulo><Escolha id="uf" posicao="popper" opcoes={Object.keys(municipios || {}).sort()} valor={uf} aoAlterar={valor => { definirUf(valor); definirMunicipio(""); }} textoIndicativo="Selecione" desabilitado={!municipios} /></div>
          <div className="field"><Rotulo htmlFor="cidade">Município</Rotulo><Escolha id="cidade" posicao="popper" opcoes={municipios?.[uf] || []} valor={municipio} aoAlterar={definirMunicipio} textoIndicativo={uf ? "Selecione" : "Escolha a UF"} desabilitado={!uf} /></div>
        </div>
        {!municipios && <div className="address-street">
          {falhaMunicipios ? <Botao type="button" variant="outline" onClick={carregarMunicipios}>Recarregar municípios</Botao> : <p role="status">Carregando municípios…</p>}
        </div>}
      </fieldset>}
      <m.div className="account-actions" key={etapa} initial={reduzirMovimento ? false : { opacity: .55, y: 4 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: .2 }}>
        {cadastro && etapa > 0 && <Botao type="button" variant="outline" disabled={processando} onClick={() => { definirErros([]); definirEtapa(etapa - 1); }}><ArrowLeft size={17} /> Voltar</Botao>}
        <Botao type="submit" disabled={processando || (cadastro && ultimaEtapa && (!uf || !municipio))}>{processando ? "Aguarde…" : cadastro ? ultimaEtapa ? "Criar conta" : "Continuar" : "Entrar"} <ArrowRight size={18} /></Botao>
      </m.div>
    </form>
  </>;
}

function TelaAcesso({ cadastro, navegar, entrar, cadastrar, contaCriada, avisoAcesso }) {
  const [municipios, definirMunicipios] = useState(null);
  const [falhaMunicipios, definirFalhaMunicipios] = useState(false);
  async function carregarMunicipios() {
    definirFalhaMunicipios(false);
    try {
      definirMunicipios(await consultarApi("localidades"));
    } catch {
      definirFalhaMunicipios(true);
    }
  }
  useEffect(() => {
    if (cadastro && !municipios) carregarMunicipios();
  }, [cadastro, municipios]);

  return <div className="account-layout">
    <aside className="account-story" data-enter>
      <div className="story-copy">
        <h2>Uma rede de apoio <em>para estudar.</em></h2>
        <p>Doe material escolar ou encontre o que precisa para estudar.</p>
      </div>
      <div className="story-art"><img src={logo} alt="" /></div>
    </aside>
    <div className="account-main">
      <Cartao className="account-card">
        <Marca />
        <div className="account-modes" role="group" aria-label="Modo de acesso">
          <Botao variant="ghost" aria-pressed={!cadastro} onClick={() => navegar("/entrar")}>Entrar</Botao>
          <Botao variant="ghost" aria-pressed={cadastro} onClick={() => navegar("/cadastro")}>Criar conta</Botao>
        </div>
        <div className="account-forms">
          <m.div data-active={!cadastro} inert={cadastro} animate={{ opacity: cadastro ? 0 : 1 }} transition={{ duration: .18 }}>
            <FormularioConta enviarConta={entrar} contaCriada={contaCriada} avisoAcesso={avisoAcesso} />
          </m.div>
          <m.div data-active={cadastro} inert={!cadastro} animate={{ opacity: cadastro ? 1 : 0 }} transition={{ duration: .18 }}>
            <FormularioConta key={String(contaCriada)} cadastro enviarConta={cadastrar} municipios={municipios} carregarMunicipios={carregarMunicipios} falhaMunicipios={falhaMunicipios} />
          </m.div>
        </div>
      </Cartao>
    </div>
  </div>;
}

function PreferenciaAvisos({ enviarAoServidor }) {
  const [dados, definirDados] = useState(null);
  const [codigo, definirCodigo] = useState("");
  const [erro, definirErro] = useState("");
  const [processando, definirProcessando] = useState(false);
  const aguardando = dados?.codigo === "PENDENTE" || dados?.codigo === "EM_ENVIO";
  const podeConfirmar = ["EM_ENVIO", "ENVIADO", "INCERTO"].includes(dados?.codigo);

  useEffect(() => {
    if (processando || (dados && !aguardando && dados.conectado)) return;
    const controlador = new AbortController();
    let espera;
    async function consultar() {
      try {
        const resposta = await enviarAoServidor("whatsapp/avisos", undefined, true, controlador.signal);
        if (controlador.signal.aborted) return;
        definirDados(resposta);
        if (["PENDENTE", "EM_ENVIO"].includes(resposta.codigo) || !resposta.conectado) {
          espera = setTimeout(consultar, 2500);
        }
      } catch (falha) {
        if (!controlador.signal.aborted && falha.status !== 401) {
          definirErro(mensagemDeErro(falha));
          espera = setTimeout(consultar, 5000);
        }
      }
    }
    void consultar();
    return () => {
      controlador.abort();
      clearTimeout(espera);
    };
  }, [processando, aguardando, dados?.conectado]);

  async function alterar(acao) {
    if (processando) return;
    definirProcessando(true);
    definirErro("");
    try {
      definirDados(await enviarAoServidor("whatsapp/avisos",
        acao === "confirmar" ? { acao, codigo } : { acao }));
      definirCodigo("");
    } catch (falha) {
      if (falha.status !== 401) {
        definirErro(mensagemDeErro(falha));
        try {
          definirDados(await enviarAoServidor("whatsapp/avisos"));
        } catch {
          // Preserva a mensagem da operação que falhou.
        }
      }
    } finally {
      definirProcessando(false);
    }
  }

  return <section className="accept-order-form" aria-label="Avisos de aceite">
    <h3>Receber avisos de aceite pelo WhatsApp</h3>
    {!dados && !erro && <p role="status">Consultando preferência…</p>}
    {dados && <p>Número cadastrado <strong>{dados.telefone}</strong></p>}
    {dados?.ativa && <>
      <p role="status">Avisos ativados.</p>
      <Botao type="button" variant="outline" onClick={() => alterar("desativar")} disabled={processando}>Desativar avisos</Botao>
    </>}
    {dados && !dados.ativa && <form className="accept-order-form" onSubmit={evento => {
      evento.preventDefault();
      void alterar("confirmar");
    }}>
      <p>Confirme seu número para receber os avisos no WhatsApp.</p>
      {aguardando && <p role="status">Enviando código…</p>}
      {dados.codigo === "ENVIADO" && <p role="status">Confira o código recebido no WhatsApp.</p>}
      {dados.codigo === "INCERTO" && <p role="status">Se o código chegou, você já pode digitá-lo.</p>}
      {["INDISPONIVEL", "FALHOU"].includes(dados.codigo) && <p role="alert">O código não pôde ser enviado. Confira o número e tente novamente.</p>}
      {!dados.conectado && <p role="status">WhatsApp desconectado ou indisponível no momento.</p>}
      {podeConfirmar && <CampoTexto id="codigo-avisos" rotulo="Código de seis dígitos"
        inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6}
        value={codigo} onChange={evento => definirCodigo(evento.target.value)} disabled={processando} />}
      <div className="accept-order-actions">
        <Botao type="button" variant="outline" disabled={processando || aguardando || !dados.conectado}
          onClick={() => alterar("solicitar")}>{podeConfirmar ? "Enviar novo código" : "Enviar código"}</Botao>
        {podeConfirmar && <Botao type="submit" disabled={processando || !/^[0-9]{6}$/.test(codigo)}>Confirmar número</Botao>}
      </div>
    </form>}
    {erro && <p role="alert" className="notice notice-error">{erro}</p>}
  </section>;
}

function AcaoCabecalho({ doador, enviarAoServidor, recarregar }) {
  const [aberto, definirAberto] = useState(false);
  const [codigo, definirCodigo] = useState("");
  const [mensagem, definirMensagem] = useState("");
  const [processando, definirProcessando] = useState(false);
  const [material, definirMaterial] = useState("");
  const titulo = doador ? "Adicionar ao estoque" : "WhatsApp";

  function alterarAbertura(valor) {
    if (processando) return;
    definirAberto(valor);
    definirMensagem("");
  }

  async function enviar(evento) {
    evento.preventDefault();
    if (processando) return;
    const campos = doador ? { material, quantidade: new FormData(evento.currentTarget).get("quantidade") } : {};
    definirMensagem("");
    definirProcessando(true);
    try {
      const dados = await enviarAoServidor(doador ? "estoque" : "whatsapp", campos);
      if (doador) {
        definirMaterial("");
        definirAberto(false);
        recarregar();
      } else {
        definirCodigo(dados.code);
      }
    } catch (erro) {
      definirMensagem(mensagemDeErro(erro));
    } finally {
      definirProcessando(false);
    }
  }

  return <Dialog.Root open={aberto} onOpenChange={alterarAbertura}>
    <Dialog.Trigger asChild>
      <Botao variant="outline">{doador ? <Plus size={17} /> : <MessageCircle size={17} />} {doador ? "Adicionar material" : "WhatsApp"}</Botao>
    </Dialog.Trigger>
    <Dialog.Portal>
      <Dialog.Overlay className="order-dialog-overlay" />
      <Dialog.Content className="order-dialog">
        <div className="order-dialog-heading">
          <Dialog.Title>{titulo}</Dialog.Title>
          <Dialog.Description>{doador ? "Adicione unidades ao seu estoque de materiais." : "Gerencie os avisos de aceite e o vínculo da conta com o bot."}</Dialog.Description>
        </div>
        {!doador && aberto && <PreferenciaAvisos enviarAoServidor={enviarAoServidor} />}
        {mensagem && <p role="alert" className="notice notice-error">{mensagem}</p>}
        {codigo && <p className="notice whatsapp-code"><code>{codigo}</code></p>}
        <form className="account-form" onSubmit={enviar} aria-busy={processando}>
          {doador && <>
            <div className="field"><Rotulo htmlFor="estoque-material">Material</Rotulo>
              <Escolha id="estoque-material" valor={material} opcoes={nomesMateriais} aoAlterar={definirMaterial} textoIndicativo="Selecione o material" desabilitado={processando} />
            </div>
            <CampoTexto id="estoque-quantidade" nome="quantidade" rotulo="Quantidade" type="number" min="1" max="2147483647" step="1" disabled={processando} />
          </>}
          {!doador && <div className="order-dialog-heading">
            <h3>Vincular conversa ao cadastro</h3>
            <p>Gere um código de vínculo e envie ao bot quando ele pedir.</p>
          </div>}
          <div className="account-actions">
            <Dialog.Close asChild><Botao type="button" variant="outline" disabled={processando}>Fechar</Botao></Dialog.Close>
            <Botao type="submit" disabled={processando || (doador && !material)}>
              {processando ? "Aguarde…" : doador ? "Adicionar" : codigo ? "Gerar novo código de vínculo" : "Gerar código de vínculo"}
            </Botao>
          </div>
        </form>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
}

function lerCarrinho(usuario) {
  if (!usuario || usuario.role !== "BENEFICIARIO") return {};
  try {
    return JSON.parse(sessionStorage.getItem("carrinho-" + usuario.id) || "{}") || {};
  } catch {
    return {};
  }
}

function Aplicacao() {
  const [pagina, definirPagina] = useState(window.location.pathname);
  const [tokenCsrf, definirTokenCsrf] = useState("");
  const [usuario, definirUsuario] = useState(null);
  const [erroInicializacao, definirErroInicializacao] = useState("");
  const [dados, definirDados] = useState(null);
  const [erroRecurso, definirErroRecurso] = useState("");
  const [revisao, definirRevisao] = useState(0);
  const [rascunho, definirRascunho] = useState({ items: [], key: "" });
  const [numeroPedido, definirNumeroPedido] = useState(null);
  const [contaCriada, definirContaCriada] = useState(false);
  const [processando, definirProcessando] = useState(false);
  const [mensagem, definirMensagem] = useState("");
  const [avisoAcesso, definirAvisoAcesso] = useState("");
  const reduzirMovimento = useReducedMotion();

  const doador = usuario?.role === "DOADOR";
  const navegacao = doador ? navegacaoDoador : navegacaoBeneficiario;
  const paginaInicial = navegacao[0][0];
  const paginaAtiva = usuario
    ? (navegacao.some(([caminho]) => caminho === pagina) ? pagina : paginaInicial)
    : pagina === "/cadastro" ? pagina : "/entrar";
  const recurso = usuario && ({
    "/area-doador": "estoque", "/solicitacoes": "solicitacoes", "/minhas-solicitacoes": "minhas-solicitacoes",
    "/minhas-doacoes": "minhas-doacoes",
  }[paginaAtiva] || "catalogo");
  const dadosAtuais = dados?.recurso === recurso ? dados.items : null;
  const carrinho = rascunho.items;
  const totalCarrinho = carrinho.reduce((soma, item) => soma + item.quantity, 0);

  function navegar(caminho) {
    if (window.location.pathname !== caminho) window.history.pushState(null, "", caminho);
    definirMensagem("");
    definirPagina(caminho);
  }

  function abrirSessao(conta) {
    const armazenado = lerCarrinho(conta);
    definirUsuario(conta);
    definirRascunho(Array.isArray(armazenado.items) ? armazenado : { items: [], key: "" });
  }

  async function iniciar() {
    definirErroInicializacao("");
    try {
      const sessao = await consultarApi("sessao");
      abrirSessao(sessao.user || null);
      definirTokenCsrf(sessao.csrf);
    } catch (erro) {
      definirErroInicializacao(mensagemDeErro(erro));
    }
  }

  useEffect(() => { iniciar(); }, []);
  useEffect(() => {
    function aoNavegarNoHistorico() {
      definirPagina(window.location.pathname);
      definirMensagem("");
    }
    window.addEventListener("popstate", aoNavegarNoHistorico);
    return () => window.removeEventListener("popstate", aoNavegarNoHistorico);
  }, []);
  useEffect(() => {
    if (!tokenCsrf) return;
    if (window.location.pathname !== paginaAtiva) window.history.replaceState(null, "", paginaAtiva);
    definirPagina(paginaAtiva);
    window.scrollTo(0, 0);
  }, [paginaAtiva, tokenCsrf, pagina]);

  function expirarSessao() {
    definirUsuario(null);
    definirDados(null);
    definirNumeroPedido(null);
    definirContaCriada(false);
    definirAvisoAcesso("Sua sessão expirou. Entre novamente.");
    navegar("/entrar");
  }

  useEffect(() => {
    if (!recurso) return;
    const controlador = new AbortController();
    definirErroRecurso("");
    consultarApi(recurso, { sinal: controlador.signal }).then(itens => {
      definirDados({ recurso, items: itens });
    }).catch(erro => {
      if (!controlador.signal.aborted) {
        if (erro.status === 401) expirarSessao();
        else definirErroRecurso(mensagemDeErro(erro));
      }
    });
    return () => controlador.abort();
  }, [recurso, paginaAtiva, revisao]);

  useEffect(() => {
    if (usuario?.role === "BENEFICIARIO") {
      try {
        sessionStorage.setItem("carrinho-" + usuario.id, JSON.stringify(rascunho));
      } catch {
        // Quando o navegador bloqueia o armazenamento, o carrinho segue disponível nesta página.
      }
    }
  }, [usuario, rascunho]);

  async function enviarAoServidor(caminho, campos, exigeSessao = true, sinal) {
    try {
      return await consultarApi(caminho, { campos, tokenCsrf, sinal });
    } catch (erro) {
      if (exigeSessao && erro.status === 401) expirarSessao();
      throw erro;
    }
  }

  async function entrar(campos) {
    const conta = await enviarAoServidor("entrar", campos, false);
    definirAvisoAcesso("");
    definirContaCriada(false);
    abrirSessao(conta);
    navegar(conta.role === "DOADOR" ? "/area-doador" : "/area-beneficiario");
  }

  async function cadastrar(campos, dadosPerfil) {
    await enviarAoServidor("cadastro", { ...campos, ...dadosPerfil }, false);
    definirContaCriada(true);
    navegar("/entrar");
  }

  function recarregar() {
    definirRevisao(valor => valor + 1);
  }

  async function executarAcao(acao) {
    if (processando) return;
    definirProcessando(true);
    definirMensagem("");
    try {
      await acao();
    } catch (erro) {
      if (erro.status !== 401) definirMensagem(mensagemDeErro(erro));
    } finally {
      definirProcessando(false);
    }
  }

  function sair() {
    executarAcao(async () => {
      await enviarAoServidor("sair", {});
      if (!doador) {
        try {
          sessionStorage.removeItem("carrinho-" + usuario.id);
        } catch {
          // O armazenamento pode estar bloqueado pelo navegador.
        }
      }
      definirUsuario(null);
      definirDados(null);
      definirNumeroPedido(null);
      navegar("/entrar");
    });
  }

  function editarCarrinho(transformar) {
    if (processando) return;
    definirNumeroPedido(null);
    const chave = crypto.randomUUID();
    definirRascunho(anterior => ({ items: transformar(anterior.items), key: chave }));
  }

  function alterarCarrinho(nome, delta) {
    const disponivel = dadosAtuais?.find(item => item.name === nome)?.quantity ?? 0;
    editarCarrinho(itens => {
      const registro = itens.find(item => item.name === nome);
      const quantidade = delta > 0
        ? Math.min(disponivel, 2147483647, (registro?.quantity ?? 0) + delta)
        : Math.max(1, registro.quantity + delta);
      return registro ? itens.map(item => item.name === nome ? { name: nome, quantity: quantidade } : item) : [...itens, { name: nome, quantity: quantidade }];
    });
  }

  function confirmarPedido() {
    executarAcao(async () => {
      const campos = Object.fromEntries(carrinho.map(item => [item.name, item.quantity]));
      const resultado = await enviarAoServidor("solicitacoes", { ...campos, confirmacao: rascunho.key });
      definirNumeroPedido(resultado.id);
      definirRascunho({ items: [], key: "" });
    });
  }

  return <LazyMotion features={domAnimation}><MotionConfig reducedMotion="user">
    <a className="skip-link" href="#conteudo">Pular para o conteúdo</a>
    <div className={usuario ? "shell" : "shell account-shell"}>
      {usuario && <aside className="sidebar">
        <Marca navegar={() => navegar(paginaInicial)} />
        <nav aria-label="Navegação principal">
          {navegacao.map(([destino, rotulo, Icone]) => <Botao key={destino} variant="ghost" className="nav-link" aria-label={rotulo}
            aria-current={paginaAtiva === destino ? "page" : undefined} onClick={() => navegar(destino)}>
            <Icone size={19} /><span>{rotulo}</span>{destino === "/carrinho" && totalCarrinho > 0 && <span className="draft-count" aria-hidden="true">{totalCarrinho}</span>}
          </Botao>)}
        </nav>
        <div className="sidebar-bottom">
          <div className="profile"><span className="avatar"><UserRound size={18} /></span><div><strong>{usuario.name}</strong><small>{doador ? "Doador" : "Beneficiário"}</small></div></div>
          <Botao variant="ghost" className="nav-link" disabled={processando} onClick={sair}><LogOut size={18} /> Sair</Botao>
        </div>
      </aside>}
      <div className="workarea">
        {usuario && <header className="topbar">
          <div className="topbar-title"><span className="topbar-icon"><HandHeart size={20} /></span><span>{doador ? "Área do doador" : "Área do beneficiário"}</span></div>
          <div className="topbar-actions">
            {(paginaAtiva === paginaInicial) && <AcaoCabecalho doador={doador} enviarAoServidor={enviarAoServidor} recarregar={recarregar} />}
            <Botao variant="ghost" size="icon" className="mobile-signout" disabled={processando} onClick={sair} aria-label="Sair"><LogOut size={18} /></Botao>
          </div>
        </header>}
        <main className="content" id="conteudo" tabIndex={-1}>
          {mensagem && <p role="alert" className="notice notice-error action-notice">{mensagem}</p>}
          {!tokenCsrf && <div className="loading-state">
            {erroInicializacao ? <><p role="alert">{erroInicializacao}</p><Botao onClick={iniciar}>Tentar novamente</Botao></> : <p role="status">Carregando…</p>}
          </div>}
          {tokenCsrf && <AnimatePresence mode="wait">
            <m.div key={usuario ? paginaAtiva : "acesso"} initial={reduzirMovimento ? false : { opacity: 0, y: 9 }} animate={{ opacity: 1, y: 0 }} exit={reduzirMovimento ? undefined : { opacity: 0, y: -5 }} transition={{ duration: .21, ease: [0.22, 1, 0.36, 1] }}>
              {usuario && erroRecurso && <div className="notice notice-error action-notice"><p role="alert">{erroRecurso}</p><Botao variant="outline" size="sm" onClick={recarregar}>Tentar novamente</Botao></div>}
              {usuario && !dadosAtuais && !erroRecurso && <p className="loading-state" role="status">Carregando…</p>}
              {usuario && dadosAtuais && <>
                {paginaAtiva === "/area-beneficiario" && <Catalogo estoque={nomesMateriais.flatMap(nome => dadosAtuais.filter(item => item.name === nome))} carrinho={carrinho} adicionar={alterarCarrinho} pessoa={usuario.name} processando={processando} />}
                {paginaAtiva === "/carrinho" && <Carrinho carrinho={carrinho} estoque={dadosAtuais} alterar={alterarCarrinho} processando={processando}
                  remover={nome => editarCarrinho(itens => itens.filter(item => item.name !== nome))}
                  confirmar={confirmarPedido} numeroPedido={numeroPedido} voltar={() => navegar(paginaInicial)} />}
                {paginaAtiva === "/area-doador" && <>
                  <CabecalhoPagina titulo="Meu estoque de materiais" arte={lanterna} />
                  <Suspense fallback={<p className="loading-state" role="status">Carregando…</p>}>
                    <Estoque itens={dadosAtuais} enviarAoServidor={enviarAoServidor} recarregar={recarregar} />
                  </Suspense>
                </>}
                {paginaAtiva === "/solicitacoes" && <Solicitacoes pedidos={dadosAtuais}
                  enviarAoServidor={enviarAoServidor} recarregar={recarregar} />}
                {paginaAtiva === "/minhas-solicitacoes" && <MinhasSolicitacoes pedidos={dadosAtuais}
                  enviarAoServidor={enviarAoServidor} recarregar={recarregar} />}
                {paginaAtiva === "/minhas-doacoes" && <MinhasDoacoes doacoes={dadosAtuais}
                  enviarAoServidor={enviarAoServidor} recarregar={recarregar} />}
              </>}
              {!usuario && <TelaAcesso cadastro={paginaAtiva === "/cadastro"} navegar={navegar} entrar={entrar} cadastrar={cadastrar} contaCriada={contaCriada} avisoAcesso={avisoAcesso} />}
            </m.div>
          </AnimatePresence>}
        </main>
      </div>
    </div>
  </MotionConfig></LazyMotion>;
}

createRoot(document.getElementById("root")).render(<Aplicacao />);
