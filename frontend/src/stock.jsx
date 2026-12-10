import { useState } from "react";
import { CalendarDays, Check, CheckCircle2, ListFilter, Minus } from "lucide-react";
import { Checkbox, Popover } from "radix-ui";
import { Day, DayPicker, useDayPicker } from "react-day-picker";
import { ptBR } from "react-day-picker/locale";
import "react-day-picker/style.css";
import { Botao } from "./components/ui/button";
import { Cartao } from "./components/ui/card";
import { Entrada } from "./components/ui/input";
import ConfirmarRemocao from "./confirmacao";

const fusoHorario = "America/Fortaleza";
const formatoData = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeZone: fusoHorario });
const formatoHora = new Intl.DateTimeFormat("pt-BR", { timeStyle: "short", timeZone: fusoHorario });
const formatoChaveDataEstoque = new Intl.DateTimeFormat("sv-SE", { dateStyle: "short", timeZone: fusoHorario });
const formatoDataCalendario = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short" });
const colunas = [["name", "Descrição"], ["quantity", "Quantidade"], ["date", "Data"], ["time", "Hora"]];
const normalizar = valor => String(valor).normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();

function chaveCalendario(dia) {
  if (!dia) return "";
  const [data, mes, ano] = formatoDataCalendario.format(dia).split("/");
  return [ano, mes, data].join("-");
}

function PainelFiltro({ rotulo, ativo, icone: Icone = ListFilter, children: conteudo }) {
  return <Popover.Root>
    <Popover.Trigger asChild>
      <button type="button" className="filter-trigger" data-filtered={ativo} aria-label={"Filtrar por " + rotulo.toLowerCase()}>
        {rotulo}<Icone size={15} aria-hidden="true" />
        {ativo && <span className="sr-only"> (filtro aplicado)</span>}
      </button>
    </Popover.Trigger>
    <Popover.Portal>
      <Popover.Content className="stock-filter" aria-label={"Filtrar por " + rotulo.toLowerCase()} align="start" sideOffset={8} collisionPadding={10}>
        {conteudo}
      </Popover.Content>
    </Popover.Portal>
  </Popover.Root>;
}

function OpcaoFiltro({ rotulo, marcado, aoAlterar }) {
  return <label className="filter-option">
    <Checkbox.Root className="filter-checkbox" checked={marcado} onCheckedChange={aoAlterar}>
      <Checkbox.Indicator>{marcado === "indeterminate" ? <Minus size={13} /> : <Check size={13} />}</Checkbox.Indicator>
    </Checkbox.Root>
    {rotulo}
  </label>;
}

function FiltroValores({ rotulo, opcoes, selecionados, aoAlterar }) {
  const [busca, definirBusca] = useState("");
  const visiveis = opcoes.filter(valor => normalizar(valor).includes(normalizar(busca.trim())));
  const todos = opcoes.length > 0 && selecionados.length === opcoes.length;
  return <>
    <p className="filter-title">{rotulo}</p>
    <Entrada value={busca} onChange={evento => definirBusca(evento.target.value)} placeholder="Pesquisar valores" aria-label={"Pesquisar em " + rotulo.toLowerCase()} />
    <OpcaoFiltro rotulo="Selecionar todos" marcado={todos || (selecionados.length > 0 && "indeterminate")} aoAlterar={() => aoAlterar(todos ? [] : opcoes)} />
    <div className="filter-options">
      {visiveis.map(valor => <OpcaoFiltro key={valor} rotulo={valor} marcado={selecionados.includes(valor)}
        aoAlterar={marcado => aoAlterar(marcado ? [...selecionados, valor] : selecionados.filter(item => item !== valor))} />)}
      {visiveis.length === 0 && <p className="filter-empty" role="status">Nenhum valor encontrado.</p>}
    </div>
    <div className="filter-footer">
      <span aria-live="polite">{selecionados.length} {selecionados.length === 1 ? "selecionado" : "selecionados"}</span>
      <Botao variant="ghost" size="sm" onClick={() => aoAlterar([])} disabled={!selecionados.length}>Limpar</Botao>
    </div>
  </>;
}

function DiaCalendarioEstoque({ day: dia, style: estilo, ...propriedades }) {
  const { selected: selecionados } = useDayPicker();
  const inicio = selecionados?.from;
  const primeiroDia = inicio && chaveCalendario(inicio).slice(0, 7) === dia.dateMonthId ? inicio.getDate() : 1;
  const atraso = Math.abs(dia.date.getDate() - primeiroDia) * 12;
  return <Day {...propriedades} day={dia} style={{ ...estilo, "--stock-day-delay": `${atraso}ms` }} />;
}

