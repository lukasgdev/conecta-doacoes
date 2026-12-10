# ConectaDoações

Projeto da disciplina de **Programação Orientada a Objetos** do Bacharelado em Sistemas de Informação do **IFAL**. O **ConectaDoações** aproxima pessoas que precisam de materiais escolares (**beneficiários**) de pessoas que podem doá-los (**doadores**), com acesso integrado via **interface web** e **chatbot no WhatsApp**.

## Integrantes

- Abel Lucas Cavalcante de Melo
- Allysson Matheus Paulo Ferreira
- Lukas Gomes da Silva

## Tecnologias utilizadas

- **Back-end:** Java (JDK 21, compatível com JDK 17+) com servidor HTTP nativo (`com.sun.net.httpserver.HttpServer`).
- **Front-end:** React + Vite executado via Node.js 24 (`npm`).
- **Banco de dados:** SQLite (`sqlite3`) local com criação e migração automática de tabelas.
- **Chatbot WhatsApp:** Node.js + WPPConnect + Google Chrome.
- **Acesso pelo celular:** Túnel HTTPS temporário via `cloudflared` (ou endereço fixo via variável `CONECTA_SITE_URL`).
- **Testes automatizados:** JUnit 5 (`lib/junit-platform-console-standalone-1.11.4.jar`), testes Java ponta a ponta e suíte simulada do chatbot.

---

## Como executar no Windows

### Pré-requisitos

