# ConectaDoações

Projeto de Programação Orientada a Objetos do Bacharelado em Sistemas de Informação do IFAL. O ConectaDoações aproxima pessoas que precisam de materiais escolares de quem pode doá-los.

## Integrantes

- Lukas Gomes da Silva
- Allysson Matheus Paulo Ferreira
- Abel Lucas Cavalcante de Melo

## Como executar no Windows

Instale o JDK 17 ou superior e deixe o executável [sqlite3](https://www.sqlite.org/download.html) disponível no PATH. Para usar também o WhatsApp, instale o [Node.js 24 LTS com npm](https://nodejs.org/pt/download) e o [Google Chrome](https://www.google.com/chrome/) no computador. Use a instalação padrão do Chrome para que o WPPConnect encontre o navegador.

Para abrir o site no celular, instale o [cloudflared para Windows](https://developers.cloudflare.com/tunnel/downloads/) e deixe o executável no PATH. Com o WinGet, use `winget install --id Cloudflare.cloudflared --exact` e reabra o terminal depois da instalação.

Na raiz do projeto, execute:

```powershell
.\iniciar.cmd
```

Também é possível dar dois cliques em `iniciar.cmd`. O script inicia o site, o WhatsApp e o túnel HTTPS. Abra a URL `trycloudflare.com` que aparece no terminal tanto no computador quanto no celular. No computador, [localhost:8080](http://localhost:8080/) também está disponível. Na primeira execução, o npm baixa as dependências do bot enquanto o site já pode ser usado. Use **Ctrl+C** para encerrar os serviços.

## Vincular e testar o WhatsApp

1. Escolha qual número vai responder pelo projeto. No celular desse número, abra o WhatsApp e vá a **Dispositivos conectados → Conectar um dispositivo**. No Android, essa opção fica no menu de três pontos. No iPhone, fica em Configurações.
2. Escaneie o QR Code exibido no terminal do computador. Aguarde a mensagem **WhatsApp conectado**.
3. De **outro número**, envie uma mensagem nova em uma conversa individual depois que o terminal indicar que o WhatsApp está conectado. Escolha **Cadastrar pelo WhatsApp**, **Cadastrar pelo site** ou **Vincular conta do site**. Para vincular uma conta existente, entre na área do beneficiário no site, gere o código e envie-o ao bot em até 10 minutos.
4. Na próxima execução, o programa reaproveita a sessão em `dados-locais/whatsapp/`. Para revogar o acesso, abra **Dispositivos conectados** no celular do bot, selecione o dispositivo do teste e toque em **Desconectar**. Ao iniciar novamente, aparecerá um novo QR Code.

Se apenas o site iniciar, confira se `node --version` e `npm.cmd --version` funcionam no PowerShell, se o Chrome está instalado e se o computador tem acesso à internet. Depois de corrigir o problema, encerre o projeto e abra `iniciar.cmd` novamente. Cada instalação do GitHub cria sua própria sessão local.

Durante o cadastro pelo WhatsApp, o bot valida cada resposta antes de passar à próxima pergunta. Use **Pular** para deixar o e-mail ou o complemento em branco, **Corrigir** para mudar um dado no resumo ou **Cancelar** para descartar o rascunho. Quando o WhatsApp fornecer o número do remetente, ele aparece como telefone de contato. As contas criadas pelo chat ficam com a senha do site pendente. A opção de receber avisos é registrada para quando o envio de notificações estiver disponível.

**Menu** volta às opções e **Sair** encerra o atendimento. Depois de 30 minutos sem mensagens, o bot volta ao menu na próxima interação. A pausa, esses comandos e o reinício do projeto preservam os rascunhos em `dados-locais/whatsapp/rascunhos/`. Ao retornar, o bot oferece retomar o cadastro ou mostra o pedido em andamento quando você escolhe **Nova solicitação**. O SQLite recebe apenas os cadastros e pedidos concluídos e confirmados. O comando **teste conecta** verifica a conexão.

Se estiver aguardando um código de vínculo, use **Voltar** para retornar ao menu, **1** para cadastrar pelo WhatsApp ou **2** para abrir o cadastro no site.

O menu inicial da conta vinculada oferece **Ver catálogo**, **Minhas solicitações**, **Nova solicitação** e **Atualizar cadastro**. O catálogo mostra no chat até cinco materiais com maior saldo e oferece **Ver catálogo no site** ou **Mais opções** para acessar as demais ações. Em **Nova solicitação**, os materiais, **Outros materiais** e **Abrir catálogo no site** têm números. Em qualquer etapa do pedido, envie **0**, **Voltar** ou **Menu** para retornar ao menu principal com o rascunho preservado. O histórico mostra os pedidos da conta, inclusive os feitos pelo site, com o status **Aguardando aceite**.

O bot usa automaticamente a URL HTTPS nos links. O túnel é público e temporário. Ao reiniciar, use o endereço novo que aparece no terminal. Se o túnel falhar, o site no computador e o atendimento pelo WhatsApp continuam disponíveis. Quem já tem um endereço HTTPS configurado pode informar `CONECTA_SITE_URL` antes de iniciar para usar esse endereço.

O catálogo no site exige login. Para contas com senha pendente, o catálogo também está disponível na opção **WhatsApp**.

## Cadastro e acesso

Em **Crie sua conta**, escolha o perfil de doador ou beneficiário. Os asteriscos identificam os campos obrigatórios e os exemplos orientam o preenchimento. Selecione primeiro a UF para ver os municípios daquele estado. A lista do IBGE está incluída no projeto e funciona offline.

O cadastro pelo site exige um e-mail único. No WhatsApp, preencher o e-mail é opcional. Para entrar no site, informe o e-mail e a senha. O sistema abre a área correspondente ao perfil cadastrado.

## Estoque e solicitações

- **Doador.** Em **Meu estoque de materiais**, escolha o material, informe a quantidade e clique em **Adicionar ao estoque**. Adições do mesmo material somam ao saldo daquele doador. Em **Solicitações dos beneficiários**, consulte o número do pedido, o material, a quantidade e o nome de quem solicitou.
- **Beneficiário.** Em **Materiais disponíveis**, consulte o material, a quantidade em estoque e o nome de quem está doando. Em **Solicitar materiais**, adicione os itens e suas quantidades. Clique em **Confirmar solicitação** para que os doadores vejam o pedido. Confirmar um pedido não reserva nem desconta unidades do estoque.

## Banco local

Na primeira execução, o servidor copia `banco/banco-inicial.sqlite` para `dados-locais/conecta-doacoes.sqlite`. A cada inicialização, aplica [o esquema do banco](banco/esquema.sql) e cria as tabelas ausentes. Bancos anteriores são migrados automaticamente para aceitar e-mails opcionais, preservando as contas e seus vínculos, estoques e solicitações. No site, o rascunho de uma solicitação fica na sessão do beneficiário.

## Camadas e padrões

- **View.** Apresenta os formulários em HTML, recebe os dados e controla a sessão local.
- **VO.** Transporta os campos de cadastro, acesso e estoque.
- **BO.** Valida os dados, protege a senha, confere as credenciais e valida os materiais e as quantidades. `Conta` acrescenta o tipo, o endereço e o hash da senha aos dados comuns de `Usuario`.
- **DAO.** Grava contas, saldos por doador e itens de pedidos confirmados. Consulta os materiais disponíveis e as solicitações com os nomes dos respectivos titulares.

**Strategy.** O BO usa a interface `ProtecaoSenha`. A implementação usa PBKDF2 com HMAC-SHA256 e um sal aleatório por conta, com as APIs do JDK.

**Adapter.** `AdaptadorSqlite` executa as instruções por meio do programa `sqlite3`. O DAO mapeia os dados e delega ao adaptador a comunicação com o processo.

## Testes

Para rodar os testes de cadastro, catálogo, pedidos e perfil, execute na raiz do projeto.

```powershell
.\iniciar.cmd testar
```

O teste Java usa um SQLite temporário. Os testes do chat simulam as mensagens sem abrir uma sessão do WhatsApp.

Para verificar o fluxo pela interface, abra duas sessões de navegador, uma para cada perfil. Adicione um material ao estoque do doador e atualize a área do beneficiário para conferir o nome e a quantidade. Em seguida, confirme um pedido na sessão do beneficiário e atualize a área do doador para conferir os itens e o solicitante.