function FiltroData({ periodo, aoAlterar, mesInicial }) {
  const [animarPeriodo, definirAnimarPeriodo] = useState(false);
  const [fimPrevia, definirFimPrevia] = useState("");
  const inicio = chaveCalendario(periodo?.from);
  const previa = inicio && !periodo?.to && fimPrevia;

  function selecionarPeriodo(proximo) {
    definirFimPrevia("");
    definirAnimarPeriodo(Boolean(proximo?.to));
    aoAlterar(proximo);
  }

  function preverDia(dia) {
    if (inicio && !periodo.to) definirFimPrevia(chaveCalendario(dia));
  }

  function naPrevia(dia) {
    if (!previa) return false;
    const data = chaveCalendario(dia);
    return data > inicio && data <= fimPrevia || data < inicio && data >= fimPrevia;
  }

  const textoPeriodo = periodo?.to
    ? formatoDataCalendario.format(periodo.from) + " – " + formatoDataCalendario.format(periodo.to)
    : periodo?.from ? "Selecione a data final." : "Selecione a data inicial.";
  return <>
    <p className="filter-title">Período da atualização</p>
    <div onMouseLeave={() => definirFimPrevia("")} onBlur={evento => {
      if (!evento.currentTarget.contains(evento.relatedTarget)) definirFimPrevia("");
    }}>
      <DayPicker mode="range" resetOnSelect selected={periodo} onSelect={selecionarPeriodo} locale={ptBR}
        onDayMouseEnter={preverDia} onDayFocus={preverDia} onMonthChange={() => definirFimPrevia("")}
        modifiers={{ previa: naPrevia }} modifiersClassNames={{ previa: "stock-range-preview" }}
        components={{ Day: DiaCalendarioEstoque }} className={animarPeriodo ? "stock-range-selected" : undefined}
        defaultMonth={periodo?.from || mesInicial} />
    </div>
    <div className="filter-footer">
      <span aria-live="polite">{textoPeriodo}</span>
      <Botao variant="ghost" size="sm" onClick={() => selecionarPeriodo(undefined)} disabled={!periodo}>Limpar</Botao>
    </div>
  </>;
}

export default function Estoque({ itens, enviarAoServidor, recarregar }) {
  const [aviso, definirAviso] = useState("");
  const [filtros, definirFiltros] = useState({ name: [], quantity: [], time: [] });
  const [periodo, definirPeriodo] = useState();
  const linhas = itens.map(item => {
    const instante = item.updatedAt ? new Date(item.updatedAt) : null;
    return { ...item, instante, date: instante ? formatoChaveDataEstoque.format(instante) : "", time: instante ? formatoHora.format(instante) : "—" };
  });
  const inicio = chaveCalendario(periodo?.from);
  const fim = chaveCalendario(periodo?.to);
  const linhasFiltradas = linhas.filter(linha => (
    Object.entries(filtros).every(([chave, selecao]) => !selecao.length || selecao.includes(linha[chave]))
    && (!fim || (linha.date >= inicio && linha.date <= fim))
  ));
  const dataMaisRecente = linhas.map(linha => linha.date).sort().at(-1);
  const mesInicial = dataMaisRecente ? new Date(dataMaisRecente + "T12:00:00") : undefined;

  async function remover(nome) {
    await enviarAoServidor("estoque/remover", { material: nome });
    definirAviso(`${nome}: material removido do estoque.`);
    recarregar();
  }

  return <>
  {aviso && <p className="notice action-notice" role="status"><CheckCircle2 size={20} /> {aviso}</p>}
  <Cartao className="surface stock-panel">
    <div className="table-wrap"><table>
      <caption className="sr-only">Estoque de materiais. Data e hora da última atualização no horário de Fortaleza.</caption>
      <thead><tr>{colunas.map(([chave, rotulo]) => <th scope="col" key={chave}>
        {chave === "date" ? <PainelFiltro rotulo={rotulo} icone={CalendarDays} ativo={Boolean(fim)}>
          <FiltroData periodo={periodo} aoAlterar={definirPeriodo} mesInicial={mesInicial} />
        </PainelFiltro> : <PainelFiltro rotulo={rotulo} ativo={filtros[chave].length > 0}>
          <FiltroValores rotulo={rotulo} opcoes={[...new Set(linhas.map(linha => linha[chave]))].sort((primeiro, segundo) => String(primeiro).localeCompare(String(segundo), "pt-BR", { numeric: true }))}
            selecionados={filtros[chave]} aoAlterar={selecao => definirFiltros(atual => ({ ...atual, [chave]: selecao }))} />
        </PainelFiltro>}
      </th>)}<th scope="col" className="stock-action">Ação</th></tr></thead>
      <tbody>{linhasFiltradas.length ? linhasFiltradas.map(({ name: nome, quantity: quantidade, updatedAt: atualizadoEm, instante, time: hora }) => <tr key={nome}>
        <td><strong>{nome}</strong></td><td>{quantidade} un.</td>
        <td>{instante ? <time dateTime={atualizadoEm}>{formatoData.format(instante)}</time> : "—"}</td>
        <td>{instante ? <time dateTime={atualizadoEm}>{hora}</time> : hora}</td>
        <td className="stock-action">
          <ConfirmarRemocao rotulo={`Remover ${nome.toLowerCase()} do estoque`} acao="Remover" titulo={`Remover ${nome.toLowerCase()}`}
            descricao={`As ${quantidade} un. de ${nome.toLowerCase()} sairão do seu estoque.`}
            textoConfirmar="Remover material" confirmar={() => remover(nome)} />
        </td>
      </tr>) : <tr><td colSpan={5}>{linhas.length ? "Nenhum material corresponde aos filtros." : "Nenhum material no estoque."}</td></tr>}</tbody>
    </table></div>
  </Cartao>
  </>;
}