Instale o **JDK 21** (ou JDK 17+), o **[Node.js 24 com npm](https://nodejs.org/pt/download)** e o **[sqlite3](https://www.sqlite.org/download.html)**, deixando os executáveis disponíveis no `PATH`.

- Para usar o **WhatsApp**, instale também o **[Google Chrome](https://www.google.com/chrome/)** no local padrão.
- Para abrir o site no **celular**, instale o **[cloudflared para Windows](https://developers.cloudflare.com/tunnel/downloads/)** e deixe o executável no `PATH`. Pelo WinGet:

```powershell
winget install --id Cloudflare.cloudflared --exact
```

*(Se instalar alguma ferramenta durante o processo e o terminal não reconhecer o comando, feche e reabra o terminal.)*

### Inicialização

Na raiz do projeto, execute no PowerShell (ou dê dois cliques em `iniciar.cmd`):

```powershell
.\iniciar.cmd
```

O script `iniciar.cmd` prepara o ambiente automaticamente:

1. Confere se JDK 21, SQLite, Node.js 24, Google Chrome e `cloudflared` estão instalados. Se algum faltar, pergunta se pode instalar pelo `winget`.
   - Sem **JDK**, **SQLite** ou **Node.js**, o projeto não inicia.
   - Sem **Chrome**, o WhatsApp não inicia (o site local continua funcionando).
   - Sem **cloudflared**, o site não abre no celular (o site local e o chat continuam funcionando).
2. Limpa a pasta `compilacao`, instala as dependências do `frontend/` na primeira execução, compila a interface React e compila o código Java. Em caso de erro, pausa a janela para leitura da mensagem.
3. Sobe o servidor local em **[http://localhost:8080](http://localhost:8080/)**.
4. Inicia o túnel HTTPS em segundo plano (aguardando até 4 minutos, com fallback automático de QUIC para HTTP/2) e inicia o WhatsApp assim que o link HTTPS ficar pronto — ou mesmo quando o túnel falhar.
5. Quem já possui um endereço HTTPS configurado pode definir `CONECTA_SITE_URL` antes de iniciar; o projeto valida esse endereço pelo mesmo processo.

Use **Ctrl+C** no terminal para encerrar todos os serviços.

---

## Roteiro de uso e avaliação pelo site

> **Dica para demonstração:** abra duas sessões de navegador ao mesmo tempo (uma janela normal para o **Doador** e uma janela anônima para o **Beneficiário**) para acompanhar todo o fluxo em tempo real.

### 1. Cadastro e acesso

1. Acesse [http://localhost:8080](http://localhost:8080/) e alterne entre **Entrar** e **Criar conta**.
2. No cadastro, selecione primeiro a **UF** para carregar os municípios daquele estado. A base de municípios do IBGE está incluída no projeto e funciona totalmente offline.
3. Crie uma conta com perfil **Doador** e outra com perfil **Beneficiário**:
   - O cadastro pelo site exige um **e-mail único**.
   - No WhatsApp, preencher o e-mail é opcional, e o beneficiário pode entrar no site usando o link temporário enviado pelo bot.
   - Confira o telefone no cadastro do site (salvo em formato internacional, como `+5582999999999`), pois o titular desse número pode obter acesso pelo WhatsApp via vínculo automático.
4. Na tela **Entrar**, informe e-mail e senha. O sistema abre automaticamente a área inicial correspondente ao perfil logado.

### 2. Estoque do doador

1. Logado como **Doador**, abra a aba **Estoque**.
2. Use **Adicionar material** para somar unidades ao seu saldo.
3. Cada saldo exibe a data e a hora da última alteração (horário de Fortaleza).
4. Também é possível remover um material cadastrado do próprio estoque.

### 3. Catálogo, carrinho e solicitações do beneficiário

1. Logado como **Beneficiário**, abra o **Catálogo**, que exibe a soma das quantidades disponíveis de todos os doadores.
2. Adicione os materiais desejados ao **Carrinho**, ajuste as quantidades e confirme o pedido.
   - Os itens do carrinho permanecem no navegador até a confirmação do pedido ou a saída da conta.
   - A confirmação cria a solicitação com status **Aguardando aceite** sem descontar unidades do estoque até que um doador assuma o pedido.
3. Em **Minhas solicitações**, o beneficiário consulta seus pedidos (do mais novo para o mais antigo) e pode excluir solicitações que ainda estejam com status **Aguardando aceite** e sem nenhum aceite de doador.

### 4. Assumir solicitações e regras de aceite

1. Na área do **Doador**, abra **Solicitações** para visualizar os pedidos por solicitante, com data e hora de criação (horário de Fortaleza) e indicador de proximidade calculado offline (por estado, município e bairro).
2. Abra **Ver materiais** para conferir os itens e quantidades pendentes.
3. Clique em **Assumir** para reservar os materiais:
   - **Aceite total:** reserva todos os itens de uma solicitação aberta. Em disputas simultâneas em pedido aberto, o aceite total tem prioridade sobre o parcial.
   - **Aceite parcial:** permite selecionar parte das quantidades ainda disponíveis. Depois que um aceite parcial é estabelecido, novos aceites totais ficam bloqueados para aquele pedido, permitindo apenas aceites parciais complementares.
   - **Validação de estoque:** se o saldo do doador for insuficiente para cobrir a reserva solicitada, o site exibe um aviso e pede confirmação explícita antes de concluir a reserva.

---

## Vincular e testar o WhatsApp

### 1. Conectar o número do bot

1. Escolha o celular/número que vai responder pelo projeto.
2. No WhatsApp desse celular, acesse **Dispositivos conectados → Conectar um dispositivo** (no Android, pelo menu de três pontos; no iPhone, em **Configurações**).
3. Escaneie o **QR Code** exibido no terminal do computador e aguarde a mensagem **WhatsApp conectado**.
4. Nas execuções seguintes, a sessão salva em `dados-locais/whatsapp/` é reaproveitada automaticamente. Para revogar o acesso, remova o dispositivo em **Dispositivos conectados** no celular.

### 2. Interagir como beneficiário (de outro número)

1. Usando **outro número**, envie uma mensagem nova em conversa individual depois que o terminal exibir **WhatsApp conectado** (mensagens anteriores à inicialização ou reconexão são ignoradas).
2. **Vínculo da conta:**
   - Se o número corresponder a uma única conta de beneficiário disponível (inclusive com ou sem o nono dígito), o bot vincula a conversa automaticamente.
   - Caso contrário, oferece **Cadastrar pelo WhatsApp**, **Cadastrar pelo site** ou **Vincular conta do site**.
   - Para vínculo manual, gere o código na área do beneficiário no site e envie-o no chat em até 10 minutos. Enquanto aguarda o código, o usuário pode enviar **Voltar** (menu), **1** (cadastrar pelo WhatsApp) ou **2** (abrir cadastro no site).
   - Se concluir o cadastro pelo site aberto a partir do bot, envie outra mensagem no chat para prosseguir. O terminal informa a causa de falhas de vínculo sem expor números de telefone.
3. **Cadastro e comandos úteis no chat:**
   - Durante o cadastro pelo WhatsApp, o bot valida cada resposta antes de avançar.
   - Use **Pular** para deixar e-mail ou complemento em branco, **Corrigir** para alterar um dado no resumo e **Cancelar** para descartar o rascunho.
   - Use **Menu** para voltar às opções, **Sair** para encerrar o atendimento e **teste conecta** para verificar a conexão.
   - Após 30 minutos sem mensagens, o atendimento reinicia em silêncio e retorna ao menu na próxima interação.
   - Pausas, comandos de saída e reinícios do projeto preservam rascunhos em `dados-locais/whatsapp/rascunhos/`. Apenas cadastros e pedidos confirmados são gravados no SQLite.
4. **Menu principal da conta vinculada:**
   - Ao concluir o cadastro ou vincular a conta, o bot exibe: **Ver catálogo**, **Minhas solicitações**, **Nova solicitação** e **Atualizar cadastro**.
   - **Ver catálogo** e **Nova solicitação** exibem até 10 materiais por página, com a opção **Mostrar mais** quando houver itens adicionais. Em qualquer etapa de **Nova solicitação**, envie **0**, **Voltar** ou **Menu** para voltar preservando o rascunho.
   - **Minhas solicitações** exibe o histórico e o status dos pedidos da conta, inclusive os feitos pelo site.
   - **Ver catálogo no site** gera um link HTTPS de uso único válido por 5 minutos que abre o catálogo já autenticado (mesmo para beneficiários sem e-mail/senha). Se o túnel HTTPS não estiver disponível, o bot informa que o acesso pelo celular está indisponível e continua atendendo normalmente pelo chat.

### 3. Testar os avisos de aceite pelo WhatsApp

1. Com o WhatsApp do projeto conectado, entre no site como **Beneficiário** e abra **WhatsApp → Receber avisos de aceite pelo WhatsApp**.
2. Clique em **Enviar código** e confirme no site o código recebido no número cadastrado (funciona mesmo para números que nunca conversaram com o bot).
3. Crie um pedido e aceite pelo menos um material usando uma conta de **Doador**.
4. O beneficiário recebe automaticamente no WhatsApp o resumo das quantidades reservadas e a indicação de eventuais materiais ainda pendentes.
   - Quem já autorizou avisos durante o cadastro no bot continua recebendo normalmente, podendo desativar a opção pelo site ou em **Atualizar cadastro** no chat.
   - Se o WhatsApp desconectar antes do envio, a reserva permanece salva e o aviso aguarda a reconexão.

### 4. Solução de problemas do WhatsApp

- **Erro `Phone not connected`:** o terminal pergunta `Gerar um novo QR Code? [s/N]`. Digite **s** para arquivar o perfil antigo e escanear um novo QR Code na mesma janela, ou pressione **Enter** para manter a sessão atual e deixar apenas o site ativo. O SQLite e os rascunhos são preservados nos dois casos.
- **Somente o site iniciou:** confirme se `node --version` e `npm.cmd --version` funcionam no PowerShell, se o Google Chrome está instalado e se há conexão com a internet. Corrija, encerre o terminal e rode `.\iniciar.cmd` novamente.

---

## Rotas da API de listagem e exclusão

As rotas `POST` exigem o campo `token` do formulário, seguindo o mesmo padrão de proteção CSRF das demais rotas da API. Sem login, respondem `401`; com perfil inadequado, respondem `403`. Mensagens de erro são retornadas no campo `error`.

| Rota | Perfil | Parâmetros enviados | Resposta |
| :--- | :--- | :--- | :--- |
| `GET /api/minhas-solicitacoes` | Beneficiário | Nenhum | Lista de pedidos do mais novo para o mais antigo com `id`, `status`, `itens` (`material` e `quantidade`) e `podeExcluir` (`true` apenas quando o pedido está em **Aguardando aceite** e sem aceites). |
| `POST /api/solicitacoes/excluir` | Beneficiário | `id`, `token` | `200` quando exclui a própria solicitação elegível; `400` quando o pedido não pode ser excluído. |
| `POST /api/estoque/remover` | Doador | `material`, `token` | `200` quando remove o material do estoque do doador; `400` quando o material não existe no estoque. |

---

## Banco de dados local

- O site e o chatbot compartilham o banco SQLite em `dados-locais/conecta-doacoes.sqlite`.
- O Java cria o arquivo e todas as tabelas automaticamente na primeira execução.
- Ao abrir bases existentes, o `BancoLocal` aplica migrações internas de forma automática (como e-mail opcional e status/aceites das solicitações), preservando contas, estoques, solicitações e vínculos do WhatsApp.
- Para começar com um banco limpo, encerre o servidor, apague apenas `dados-locais/conecta-doacoes.sqlite` e execute `.\iniciar.cmd` novamente.
- A sessão e os rascunhos do chatbot ficam separados em `dados-locais/whatsapp/`.
- Caso possua um banco criado antes da inclusão de data e hora em Estoque e Solicitações, encerre o projeto, renomeie `dados-locais/conecta-doacoes.sqlite` como backup e reinicie para recriar o banco com as novas colunas.

---

## Arquitetura, padrões de projeto e critérios de POO

### Camadas do sistema

- **`view`:** Servidor HTTP em Java (`ServidorLocal`, `ContaWeb`, `ContaWhatsApp`) que entrega a interface React de `frontend/`, gerencia sessões/tokens e acessa os dados exclusivamente por meio dos BOs.
- **`vo`:** *Value Objects* imutáveis (`record`) que transportam dados de cadastro, acesso, estoque, solicitações e aceites (`AceiteVO`).
- **`bo`:** Regras de negócio, validações, proteção de senhas, cálculo offline de proximidade (`CalculadoraProximidade`) e arbitragem de aceites (`AceiteBO`, `PoliticaPrioridadeSimultanea`). `Usuario` (abstrata) define `tipo()` e `areaInicial()`; `Conta` (abstrata) adiciona endereço e hash de senha; `Doador` e `Beneficiario` herdam de `Conta` e sobrescrevem esses métodos.
- **`dao`:** Persistência transacional em SQLite (`BancoLocal`, `AdaptadorSqlite`, `ContaSqliteDAO`, `EstoqueDoadorDAO`, `PainelDoacoesDAO`, `AceiteDAO`), respeitando as interfaces `ContaDAO`, `EstoqueDAO` e `SolicitacaoDAO`.

### Padrões de projeto aplicados

- **Strategy:**
  - `ProtecaoSenha` desacopla a estratégia de hash de senhas, implementada com PBKDF2 + HMAC-SHA256 e sal aleatório por conta usando APIs nativas do JDK.
  - `PoliticaAceite` desacopla a estratégia de arbitragem de disputas, implementada por `PoliticaPrioridadeSimultanea` (`TOTAL > PARCIAL` apenas em disputas simultâneas de solicitações abertas e bloqueio de `TOTAL` após aceite `PARCIAL`).
- **Factory Method:** `Conta.criar` recebe o `TipoConta` e retorna a instância correta de `Doador` ou `Beneficiario`, evitando que BO e DAO conheçam diretamente as subclasses concretas.
- **DAO (Data Access Object):** Separa a lógica de negócio da persistência SQLite por meio de interfaces (`ContaDAO`, `EstoqueDAO`, `SolicitacaoDAO`) e implementações dedicadas.
- **Adapter:** `AdaptadorSqlite` encapsula a comunicação com o executável `sqlite3`, permitindo que os DAOs trabalhem com operações de banco sem lidar diretamente com o processo externo.

### Mapeamento dos critérios de avaliação

| Critério | Peso da seção | Onde está no código |
| :--- | :---: | :--- |
| **Classes abstratas, concretas e interfaces** | 35% | `Usuario` e `Conta` são abstratas; `Doador` e `Beneficiario` são concretas; interfaces `ContaDAO`, `EstoqueDAO`, `SolicitacaoDAO`, `PoliticaAceite` e `ProtecaoSenha`. |
| **Encapsulamento** | 35% | Atributos `private final` no domínio; `VO`s modelados como `record` imutáveis. |
| **Construtores** | 35% | BOs e DAOs recebem dependências via construtor; `Conta.criar` instancia a subclasse correspondente. |
| **Herança** | 35% | `Doador` e `Beneficiario` herdam de `Conta`, que herda de `Usuario`. |
| **Polimorfismo** | 35% | `tipo()` e `areaInicial()` são sobrescritos em cada subclasse e usados no login para abrir a área correta. |
| **Camadas View, BO, VO e DAO** | 20% | Pacotes `view`, `bo`, `vo` e `dao`; a `view` acessa dados somente pelos BOs. |
| **Dois ou mais padrões de projeto** | 20% | Strategy, DAO, Factory Method e Adapter (descritos acima). |
| **Testes unitários de BO e DAO** | 25% | 49 testes JUnit 5 em `test/bo` e `test/dao`. |
| **Exceções personalizadas** | 25% | 9 exceções próprias (como `ExcecaoItemInvalido` e `ExcecaoSolicitacaoNaoExcluida`), sem `catch (Throwable)`. |
| **CRUD completo** | 20% | `INSERT`, `SELECT`, `UPDATE` e `DELETE` (incluindo remover material do estoque e excluir solicitação). |
| **Collections** | 20% | `List`, `Map`, `Set`, `ArrayList`, `HashMap`, `LinkedHashMap` e `TreeMap`. |

---

## Testes automatizados

Para executar toda a suíte de testes na raiz do projeto, rode:

```powershell
.\iniciar.cmd testar
```

O modo `testar` limpa a pasta `compilacao`, verifica o JAR do JUnit 5 em `lib/junit-platform-console-standalone-1.11.4.jar` e executa **89 testes automatizados**:

- **49 testes unitários (JUnit 5)** em `test/bo` e `test/dao`, cobrindo `ContaBO`, `EstoqueDoadorBO`, `SolicitacaoBO`, `ContaSqliteDAO`, `EstoqueDoadorDAO` e `PainelDoacoesDAO`, cada um com um banco SQLite temporário isolado.
- **4 testes Java de ponta a ponta** em `test/`, validando os fluxos completos do site e do servidor.
- **36 testes do chatbot**, simulando mensagens, rascunhos e estados de conversa sem necessidade de abrir uma sessão real do WhatsApp.