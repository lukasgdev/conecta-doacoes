# ConectaDoações

Projeto de Programação Orientada a Objetos do Bacharelado em Sistemas de Informação do IFAL. O ConectaDoações aproxima pessoas que precisam de materiais escolares de quem pode doá-los.

## Integrantes

- Lukas Gomes da Silva
- Allysson Matheus Paulo Ferreira
- Abel Lucas Cavalcante de Melo

## Como executar no Windows

Instale o JDK 17 ou superior e deixe o executável [sqlite3](https://www.sqlite.org/download.html) disponível no PATH. Para usar também o WhatsApp, instale o [Node.js 24 LTS com npm](https://nodejs.org/pt/download) e o [Google Chrome](https://www.google.com/chrome/) no computador. Use a instalação padrão do Chrome para que o WPPConnect encontre o navegador.

Na raiz do projeto, execute:

```powershell
.\iniciar.cmd
```

Também é possível dar dois cliques em `iniciar.cmd`. Abra [localhost:8080](http://localhost:8080/) para usar o site. Na mesma janela, o script inicia o WhatsApp. Na primeira execução, o npm baixa as dependências da versão fixada no projeto. O site já pode ser usado durante o download e o vínculo. Para encerrar os dois serviços, use **Ctrl+C** no terminal.

## Vincular e testar o WhatsApp

1. Escolha qual número vai responder pelo projeto. No celular desse número, abra o WhatsApp e vá a **Dispositivos conectados → Conectar um dispositivo**. No Android, essa opção fica no menu de três pontos. No iPhone, fica em Configurações.
2. Escaneie o QR Code exibido no terminal do computador. Aguarde a mensagem **WhatsApp conectado**.
3. De **outro número**, envie **Oi** em uma conversa individual e responda **1** para iniciar o cadastro de beneficiário. Informe os dados, revise o resumo e envie **Confirmar**. O bot confirma após gravar no mesmo SQLite do site. Envie **Oi** novamente para verificar se ele reconhece a conta. O comando **teste conecta** continua disponível para verificar a conexão.
4. Na próxima execução, o programa reaproveita a sessão em `dados-locais/whatsapp/`. Para revogar o acesso, abra **Dispositivos conectados** no celular do bot, selecione o dispositivo do teste e toque em **Desconectar**. Ao iniciar novamente, aparecerá um novo QR Code.

Se apenas o site iniciar, confira se `node --version` e `npm.cmd --version` funcionam no PowerShell, se o Chrome está instalado e se o computador tem acesso à internet. Depois de corrigir o problema, encerre o projeto e abra `iniciar.cmd` novamente. Cada instalação do GitHub cria sua própria sessão local.

Durante o cadastro, use **Corrigir** no resumo para mudar um dado ou **Cancelar** para descartar o rascunho. Quando o WhatsApp fornecer o número do remetente, ele aparece como telefone de contato. As contas criadas pelo chat ficam com a senha do site pendente. A opção de receber avisos é registrada para quando o envio de notificações estiver disponível.

## Cadastro e acesso

Em **Crie sua conta**, escolha o perfil de doador ou beneficiário. Os asteriscos identificam os campos obrigatórios e os exemplos orientam o preenchimento. Selecione primeiro a UF para ver os municípios daquele estado. A lista do IBGE está incluída no projeto e funciona offline.

Cada novo cadastro exige um e-mail único. Para entrar, informe o e-mail e a senha. O sistema abre a área correspondente ao perfil cadastrado.

## Estoque e solicitações

- **Doador.** Em **Meu estoque de materiais**, escolha o material, informe a quantidade e clique em **Adicionar ao estoque**. Adições do mesmo material somam ao saldo daquele doador. Em **Solicitações dos beneficiários**, consulte o número do pedido, o material, a quantidade e o nome de quem solicitou.
- **Beneficiário.** Em **Materiais disponíveis**, consulte o material, a quantidade em estoque e o nome de quem está doando. Em **Solicitar materiais**, adicione os itens e suas quantidades. Clique em **Confirmar solicitação** para que os doadores vejam o pedido. Confirmar um pedido não reserva nem desconta unidades do estoque.

## Banco local

Na primeira execução, o servidor copia `banco/banco-inicial.sqlite` para `dados-locais/conecta-doacoes.sqlite`. A cada inicialização, aplica [o esquema do banco](banco/esquema.sql) e cria as tabelas ausentes, preservando as contas e os estoques da versão anterior. As contas, os saldos e as solicitações confirmadas permanecem no SQLite após reiniciar. O rascunho de uma solicitação fica na sessão do beneficiário.

## Camadas e padrões

- **View.** Apresenta os formulários em HTML, recebe os dados e controla a sessão local.
- **VO.** Transporta os campos de cadastro, acesso e estoque.
- **BO.** Valida os dados, protege a senha, confere as credenciais e valida os materiais e as quantidades. `Conta` acrescenta o tipo, o endereço e o hash da senha aos dados comuns de `Usuario`.
- **DAO.** Grava contas, saldos por doador e itens de pedidos confirmados. Consulta os materiais disponíveis e as solicitações com os nomes dos respectivos titulares.

**Strategy.** O BO usa a interface `ProtecaoSenha`. A implementação usa PBKDF2 com HMAC-SHA256 e um sal aleatório por conta, com as APIs do JDK.

**Adapter.** `AdaptadorSqlite` executa as instruções por meio do programa `sqlite3`. O DAO mapeia os dados e delega ao adaptador a comunicação com o processo.

## Testes

Para rodar os testes do cadastro pelo WhatsApp, execute na raiz do projeto.

```powershell
node --test chatbot/cadastro.test.js
javac -encoding UTF-8 -sourcepath src -d compilacao test/CadastroWhatsAppTeste.java
java -cp compilacao view.CadastroWhatsAppTeste
```

O teste Java usa um SQLite temporário. O comando `.\iniciar.cmd testar` depende de outros arquivos de teste ausentes nesta versão do projeto.

Para verificar o fluxo pela interface, abra duas sessões de navegador, uma para cada perfil. Adicione um material ao estoque do doador e atualize a área do beneficiário para conferir o nome e a quantidade. Em seguida, confirme um pedido na sessão do beneficiário e atualize a área do doador para conferir os itens e o solicitante.
