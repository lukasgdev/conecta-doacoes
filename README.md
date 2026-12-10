# ConectaDoações

Projeto de Programação Orientada a Objetos do Bacharelado em Sistemas de Informação do IFAL. O ConectaDoações aproxima pessoas que precisam de materiais escolares de quem pode doá-los.

## Integrantes

- Lukas Gomes da Silva
- Allysson Matheus Paulo Ferreira
- Abel Lucas Cavalcante de Melo

## Como executar no Windows

Instale o JDK 17 ou superior, o [Node.js 24 com npm](https://nodejs.org/pt/download) e o [sqlite3](https://www.sqlite.org/download.html). Deixe os executáveis disponíveis no PATH. Para usar o WhatsApp, instale também o [Google Chrome](https://www.google.com/chrome/) no local padrão.

Para abrir o site no celular, instale o [cloudflared para Windows](https://developers.cloudflare.com/tunnel/downloads/) e deixe o executável no PATH. Com o WinGet, use `winget install --id Cloudflare.cloudflared --exact` e reabra o terminal depois da instalação.

Na raiz do projeto, execute:

```powershell
.\iniciar.cmd
```

Também é possível dar dois cliques em `iniciar.cmd`. Antes de iniciar, o script confere o JDK, o SQLite, o Node.js, o Google Chrome e o cloudflared. Se algum estiver faltando, ele pergunta se pode instalar pelo winget. Sem o JDK, o SQLite ou o Node.js, o projeto não inicia. Sem o Chrome, o WhatsApp não inicia. Sem o cloudflared, o site não abre no celular. O script instala as dependências do frontend na primeira execução e compila a interface React. Assim que o site subir, abra [localhost:8080](http://localhost:8080/) no computador. O terminal inicia o WhatsApp automaticamente quando o link HTTPS ficar pronto ou quando o túnel falhar. O mesmo link abre o site no computador e no celular. Use **Ctrl+C** para encerrar os serviços.

## Vincular e testar o WhatsApp

1. Escolha qual número vai responder pelo projeto. No celular desse número, abra o WhatsApp e vá a **Dispositivos conectados → Conectar um dispositivo**. No Android, essa opção fica no menu de três pontos. No iPhone, fica em Configurações.
2. Escaneie o QR Code exibido no terminal do computador. Aguarde a mensagem **WhatsApp conectado**.
3. De **outro número**, envie uma mensagem nova em uma conversa individual depois que o terminal indicar que o WhatsApp está conectado. Se o número corresponder a uma única conta de beneficiário disponível, o bot vincula a conversa automaticamente. Quando o vínculo automático não for possível, use **Cadastrar pelo WhatsApp**, **Cadastrar pelo site** ou **Vincular conta do site**. Para vincular manualmente uma conta existente, gere o código na área do beneficiário e envie-o ao bot em até 10 minutos.
4. Na próxima execução, o programa reaproveita a sessão em `dados-locais/whatsapp/`. Para revogar o acesso, abra **Dispositivos conectados** no celular do bot, selecione o dispositivo do teste e toque em **Desconectar**.

Se você abrir o cadastro pelo site a partir do bot, mande outra mensagem depois de concluir. Quando o WhatsApp identificar o mesmo número com ou sem o nono dígito, o vínculo também pode ser feito automaticamente. O terminal informa a causa de uma falha de vínculo sem exibir telefones.

Se o WPPConnect não conseguir sincronizar a sessão salva e exibir `Phone not connected`, o terminal pergunta **Gerar um novo QR Code? [s/N]**. Digite **s** para guardar o perfil antigo e vincular o celular na mesma janela. Pressione **Enter** para preservar a sessão e deixar o site rodando sem o bot. O banco SQLite e os rascunhos são preservados nos dois casos.

O bot só responde a mensagens novas recebidas em conversas individuais depois que a conexão estiver pronta. Mensagens anteriores à inicialização ou à reconexão são ignoradas. Após 30 minutos sem mensagens, o atendimento reinicia em silêncio e aguarda novo contato.

Se apenas o site iniciar, confira se `node --version` e `npm.cmd --version` funcionam no PowerShell, se o Chrome está instalado e se o computador tem acesso à internet. Depois de corrigir o problema, encerre o projeto e abra `iniciar.cmd` novamente. Cada instalação do GitHub cria sua própria sessão local.

Durante o cadastro pelo WhatsApp, o bot valida cada resposta antes de passar à próxima pergunta. Use **Pular** para deixar o e-mail ou o complemento em branco, **Corrigir** para mudar um dado no resumo ou **Cancelar** para descartar o rascunho. Quando o WhatsApp fornecer o número do remetente, ele aparece como telefone de contato. O sistema salva números brasileiros em formato internacional, como `+5582999999999`. A opção de receber avisos é registrada para quando o envio de notificações estiver disponível.

**Menu** volta às opções e **Sair** encerra o atendimento. Depois de 30 minutos sem mensagens, o bot volta ao menu na próxima interação. A pausa, esses comandos e o reinício do projeto preservam os rascunhos em `dados-locais/whatsapp/rascunhos/`. Ao retornar, o bot oferece retomar o cadastro ou mostra o pedido em andamento quando você escolhe **Nova solicitação**. O SQLite recebe apenas os cadastros e pedidos concluídos e confirmados. O comando **teste conecta** verifica a conexão.

Se estiver aguardando um código de vínculo, use **Voltar** para retornar ao menu, **1** para cadastrar pelo WhatsApp ou **2** para abrir o cadastro no site.

O menu inicial da conta vinculada oferece **Ver catálogo**, **Minhas solicitações**, **Nova solicitação** e **Atualizar cadastro**. Ao concluir o cadastro pelo WhatsApp, o bot já mostra esse menu. O catálogo mostra no chat os materiais disponíveis e oferece **Ver catálogo no site** ou **Mais opções** para acessar as demais ações. Em **Nova solicitação**, os materiais e **Abrir catálogo no site** têm números. Nas duas listas, quando houver mais de 10 materiais, o bot exibe os 10 primeiros e a opção **Mostrar mais** para ver o restante. Em qualquer etapa do pedido, envie **0**, **Voltar** ou **Menu** para retornar ao menu principal com o rascunho preservado. O histórico mostra o status dos pedidos da conta, inclusive os feitos pelo site. Novos pedidos começam como **Aguardando aceite**.

O túnel é público e temporário. O projeto espera pelo endereço por até quatro minutos em segundo plano e exibe o link assim que a verificação HTTPS passar. Se houver falha de conexão por QUIC, o projeto pode tentar novamente por HTTP/2 dentro do mesmo prazo. Se o endereço falhar na inicialização, o terminal informa a causa e o WhatsApp inicia mesmo assim. O bot continua atendendo cadastro, catálogo e pedidos pelo chat, e as opções que abrem o site respondem que o acesso pelo celular está indisponível. O site local continua disponível. Se o HTTPS cair depois de o bot iniciar, os links ficam temporariamente indisponíveis. Quem já tem um endereço HTTPS configurado pode informar `CONECTA_SITE_URL` antes de iniciar. O projeto verifica esse endereço pelo mesmo processo.

Para abrir o catálogo com a conta vinculada, escolha **Ver catálogo no site** no bot. O link HTTPS abre o catálogo na mesma conta e é de uso único, válido por cinco minutos. Funciona mesmo para beneficiários cadastrados pelo WhatsApp sem e-mail ou senha. Se o link expirar, peça outro pelo bot.

## Cadastro e acesso

Na tela de acesso, alterne entre **Entrar** e **Criar conta**. No cadastro, selecione primeiro a UF para ver os municípios daquele estado. A lista do IBGE está incluída no projeto e funciona offline.

O cadastro pelo site exige um e-mail único. Na tela **Entrar**, informe o e-mail e a senha para abrir a área correspondente ao seu perfil. No WhatsApp, preencher o e-mail é opcional, e o beneficiário pode usar o link temporário do bot para entrar no site. Confira o telefone ao se cadastrar pelo site, pois o titular desse número pode obter acesso pelo WhatsApp quando a conta for vinculada automaticamente.

## Estoque e solicitações

- **Doador.** Em **Estoque**, use **Adicionar material** para somar unidades ao seu saldo. Em **Solicitações**, consulte os pedidos por solicitante e abra **Ver materiais** para ver as quantidades.
- **Beneficiário.** O **Catálogo** soma as quantidades disponíveis de todos os doadores. Adicione os materiais ao **Carrinho**, ajuste as quantidades e confirme o pedido. A confirmação não reserva nem desconta unidades.

O **Estoque** mostra a data e a hora da última alteração de cada saldo. **Solicitações** mostra a data e a hora em que o pedido foi criado. As duas telas usam o horário de Fortaleza. O botão **Assumir** permite reservar todos os materiais de um pedido aberto ou escolher parte das quantidades ainda disponíveis. Se o estoque do doador for insuficiente, o site pede confirmação antes de fazer a reserva.

### Excluir materiais e solicitações

O back-end oferece uma listagem e duas exclusões. As exclusões usam `POST` com o campo `token` do formulário, como as demais rotas da API.

- **`GET /api/minhas-solicitacoes`**: lista as solicitações do beneficiário logado, da mais nova para a mais antiga. Cada pedido traz `id`, `status`, `itens` (com `material` e `quantidade`) e `podeExcluir`, que indica se o botão de excluir deve aparecer.
- **`POST /api/estoque/remover`**: o doador logado envia `material` para remover esse material do próprio estoque.
- **`POST /api/solicitacoes/excluir`**: o beneficiário logado envia `id` para excluir a própria solicitação. Só é possível excluir pedidos com status **Aguardando aceite** e sem nenhum aceite de doador.

Em caso de erro, as rotas respondem `400` com a mensagem em `error`.

### Testar os avisos de aceite

1. Com o WhatsApp do projeto conectado, entre no site como beneficiário. Abra **WhatsApp → Receber avisos de aceite pelo WhatsApp**.
2. Clique em **Enviar código** e confirme no site o código recebido no número do cadastro. Pode ser um número que nunca conversou com o bot.
3. Crie um pedido e aceite pelo menos um dos materiais em outra conta, de doador. O aviso lista as quantidades reservadas e informa se ainda faltam materiais.

Quem já autorizou os avisos no bot pode continuar usando essa preferência. O beneficiário pode desativá-la pelo site ou pelo menu **Atualizar cadastro** do bot. Se o WhatsApp desconectar antes do envio de um aviso, o pedido continua reservado e o aviso aguarda a reconexão.

## Banco local

O site e o chatbot usam `dados-locais/conecta-doacoes.sqlite`. O Java cria o arquivo e as tabelas na primeira execução. Ao abrir um banco antigo, aplica internamente as migrações de e-mail opcional e de status das solicitações, preservando contas, estoque, solicitações e vínculos com o WhatsApp.

Para começar com um banco vazio, encerre o projeto, apague apenas `dados-locais/conecta-doacoes.sqlite` e inicie novamente. A sessão e os rascunhos do chatbot ficam em `dados-locais/whatsapp/`. No site, o carrinho fica na aba do beneficiário até a confirmação do pedido ou a saída da conta.

Se seu banco foi criado antes da inclusão de data e hora no Estoque e nas Solicitações, encerre o projeto e renomeie `dados-locais/conecta-doacoes.sqlite` para guardar uma cópia. Na próxima execução, o Java cria um banco vazio com as novas colunas.

## Camadas e padrões

- **View.** O Java serve a interface React de `frontend/`, recebe os dados e controla a sessão local.
- **VO.** Transporta os campos de cadastro, acesso e estoque.
- **BO.** Valida os dados, protege a senha, confere as credenciais e valida os materiais e as quantidades. `Usuario` é abstrata e declara `tipo()` e `areaInicial()`. `Conta`, também abstrata, acrescenta o endereço e o hash da senha. `Doador` e `Beneficiario` herdam de `Conta` e sobrescrevem esses métodos, e o site usa `areaInicial()` para abrir a área de cada perfil.
- **DAO.** Grava contas, saldos por doador e itens de pedidos confirmados. Consulta os materiais disponíveis e as solicitações com os nomes dos respectivos titulares. Os BOs dependem das interfaces `ContaDAO`, `EstoqueDAO` e `SolicitacaoDAO`, e a View acessa os dados somente pelos BOs.

**Strategy.** O BO usa a interface `ProtecaoSenha`. A implementação usa PBKDF2 com HMAC-SHA256 e um sal aleatório por conta, com as APIs do JDK.

**Factory Method.** `Conta.criar` recebe o `TipoConta` e devolve um `Doador` ou um `Beneficiario`. O BO e o DAO criam contas por esse método sem conhecer as subclasses.

**Adapter.** `AdaptadorSqlite` executa as instruções por meio do programa `sqlite3`. O DAO mapeia os dados e delega ao adaptador a comunicação com o processo.

## Testes

Para rodar os testes de cadastro, catálogo, pedidos e perfil, execute na raiz do projeto.

```powershell
.\iniciar.cmd testar
```

Os testes unitários usam JUnit 5 (`lib/junit-platform-console-standalone-1.11.4.jar`) e ficam em `test/bo` e `test/dao`. Eles cobrem as regras de `ContaBO`, `EstoqueDoadorBO` e `SolicitacaoBO` e os métodos de `ContaSqliteDAO`, `EstoqueDoadorDAO` e `PainelDoacoesDAO`, cada teste com um SQLite temporário próprio. Os testes em `test/` testam o site e o bot de ponta a ponta. Os testes do chat simulam as mensagens sem abrir uma sessão do WhatsApp.

Para verificar o fluxo pela interface, abra duas sessões de navegador, uma para cada perfil. Adicione um material ao estoque do doador e confira a quantidade no catálogo do beneficiário. Confirme um pedido pelo carrinho e abra **Solicitações** na sessão do doador para conferir o solicitante e os itens.
